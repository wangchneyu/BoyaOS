package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.domain.entity.FsrsCard;
import com.kaoyan.boya.domain.entity.RootFamily;
import com.kaoyan.boya.mapper.FsrsCardMapper;
import com.kaoyan.boya.mapper.RootFamilyMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ImportService {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RootFamilyMapper rootMapper;
    private final FsrsCardMapper cardMapper;

    public ImportService(RootFamilyMapper rootMapper, FsrsCardMapper cardMapper) {
        this.rootMapper = rootMapper;
        this.cardMapper = cardMapper;
    }

    @Transactional
    public ImportResult importVocabPack(VocabPackReq req) {
        if (req.items() == null || req.items().isEmpty()) {
            throw new BusinessException("导入词汇列表不能为空");
        }
        int created = 0;
        int merged = 0;

        Map<String, FsrsCard> existingMap = new HashMap<>();
        for (FsrsCard c : cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, "EN_VOCAB"))) {
            String w = c.getFrontPayload().path("word").asText("").trim().toLowerCase();
            if (!w.isEmpty()) existingMap.putIfAbsent(w, c);
        }

        for (VocabItem item : req.items()) {
            if (item.word() == null || item.word().isBlank()) continue;
            String word = item.word().trim();
            Long rootId = resolveOrCreateRoot(item.rootText(), item.rootCoreMeaning(), item.rootLogicNote());

            FsrsCard existing = existingMap.get(word.toLowerCase());
            if (existing != null) {
                ObjectNode front = existing.getFrontPayload().deepCopy();
                ArrayNode examples = front.has("examples") && front.get("examples").isArray()
                        ? (ArrayNode) front.get("examples") : MAPPER.createArrayNode();
                if (item.examples() != null) {
                    for (ExampleItem ex : item.examples()) {
                        if (ex.en() != null && !containsSentence(examples, ex.en())) {
                            ObjectNode exNode = MAPPER.createObjectNode();
                            exNode.put("en", ex.en().trim());
                            if (ex.cn() != null && !ex.cn().isBlank()) exNode.put("cn", ex.cn().trim());
                            exNode.put("highlight", ex.highlight() != null ? ex.highlight() : word);
                            exNode.put("source", ex.source() != null ? ex.source() : "AI 增补语境");
                            examples.add(exNode);
                        }
                    }
                }
                front.set("examples", examples);
                existing.setFrontPayload(front);
                if (item.priority() != null && (existing.getPriority() == null || item.priority() > existing.getPriority())) {
                    existing.setPriority(item.priority().shortValue());
                }
                cardMapper.updateById(existing);
                merged++;
            } else {
                ObjectNode front = MAPPER.createObjectNode();
                front.put("word", word);
                front.put("phonetic", item.phonetic() != null ? item.phonetic() : "");
                ArrayNode examples = MAPPER.createArrayNode();
                if (item.examples() != null) {
                    for (ExampleItem ex : item.examples()) {
                        ObjectNode exNode = MAPPER.createObjectNode();
                        exNode.put("en", ex.en() != null ? ex.en().trim() : "");
                        if (ex.cn() != null && !ex.cn().isBlank()) exNode.put("cn", ex.cn().trim());
                        exNode.put("highlight", ex.highlight() != null ? ex.highlight() : word);
                        exNode.put("source", ex.source() != null ? ex.source() : "AI 增补语境");
                        examples.add(exNode);
                    }
                }
                front.set("examples", examples);

                ObjectNode back = MAPPER.createObjectNode();
                back.put("contextMeaning", item.contextMeaning() != null ? item.contextMeaning() : "");
                back.put("polysemyWarning", item.polysemyWarning() != null ? item.polysemyWarning() : "");
                back.put("rootBreakdown", item.rootBreakdown() != null ? item.rootBreakdown() : "");
                back.put("memoryHook", item.memoryHook() != null ? item.memoryHook() : "");
                back.set("collocations", MAPPER.valueToTree(item.collocations() != null ? item.collocations() : List.of()));

                FsrsCard card = new FsrsCard();
                card.setDomain("EN_VOCAB");
                card.setSubjectTag(item.subjectTag() != null ? item.subjectTag() : "STUBBORN_RESCUE");
                card.setRootFamilyId(rootId);
                card.setPriority(item.priority() != null ? item.priority().shortValue() : (short) 10);
                card.setSuspended(false);
                card.setFrontPayload(front);
                card.setBackPayload(back);
                card.setDifficulty(5.0);
                card.setStability(0.0);
                card.setReps(0);
                card.setLapses(0);
                card.setState("NEW");
                card.setDueAt(OffsetDateTime.now());
                cardMapper.insert(card);
                existingMap.put(word.toLowerCase(), card);
                created++;
            }
        }
        return new ImportResult(created, merged);
    }

    @Transactional
    public ImportResult importSentences(SentencePackReq req) {
        if (req.items() == null || req.items().isEmpty()) {
            throw new BusinessException("导入长难句列表不能为空");
        }
        int created = 0;
        for (SentenceItem item : req.items()) {
            if (item.sentence() == null || item.sentence().isBlank()) continue;
            ObjectNode front = MAPPER.createObjectNode();
            front.put("sentence", item.sentence().trim());
            front.put("source", item.source() != null ? item.source() : "AI 增补长难句");

            ObjectNode back = MAPPER.createObjectNode();
            back.set("mainTexts", MAPPER.valueToTree(item.mainTexts() != null ? item.mainTexts() : List.of()));
            back.set("logicSignals", MAPPER.valueToTree(item.logicSignals() != null ? item.logicSignals() : List.of()));
            back.set("clauses", MAPPER.valueToTree(item.clauses() != null ? item.clauses() : List.of()));
            back.put("translation", item.translation() != null ? item.translation() : "");

            FsrsCard card = new FsrsCard();
            card.setDomain("EN_SENTENCE");
            card.setSubjectTag(item.subjectTag() != null ? item.subjectTag() : "AI_IMPORTED");
            card.setPriority(item.priority() != null ? item.priority().shortValue() : (short) 8);
            card.setSuspended(false);
            card.setFrontPayload(front);
            card.setBackPayload(back);
            card.setDifficulty(5.0);
            card.setStability(0.0);
            card.setReps(0);
            card.setLapses(0);
            card.setState("NEW");
            card.setDueAt(OffsetDateTime.now());
            cardMapper.insert(card);
            created++;
        }
        return new ImportResult(created, 0);
    }

    private Long resolveOrCreateRoot(String rootText, String coreMeaning, String logicNote) {
        if (rootText == null || rootText.isBlank()) return null;
        String clean = rootText.trim();
        RootFamily existing = rootMapper.selectOne(new LambdaQueryWrapper<RootFamily>()
                .eq(RootFamily::getRootText, clean));
        if (existing != null) return existing.getId();
        RootFamily rf = new RootFamily();
        rf.setRootText(clean);
        rf.setCoreMeaning(coreMeaning != null ? coreMeaning : "");
        rf.setLogicNote(logicNote != null ? logicNote : "");
        rootMapper.insert(rf);
        return rf.getId();
    }

    private boolean containsSentence(ArrayNode examples, String en) {
        String clean = en.trim();
        for (JsonNode n : examples) {
            if (clean.equalsIgnoreCase(n.path("en").asText(""))) return true;
        }
        return false;
    }

    public record ExampleItem(String en, String cn, String highlight, String source) {}
    public record VocabItem(
            String word, String phonetic, String subjectTag, Integer priority,
            String rootText, String rootCoreMeaning, String rootLogicNote,
            List<ExampleItem> examples,
            String contextMeaning, String polysemyWarning, String rootBreakdown,
            String memoryHook, List<String> collocations
    ) {}
    public record VocabPackReq(List<VocabItem> items) {}

    public record ClauseItem(String type, String text, String role) {}
    public record SentenceItem(
            String sentence, String source, String subjectTag, Integer priority,
            List<String> mainTexts, List<String> logicSignals, List<ClauseItem> clauses, String translation
    ) {}
    public record SentencePackReq(List<SentenceItem> items) {}

    public record ImportResult(int created, int merged) {}
}
