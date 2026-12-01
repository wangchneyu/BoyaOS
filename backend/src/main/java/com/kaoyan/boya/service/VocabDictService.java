package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.domain.entity.AppSetting;
import com.kaoyan.boya.domain.entity.FsrsCard;
import com.kaoyan.boya.mapper.FsrsCardMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.zip.GZIPInputStream;

/**
 * 考研英语一内置词典与顺手制卡引擎：
 * 1. 启动加载清洗后的 4,698 考研大纲全词（含 1,340 考研必考核心词），支持本地毫秒检索与按批次安全增量入库；
 * 2. 支持“真题阅读生词/熟词僻义”一键入库或合并到已有 FSRS 卡片（绝不覆盖复习进度）；
 * 3. 支持内置词典未收录生词的 AI 智能制卡 / 免费开源词典兜底检索。
 */
@Service
public class VocabDictService {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final FsrsCardMapper cardMapper;
    private final PhaseSettingService phaseSettingService;

    @Value("${boya.llm.api-key:}")
    private String envApiKey;

    private List<DictEntry> allEntries = List.of();
    private List<DictEntry> coreEntries = List.of();
    private Map<String, DictEntry> entryByWord = Map.of();

    public VocabDictService(FsrsCardMapper cardMapper, PhaseSettingService phaseSettingService) {
        this.cardMapper = cardMapper;
        this.phaseSettingService = phaseSettingService;
    }

    @PostConstruct
    public void initDictionary() {
        ClassPathResource res = new ClassPathResource("dict/kaoyan_vocab.json.gz");
        if (!res.exists()) {
            return;
        }
        try (InputStream is = res.getInputStream(); GZIPInputStream gis = new GZIPInputStream(is)) {
            List<DictEntry> loaded = MAPPER.readValue(gis, new TypeReference<>() {});
            Map<String, DictEntry> map = new LinkedHashMap<>(loaded.size() * 2);
            List<DictEntry> cores = new ArrayList<>();
            for (DictEntry entry : loaded) {
                if (entry.word() == null || entry.word().isBlank()) continue;
                map.putIfAbsent(entry.word().trim().toLowerCase(), entry);
                if (Boolean.TRUE.equals(entry.isCore())) {
                    cores.add(entry);
                }
            }
            cores.sort(Comparator.comparingInt(e -> e.coreRank() != null ? e.coreRank() : Integer.MAX_VALUE));
            this.allEntries = Collections.unmodifiableList(loaded);
            this.coreEntries = Collections.unmodifiableList(cores);
            this.entryByWord = Collections.unmodifiableMap(map);
        } catch (Exception ex) {
            throw new IllegalStateException("加载内置考研词典 dict/kaoyan_vocab.json.gz 失败", ex);
        }
    }

    public DictStats getStats() {
        List<FsrsCard> cards = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, "EN_VOCAB"));
        Set<String> inQueueWords = new HashSet<>();
        int newCount = 0;
        int learningCount = 0;
        int reviewCount = 0;
        int suspendedCount = 0;
        int stubbornCount = 0;
        for (FsrsCard c : cards) {
            String w = c.getFrontPayload().path("word").asText("").trim().toLowerCase();
            if (!w.isEmpty()) inQueueWords.add(w);
            if (Boolean.TRUE.equals(c.getSuspended())) {
                suspendedCount++;
            }
            String st = c.getState();
            if ("NEW".equals(st)) newCount++;
            else if ("REVIEW".equals(st)) reviewCount++;
            else learningCount++;
            if (c.getLapses() != null && c.getLapses() >= 2) stubbornCount++;
        }

        int coreImported = 0;
        for (DictEntry e : coreEntries) {
            if (inQueueWords.contains(e.word().toLowerCase())) coreImported++;
        }
        int fullImported = 0;
        for (DictEntry e : allEntries) {
            if (inQueueWords.contains(e.word().toLowerCase())) fullImported++;
        }
        return new DictStats(
                coreEntries.size(),
                allEntries.size(),
                coreImported,
                fullImported,
                cards.size(),
                newCount,
                learningCount,
                reviewCount,
                suspendedCount,
                stubbornCount
        );
    }

    public List<DictSearchResult> lookup(String query, String scope, Integer limit) {
        int maxResults = (limit == null || limit <= 0) ? 24 : Math.min(limit, 80);
        String cleanScope = scope == null ? "ALL" : scope.trim().toUpperCase();
        String q = query == null ? "" : query.trim().toLowerCase();

        Map<String, FsrsCard> existingMap = loadExistingVocabMap();
        List<DictEntry> source = "CORE".equals(cleanScope) ? coreEntries : allEntries;

        List<ScoredEntry> matched = new ArrayList<>();
        for (DictEntry entry : source) {
            String key = entry.word().toLowerCase();
            FsrsCard card = existingMap.get(key);
            if ("MISSING".equals(cleanScope) && card != null) continue;

            if (q.isEmpty()) {
                matched.add(new ScoredEntry(entry, card, Boolean.TRUE.equals(entry.isCore()) ? 1 : 2));
                if (matched.size() >= maxResults) break;
                continue;
            }

            int score = scoreMatch(entry, q);
            if (score > 0) {
                matched.add(new ScoredEntry(entry, card, score));
            }
        }

        if (!q.isEmpty()) {
            matched.sort(Comparator.comparingInt(ScoredEntry::score)
                    .thenComparingInt(se -> Boolean.TRUE.equals(se.entry().isCore()) ? 0 : 1)
                    .thenComparingInt(se -> se.entry().word().length()));
        }

        return matched.stream()
                .limit(maxResults)
                .map(se -> toSearchResult(se.entry(), se.card()))
                .toList();
    }

    @Transactional
    public BookImportResult importBook(ImportBookReq req) {
        String book = req.book() == null ? "CORE" : req.book().trim().toUpperCase();
        if (!"CORE".equals(book) && !"FULL".equals(book)) {
            throw new BusinessException("book 仅支持 CORE 或 FULL");
        }
        int limit = req.limit() != null ? req.limit() : 0; // <=0 表示导入全部剩余词
        boolean mergeExisting = !Boolean.FALSE.equals(req.mergeExisting());

        List<DictEntry> candidates = "CORE".equals(book) ? coreEntries : allEntries;
        Map<String, FsrsCard> existingMap = loadExistingVocabMap();

        int created = 0;
        int merged = 0;
        int skipped = 0;

        for (DictEntry entry : candidates) {
            String key = entry.word().toLowerCase();
            FsrsCard existing = existingMap.get(key);
            if (existing != null) {
                if (mergeExisting && mergeDictIntoCard(existing, entry)) {
                    cardMapper.updateById(existing);
                    merged++;
                } else {
                    skipped++;
                }
                continue;
            }

            if (limit > 0 && created >= limit) {
                continue;
            }

            FsrsCard createdCard = buildCardFromDict(
                    entry,
                    Boolean.TRUE.equals(entry.isCore()) ? "KAOYAN_CORE" : "KAOYAN_FULL",
                    Boolean.TRUE.equals(entry.isCore()) ? 10 : 6
            );
            cardMapper.insert(createdCard);
            existingMap.put(key, createdCard);
            created++;
        }

        int remainingNew = 0;
        for (DictEntry entry : candidates) {
            if (!existingMap.containsKey(entry.word().toLowerCase())) {
                remainingNew++;
            }
        }

        return new BookImportResult(book, created, merged, skipped, remainingNew);
    }

    @Transactional
    public AddWordResult addOrMergeWord(AddWordReq req) {
        if (req.word() == null || req.word().isBlank()) {
            throw new BusinessException("单词不能为空");
        }
        String cleanWord = req.word().trim();
        String key = cleanWord.toLowerCase();
        DictEntry dictEntry = entryByWord.get(key);

        Map<String, FsrsCard> existingMap = loadExistingVocabMap();
        FsrsCard existing = existingMap.get(key);
        boolean hasCustomExample = req.customExampleEn() != null && !req.customExampleEn().isBlank();
        int targetPriority = req.priority() != null ? req.priority() : (hasCustomExample ? 14 : 12);

        if (existing != null) {
            ObjectNode front = existing.getFrontPayload().deepCopy();
            ObjectNode back = existing.getBackPayload().deepCopy();

            if (dictEntry != null) {
                mergeDictNodes(front, back, dictEntry);
            }
            if (req.phonetic() != null && !req.phonetic().isBlank() && front.path("phonetic").asText("").isBlank()) {
                front.put("phonetic", req.phonetic().trim());
            }
            if (hasCustomExample) {
                prependCustomExample(front, req.customExampleEn().trim(), req.customExampleCn(), cleanWord, req.customExampleSource());
            }
            if (req.contextMeaning() != null && !req.contextMeaning().isBlank()) {
                String oldMeaning = back.path("contextMeaning").asText("");
                if (oldMeaning.isBlank()) {
                    back.put("contextMeaning", req.contextMeaning().trim());
                } else if (!oldMeaning.contains(req.contextMeaning().trim())) {
                    back.put("contextMeaning", req.contextMeaning().trim() + "；" + oldMeaning);
                }
            }
            if (req.polysemyWarning() != null && !req.polysemyWarning().isBlank()) {
                back.put("polysemyWarning", req.polysemyWarning().trim());
            }
            if (req.rootBreakdown() != null && !req.rootBreakdown().isBlank()) {
                back.put("rootBreakdown", req.rootBreakdown().trim());
            }
            if (req.memoryHook() != null && !req.memoryHook().isBlank()) {
                back.put("memoryHook", req.memoryHook().trim());
            }
            if (req.collocations() != null && !req.collocations().isEmpty()) {
                mergeStringArray(back, "collocations", req.collocations());
            }

            existing.setFrontPayload(front);
            existing.setBackPayload(back);
            if (Boolean.TRUE.equals(existing.getSuspended())) {
                existing.setSuspended(false);
            }
            if (existing.getPriority() == null || existing.getPriority() < targetPriority) {
                existing.setPriority((short) targetPriority);
            }
            if (Boolean.TRUE.equals(req.bringForward())) {
                existing.setDueAt(OffsetDateTime.now());
            }
            cardMapper.updateById(existing);
            return new AddWordResult("MERGED", existing.getId(), cleanWord);
        }

        FsrsCard card;
        if (dictEntry != null && (req.contextMeaning() == null || req.contextMeaning().isBlank())) {
            card = buildCardFromDict(dictEntry, hasCustomExample ? "READING_CAPTURE" : "KAOYAN_DICT", targetPriority);
        } else {
            ObjectNode front = MAPPER.createObjectNode();
            front.put("word", dictEntry != null ? dictEntry.word() : cleanWord);
            String ph = (req.phonetic() != null && !req.phonetic().isBlank())
                    ? req.phonetic().trim()
                    : (dictEntry != null ? nonNull(dictEntry.phonetic()) : "");
            front.put("phonetic", ph);
            ArrayNode examples = MAPPER.createArrayNode();
            if (dictEntry != null && dictEntry.examples() != null) {
                for (DictExample ex : dictEntry.examples()) {
                    examples.add(toExampleNode(ex));
                }
            }
            front.set("examples", examples);

            ObjectNode back = MAPPER.createObjectNode();
            String meaning = (req.contextMeaning() != null && !req.contextMeaning().isBlank())
                    ? req.contextMeaning().trim()
                    : (dictEntry != null ? nonNull(dictEntry.contextMeaning()) : "");
            back.put("contextMeaning", meaning);
            back.put("polysemyWarning", nonNull(req.polysemyWarning()));
            back.put("rootBreakdown", nonNull(req.rootBreakdown()));
            String hook = (req.memoryHook() != null && !req.memoryHook().isBlank())
                    ? req.memoryHook().trim()
                    : (dictEntry != null ? nonNull(dictEntry.memoryHook()) : "");
            back.put("memoryHook", hook);
            List<String> cols = (req.collocations() != null && !req.collocations().isEmpty())
                    ? req.collocations()
                    : (dictEntry != null && dictEntry.collocations() != null ? dictEntry.collocations() : List.of());
            back.set("collocations", MAPPER.valueToTree(cols));
            if (dictEntry != null && dictEntry.relWords() != null && !dictEntry.relWords().isEmpty()) {
                back.set("relWords", MAPPER.valueToTree(dictEntry.relWords()));
            }
            if (dictEntry != null && dictEntry.trans() != null && !dictEntry.trans().isEmpty()) {
                back.set("trans", MAPPER.valueToTree(dictEntry.trans()));
            }

            card = new FsrsCard();
            card.setDomain("EN_VOCAB");
            card.setSubjectTag(hasCustomExample ? "READING_CAPTURE" : "KAOYAN_DICT");
            card.setPriority((short) targetPriority);
            card.setSuspended(false);
            card.setFrontPayload(front);
            card.setBackPayload(back);
            card.setDifficulty(5.0);
            card.setStability(0.0);
            card.setReps(0);
            card.setLapses(0);
            card.setState("NEW");
            card.setDueAt(OffsetDateTime.now());
        }

        if (hasCustomExample) {
            ObjectNode front = card.getFrontPayload().deepCopy();
            prependCustomExample(front, req.customExampleEn().trim(), req.customExampleCn(), cleanWord, req.customExampleSource());
            card.setFrontPayload(front);
        }

        cardMapper.insert(card);
        return new AddWordResult("CREATED", card.getId(), card.getFrontPayload().path("word").asText(cleanWord));
    }

    public AiDraftCard draftUnknownWord(AiDraftReq req, String headerApiKey) {
        if (req.word() == null || req.word().isBlank()) {
            throw new BusinessException("请输入要查询或制卡的英文单词");
        }
        String cleanWord = req.word().trim();
        DictEntry local = entryByWord.get(cleanWord.toLowerCase());

        String apiKey = (headerApiKey != null && !headerApiKey.isBlank()) ? headerApiKey.trim() : envApiKey;
        boolean hasContextSentence = req.sentence() != null && !req.sentence().isBlank();

        // 若未配置大模型且本地词典直接命中（且没有带需要模型语境解析的真题原句），直接返回本地高质草稿
        if ((apiKey == null || apiKey.isBlank()) && local != null && !hasContextSentence) {
            return new AiDraftCard(
                    "LOCAL_DICT",
                    local.word(),
                    nonNull(local.phonetic()),
                    nonNull(local.contextMeaning()),
                    "",
                    "",
                    nonNull(local.memoryHook()),
                    local.collocations() != null ? local.collocations() : List.of(),
                    local.examples() != null && !local.examples().isEmpty() ? local.examples().get(0).en() : "",
                    local.examples() != null && !local.examples().isEmpty() ? local.examples().get(0).cn() : ""
            );
        }

        AppSetting setting = phaseSettingService.getSettings();
        if (apiKey != null && !apiKey.isBlank()) {
            try {
                return callLlmForDraft(setting, apiKey, cleanWord, req.sentence(), local);
            } catch (Exception ignored) {
                // 若大模型调用受网络/额度影响，自动兜底到免费词典或本地词典
            }
        }

        if (local != null) {
            return new AiDraftCard(
                    "LOCAL_DICT",
                    local.word(),
                    nonNull(local.phonetic()),
                    nonNull(local.contextMeaning()),
                    "",
                    "",
                    nonNull(local.memoryHook()),
                    local.collocations() != null ? local.collocations() : List.of(),
                    hasContextSentence ? req.sentence().trim() : (local.examples() != null && !local.examples().isEmpty() ? local.examples().get(0).en() : ""),
                    local.examples() != null && !local.examples().isEmpty() ? local.examples().get(0).cn() : ""
            );
        }

        return callFreeDictionaryFallback(setting, cleanWord, req.sentence());
    }

    private AiDraftCard callLlmForDraft(AppSetting setting, String apiKey, String word, String sentence, DictEntry local) throws Exception {
        HttpClient client = buildHttpClient(setting);
        String base = (setting.getLlmBaseUrl() == null || setting.getLlmBaseUrl().isBlank())
                ? "https://api.deepseek.com/v1" : setting.getLlmBaseUrl().trim();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String endpoint = base.endsWith("/chat/completions") ? base : base + "/chat/completions";
        String model = (setting.getLlmModel() != null && !setting.getLlmModel().isBlank())
                ? setting.getLlmModel().trim() : "deepseek-v4.1-flash";

        String prompt = """
                请为考研英语一生词「%s」生成精炼记忆卡（只返回纯 JSON，不要任何 Markdown 代码块或多余解释）。
                %s
                JSON 字段严格如下：
                {
                  "word": "%s",
                  "phonetic": "/美式音标/",
                  "contextMeaning": "考研最常考的中文核心释义（若有熟词僻义放前面）",
                  "polysemyWarning": "考研熟词僻义警戒，没有则填空字符串",
                  "rootBreakdown": "前缀+词根+后缀简洁拆解",
                  "memoryHook": "15字以内形象记忆钩子",
                  "collocations": ["常用搭配1", "常用搭配2"],
                  "exampleEn": "一句英文真题级别例句（若用户给了原句优先沿用原句）",
                  "exampleCn": "该例句的流畅中文翻译"
                }
                """.formatted(
                word,
                (sentence != null && !sentence.isBlank()) ? "用户阅读到的真题原句是：「" + sentence.trim() + "」，请重点贴合该句语境解析。" : "",
                word
        );

        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", model);
        body.put("stream", false);
        ArrayNode messages = MAPPER.createArrayNode();
        ObjectNode userMsg = MAPPER.createObjectNode();
        userMsg.put("role", "user");
        userMsg.put("content", prompt);
        messages.add(userMsg);
        body.set("messages", messages);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() >= 400) {
            throw new BusinessException("AI 接口返回异常 HTTP " + resp.statusCode());
        }
        JsonNode root = MAPPER.readTree(resp.body());
        String content = root.path("choices").path(0).path("message").path("content").asText("").trim();
        if (content.startsWith("```")) {
            content = content.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```$", "").trim();
        }
        JsonNode parsed = MAPPER.readTree(content);
        List<String> cols = new ArrayList<>();
        if (parsed.has("collocations") && parsed.get("collocations").isArray()) {
            for (JsonNode n : parsed.get("collocations")) {
                if (!n.asText("").isBlank()) cols.add(n.asText("").trim());
            }
        }
        return new AiDraftCard(
                "AI_LLM",
                parsed.path("word").asText(word),
                parsed.path("phonetic").asText(local != null ? nonNull(local.phonetic()) : ""),
                parsed.path("contextMeaning").asText(""),
                parsed.path("polysemyWarning").asText(""),
                parsed.path("rootBreakdown").asText(""),
                parsed.path("memoryHook").asText(""),
                cols,
                parsed.path("exampleEn").asText(sentence != null ? sentence.trim() : ""),
                parsed.path("exampleCn").asText("")
        );
    }

    private AiDraftCard callFreeDictionaryFallback(AppSetting setting, String word, String sentence) {
        try {
            HttpClient client = buildHttpClient(setting);
            String encoded = URLEncoder.encode(word, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.dictionaryapi.dev/api/v2/entries/en/" + encoded))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 200) {
                JsonNode arr = MAPPER.readTree(resp.body());
                if (arr.isArray() && !arr.isEmpty()) {
                    JsonNode first = arr.get(0);
                    String phonetic = first.path("phonetic").asText("");
                    if (phonetic.isBlank() && first.has("phonetics") && first.get("phonetics").isArray()) {
                        for (JsonNode ph : first.get("phonetics")) {
                            if (!ph.path("text").asText("").isBlank()) {
                                phonetic = ph.path("text").asText("");
                                break;
                            }
                        }
                    }
                    StringBuilder meanings = new StringBuilder();
                    String foundExample = "";
                    for (JsonNode m : first.path("meanings")) {
                        String pos = m.path("partOfSpeech").asText("");
                        JsonNode defs = m.path("definitions");
                        if (defs.isArray() && !defs.isEmpty()) {
                            String def = defs.get(0).path("definition").asText("");
                            if (!def.isBlank()) {
                                if (!meanings.isEmpty()) meanings.append("；");
                                meanings.append(pos.isBlank() ? "" : pos + ". ").append(def);
                            }
                            for (JsonNode d : defs) {
                                if (foundExample.isBlank() && !d.path("example").asText("").isBlank()) {
                                    foundExample = d.path("example").asText("");
                                }
                            }
                        }
                        if (meanings.length() > 120) break;
                    }
                    return new AiDraftCard(
                            "FREE_DICT_API",
                            first.path("word").asText(word),
                            phonetic,
                            meanings.toString(),
                            "",
                            "",
                            "",
                            List.of(),
                            (sentence != null && !sentence.isBlank()) ? sentence.trim() : foundExample,
                            ""
                    );
                }
            }
        } catch (Exception ignored) {
        }
        return new AiDraftCard(
                "MANUAL_DRAFT",
                word,
                "",
                "",
                "",
                "",
                "",
                List.of(),
                sentence != null ? sentence.trim() : "",
                ""
        );
    }

    private HttpClient buildHttpClient(AppSetting s) {
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8));
        if (s.getLlmProxyHost() != null && !s.getLlmProxyHost().isBlank() && s.getLlmProxyPort() != null && s.getLlmProxyPort() > 0) {
            builder.proxy(ProxySelector.of(new InetSocketAddress(s.getLlmProxyHost().trim(), s.getLlmProxyPort())));
        }
        return builder.build();
    }

    private Map<String, FsrsCard> loadExistingVocabMap() {
        List<FsrsCard> cards = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, "EN_VOCAB"));
        Map<String, FsrsCard> map = new HashMap<>(cards.size() * 2);
        for (FsrsCard c : cards) {
            String w = c.getFrontPayload().path("word").asText("").trim().toLowerCase();
            if (!w.isEmpty()) map.putIfAbsent(w, c);
        }
        return map;
    }

    private int scoreMatch(DictEntry entry, String q) {
        String w = entry.word().toLowerCase();
        if (w.equals(q)) return 1;
        if (w.startsWith(q)) return 2;
        if (w.contains(q)) return 3;
        if (entry.contextMeaning() != null && entry.contextMeaning().toLowerCase().contains(q)) return 4;
        return 0;
    }

    private DictSearchResult toSearchResult(DictEntry entry, FsrsCard card) {
        return new DictSearchResult(
                entry,
                card != null,
                card != null ? card.getId() : null,
                card != null ? card.getState() : null,
                card != null && Boolean.TRUE.equals(card.getSuspended()),
                card != null && card.getReps() != null ? card.getReps() : 0,
                card != null && card.getLapses() != null ? card.getLapses() : 0
        );
    }

    private FsrsCard buildCardFromDict(DictEntry entry, String subjectTag, int priority) {
        ObjectNode front = MAPPER.createObjectNode();
        front.put("word", entry.word());
        front.put("phonetic", nonNull(entry.phonetic()));
        if (entry.ukPhonetic() != null && !entry.ukPhonetic().isBlank()) {
            front.put("ukPhonetic", entry.ukPhonetic());
        }
        ArrayNode examples = MAPPER.createArrayNode();
        if (entry.examples() != null) {
            for (DictExample ex : entry.examples()) {
                examples.add(toExampleNode(ex));
            }
        }
        front.set("examples", examples);

        ObjectNode back = MAPPER.createObjectNode();
        back.put("contextMeaning", nonNull(entry.contextMeaning()));
        back.put("polysemyWarning", "");
        back.put("rootBreakdown", "");
        back.put("memoryHook", nonNull(entry.memoryHook()));
        back.set("collocations", MAPPER.valueToTree(entry.collocations() != null ? entry.collocations() : List.of()));
        if (entry.relWords() != null && !entry.relWords().isEmpty()) {
            back.set("relWords", MAPPER.valueToTree(entry.relWords()));
        }
        if (entry.trans() != null && !entry.trans().isEmpty()) {
            back.set("trans", MAPPER.valueToTree(entry.trans()));
        }

        FsrsCard card = new FsrsCard();
        card.setDomain("EN_VOCAB");
        card.setSubjectTag(subjectTag);
        card.setPriority((short) priority);
        card.setSuspended(false);
        card.setFrontPayload(front);
        card.setBackPayload(back);
        card.setDifficulty(5.0);
        card.setStability(0.0);
        card.setReps(0);
        card.setLapses(0);
        card.setState("NEW");
        card.setDueAt(OffsetDateTime.now());
        return card;
    }

    private boolean mergeDictIntoCard(FsrsCard card, DictEntry entry) {
        ObjectNode front = card.getFrontPayload().deepCopy();
        ObjectNode back = card.getBackPayload().deepCopy();
        boolean changed = mergeDictNodes(front, back, entry);
        if (changed) {
            card.setFrontPayload(front);
            card.setBackPayload(back);
        }
        return changed;
    }

    private boolean mergeDictNodes(ObjectNode front, ObjectNode back, DictEntry entry) {
        boolean changed = false;
        if (front.path("phonetic").asText("").isBlank() && entry.phonetic() != null && !entry.phonetic().isBlank()) {
            front.put("phonetic", entry.phonetic());
            changed = true;
        }
        ArrayNode examples = front.has("examples") && front.get("examples").isArray()
                ? (ArrayNode) front.get("examples") : MAPPER.createArrayNode();
        if (entry.examples() != null) {
            for (DictExample ex : entry.examples()) {
                if (ex.en() != null && !ex.en().isBlank() && !containsSentence(examples, ex.en())) {
                    examples.add(toExampleNode(ex));
                    changed = true;
                }
            }
        }
        front.set("examples", examples);

        if (back.path("contextMeaning").asText("").isBlank() && entry.contextMeaning() != null && !entry.contextMeaning().isBlank()) {
            back.put("contextMeaning", entry.contextMeaning());
            changed = true;
        }
        if (back.path("memoryHook").asText("").isBlank() && entry.memoryHook() != null && !entry.memoryHook().isBlank()) {
            back.put("memoryHook", entry.memoryHook());
            changed = true;
        }
        if (entry.collocations() != null && !entry.collocations().isEmpty()) {
            if (mergeStringArray(back, "collocations", entry.collocations())) changed = true;
        }
        if ((!back.has("relWords") || back.get("relWords").isEmpty()) && entry.relWords() != null && !entry.relWords().isEmpty()) {
            back.set("relWords", MAPPER.valueToTree(entry.relWords()));
            changed = true;
        }
        if ((!back.has("trans") || back.get("trans").isEmpty()) && entry.trans() != null && !entry.trans().isEmpty()) {
            back.set("trans", MAPPER.valueToTree(entry.trans()));
            changed = true;
        }
        return changed;
    }

    private void prependCustomExample(ObjectNode front, String en, String cn, String highlight, String source) {
        ArrayNode oldExamples = front.has("examples") && front.get("examples").isArray()
                ? (ArrayNode) front.get("examples") : MAPPER.createArrayNode();
        ArrayNode nextExamples = MAPPER.createArrayNode();

        ObjectNode custom = MAPPER.createObjectNode();
        custom.put("en", en);
        if (cn != null && !cn.isBlank()) custom.put("cn", cn.trim());
        custom.put("highlight", highlight);
        custom.put("source", (source != null && !source.isBlank()) ? source.trim() : "真题阅读亲遇");
        nextExamples.add(custom);

        for (JsonNode n : oldExamples) {
            if (!en.equalsIgnoreCase(n.path("en").asText(""))) {
                nextExamples.add(n);
            }
        }
        front.set("examples", nextExamples);
    }

    private boolean mergeStringArray(ObjectNode node, String field, List<String> additions) {
        ArrayNode arr = node.has(field) && node.get(field).isArray()
                ? (ArrayNode) node.get(field) : MAPPER.createArrayNode();
        Set<String> seen = new HashSet<>();
        for (JsonNode n : arr) seen.add(n.asText("").toLowerCase());
        boolean changed = false;
        for (String item : additions) {
            if (item != null && !item.isBlank() && !seen.contains(item.trim().toLowerCase())) {
                arr.add(item.trim());
                seen.add(item.trim().toLowerCase());
                changed = true;
            }
        }
        node.set(field, arr);
        return changed;
    }

    private boolean containsSentence(ArrayNode examples, String en) {
        String clean = en.trim();
        for (JsonNode n : examples) {
            if (clean.equalsIgnoreCase(n.path("en").asText(""))) return true;
        }
        return false;
    }

    private ObjectNode toExampleNode(DictExample ex) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("en", nonNull(ex.en()));
        if (ex.cn() != null && !ex.cn().isBlank()) node.put("cn", ex.cn());
        node.put("highlight", nonNull(ex.highlight()));
        node.put("source", nonNull(ex.source()));
        return node;
    }

    private String nonNull(String s) {
        return s == null ? "" : s;
    }

    private record ScoredEntry(DictEntry entry, FsrsCard card, int score) {}

    public record DictTrans(String pos, String cn, String en) {}
    public record DictExample(String en, String cn, String highlight, String source) {}
    public record DictRelWord(String pos, String word, String cn) {}

    public record DictEntry(
            String word,
            String phonetic,
            String ukPhonetic,
            List<DictTrans> trans,
            String contextMeaning,
            List<DictExample> examples,
            List<String> collocations,
            String memoryHook,
            List<DictRelWord> relWords,
            Boolean isCore,
            Integer coreRank,
            Integer fullRank
    ) {}

    public record DictStats(
            int coreTotal,
            int fullTotal,
            int coreImported,
            int fullImported,
            int inQueueTotal,
            int newCount,
            int learningCount,
            int reviewCount,
            int suspendedCount,
            int stubbornCount
    ) {}

    public record DictSearchResult(
            DictEntry entry,
            boolean inQueue,
            Long cardId,
            String cardState,
            boolean suspended,
            int reps,
            int lapses
    ) {}

    public record ImportBookReq(String book, Integer limit, Boolean mergeExisting) {}
    public record BookImportResult(String book, int created, int merged, int skipped, int remainingNew) {}

    public record AddWordReq(
            String word,
            String phonetic,
            String contextMeaning,
            String polysemyWarning,
            String rootBreakdown,
            String memoryHook,
            List<String> collocations,
            String customExampleEn,
            String customExampleCn,
            String customExampleSource,
            Integer priority,
            Boolean bringForward
    ) {}

    public record AddWordResult(String action, Long cardId, String word) {}

    public record AiDraftReq(String word, String sentence) {}
    public record AiDraftCard(
            String sourceEngine,
            String word,
            String phonetic,
            String contextMeaning,
            String polysemyWarning,
            String rootBreakdown,
            String memoryHook,
            List<String> collocations,
            String exampleEn,
            String exampleCn
    ) {}
}
