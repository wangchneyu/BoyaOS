package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.common.StudyDayClock;
import com.kaoyan.boya.domain.entity.AppSetting;
import com.kaoyan.boya.domain.entity.FsrsCard;
import com.kaoyan.boya.domain.entity.FsrsReviewLog;
import com.kaoyan.boya.domain.entity.RootFamily;
import com.kaoyan.boya.mapper.FsrsCardMapper;
import com.kaoyan.boya.mapper.FsrsReviewLogMapper;
import com.kaoyan.boya.mapper.RootFamilyMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * FSRS (Free Spaced Repetition Scheduler, DSR 模型) 核心调度引擎。
 * 追踪 Difficulty(D), Stability(S), Retrievability(R)，按目标留存率精准排期。
 */
@Service
public class FsrsEngineService {
    // FSRS-4.5 标准默认参数集
    private static final double[] W = {
            0.4072, 1.1829, 3.1262, 15.4722, // w0..w3: 初始稳定性 S0(Again..Easy)
            7.2102, 0.5316, 1.0651, 0.0234,  // w4..w7: 初始难度与难度迭代
            1.6160, 0.1544, 1.0824,          // w8..w10: Recall 稳定性增长
            1.9813, 0.0953, 0.2975, 2.2042,  // w11..w14: Forget 遗忘后稳定性重算
            0.2407, 2.9466,                  // w15, w16: Hard / Easy 乘子
            0.5034, 0.6567                   // w17, w18: 短期记忆微调
    };
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final double DECAY = -0.5;
    private static final double FACTOR = 19.0 / 81.0;

    private final FsrsCardMapper cardMapper;
    private final FsrsReviewLogMapper logMapper;
    private final RootFamilyMapper rootMapper;
    private final PhaseSettingService phaseSettingService;

    public FsrsEngineService(
            FsrsCardMapper cardMapper,
            FsrsReviewLogMapper logMapper,
            RootFamilyMapper rootMapper,
            PhaseSettingService phaseSettingService) {
        this.cardMapper = cardMapper;
        this.logMapper = logMapper;
        this.rootMapper = rootMapper;
        this.phaseSettingService = phaseSettingService;
    }

    public DueQueueResponse getDueQueue(String domain, boolean interleaved) {
        return getDueQueue(domain, interleaved, 0, false);
    }

    public DueQueueResponse getDueQueue(String domain, boolean interleaved, int extraNew, boolean stubbornOnly) {
        String targetDomain = (domain == null || domain.isBlank()) ? "EN_VOCAB" : domain.trim().toUpperCase();
        var phaseView = phaseSettingService.getCurrentPhase();
        AppSetting settings = phaseView.settings();
        double targetRetention = phaseView.activePhase().getTargetRetention();
        boolean bufferMode = Boolean.TRUE.equals(settings.getBufferMode());
        OffsetDateTime now = OffsetDateTime.now();

        List<FsrsCard> dueCards = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, targetDomain)
                .eq(FsrsCard::getSuspended, false)
                .ne(FsrsCard::getState, "NEW")
                .le(FsrsCard::getDueAt, now));

        // 逾期时间越久、lapses 越高越优先
        dueCards.sort(Comparator
                .comparing((FsrsCard c) -> c.getLapses() == null ? 0 : c.getLapses()).reversed()
                .thenComparing(FsrsCard::getDueAt));

        List<FsrsCard> selected = new ArrayList<>();
        int dueTotal = dueCards.size();
        int newTotal = Math.toIntExact(cardMapper.selectCount(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, targetDomain)
                .eq(FsrsCard::getSuspended, false)
                .eq(FsrsCard::getState, "NEW")));

        if (stubbornOnly) {
            selected = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                    .eq(FsrsCard::getDomain, targetDomain)
                    .eq(FsrsCard::getSuspended, false)
                    .ge(FsrsCard::getLapses, 1)
                    .orderByDesc(FsrsCard::getLapses)
                    .orderByAsc(FsrsCard::getDueAt)
                    .last("LIMIT 50"));
        } else if (bufferMode) {
            int cap = settings.getBufferReviewCap() != null ? settings.getBufferReviewCap() : 25;
            selected.addAll(dueCards.stream().limit(cap).toList());
        } else {
            selected.addAll(dueCards);
            int learnedNewToday = countNewLearnedToday(targetDomain);
            int baseQuota = settings.getDailyNewLimit() != null ? settings.getDailyNewLimit() : 15;
            int safeExtra = Math.max(0, Math.min(extraNew, 50));
            int remainingQuota = Math.max(0, baseQuota - learnedNewToday) + safeExtra;
            if (remainingQuota > 0) {
                List<FsrsCard> newCards = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                        .eq(FsrsCard::getDomain, targetDomain)
                        .eq(FsrsCard::getSuspended, false)
                        .eq(FsrsCard::getState, "NEW")
                        .orderByDesc(FsrsCard::getPriority)
                        .orderByAsc(FsrsCard::getId)
                        .last("LIMIT " + remainingQuota));
                selected.addAll(newCards);
            }
        }

        if (interleaved && selected.size() > 2) {
            selected = interleaveByRoot(selected);
        }

        Map<Long, RootFamily> rootMap = loadRootMap(selected);
        List<CardView> cardViews = selected.stream()
                .map(c -> toCardView(c, c.getRootFamilyId() != null ? rootMap.get(c.getRootFamilyId()) : null, targetRetention, now))
                .toList();

        return new DueQueueResponse(
                targetDomain, bufferMode, targetRetention,
                dueTotal, newTotal, countReviewedToday(targetDomain), cardViews
        );
    }

    @Transactional
    public ReviewResult reviewCard(Long cardId, ReviewReq req) {
        FsrsCard card = cardMapper.selectById(cardId);
        if (card == null) {
            throw new BusinessException(404, "未找到卡片: " + cardId);
        }
        int rating = req.rating();
        if (rating < 1 || rating > 4) {
            throw new BusinessException("评分必须在 1(Again) 到 4(Easy) 之间");
        }

        var phaseView = phaseSettingService.getCurrentPhase();
        double targetRetention = phaseView.activePhase().getTargetRetention();
        OffsetDateTime now = OffsetDateTime.now();

        String stateBefore = card.getState();
        CardSnapshot beforeSnapshot = new CardSnapshot(
                card.getId(),
                card.getDifficulty(),
                card.getStability(),
                card.getReps(),
                card.getLapses(),
                card.getState(),
                card.getDueAt(),
                card.getLastReviewAt()
        );
        double elapsedDays = card.getLastReviewAt() == null ? 0.0
                : Math.max(0.0, Duration.between(card.getLastReviewAt(), now).toMinutes() / 1440.0);

        FsrsCalculation calc = calculateNext(card, rating, elapsedDays, targetRetention);

        card.setDifficulty(calc.nextD());
        card.setStability(calc.nextS());
        card.setState(calc.nextState());
        card.setReps((card.getReps() == null ? 0 : card.getReps()) + 1);
        if (rating == 1 && !"NEW".equals(stateBefore)) {
            card.setLapses((card.getLapses() == null ? 0 : card.getLapses()) + 1);
        }
        card.setLastReviewAt(now);
        card.setDueAt(calc.scheduledDays() < 1.0
                ? now.plusMinutes(Math.max(10, Math.round(calc.scheduledDays() * 1440.0)))
                : now.plusHours(Math.round(calc.scheduledDays() * 24.0)));
        cardMapper.updateById(card);

        String sessionMode = Boolean.TRUE.equals(phaseView.settings().getBufferMode())
                ? "BUFFER"
                : (Boolean.TRUE.equals(req.interleaved()) ? "INTERLEAVED" : "NORMAL");

        FsrsReviewLog log = new FsrsReviewLog();
        log.setCardId(card.getId());
        log.setRating((short) rating);
        log.setElapsedDays(Math.round(elapsedDays * 100.0) / 100.0);
        log.setScheduledDays(Math.round(calc.scheduledDays() * 100.0) / 100.0);
        log.setStateBefore(stateBefore);
        log.setStateAfter(calc.nextState());
        log.setSessionMode(sessionMode);
        log.setReviewedAt(now);
        logMapper.insert(log);

        RootFamily root = card.getRootFamilyId() != null ? rootMapper.selectById(card.getRootFamilyId()) : null;
        return new ReviewResult(toCardView(card, root, targetRetention, now), calc.scheduledDays(), log.getId(), beforeSnapshot);
    }

    @Transactional
    public CardView undoReview(UndoReviewReq req) {
        if (req == null || req.snapshot() == null || req.snapshot().cardId() == null) {
            throw new BusinessException("缺少可撤回的评分快照");
        }
        CardSnapshot snap = req.snapshot();
        FsrsCard card = cardMapper.selectById(snap.cardId());
        if (card == null) {
            throw new BusinessException(404, "未找到卡片");
        }
        card.setDifficulty(snap.difficulty());
        card.setStability(snap.stability());
        card.setReps(snap.reps());
        card.setLapses(snap.lapses());
        card.setState(snap.state());
        card.setDueAt(snap.dueAt());
        card.setLastReviewAt(snap.lastReviewAt());
        cardMapper.updateById(card);

        if (req.reviewLogId() != null) {
            logMapper.deleteById(req.reviewLogId());
        }

        double targetRetention = phaseSettingService.getCurrentPhase().activePhase().getTargetRetention();
        RootFamily root = card.getRootFamilyId() != null ? rootMapper.selectById(card.getRootFamilyId()) : null;
        return toCardView(card, root, targetRetention, OffsetDateTime.now());
    }

    @Transactional
    public CardView updateCardNote(Long cardId, UpdateCardNoteReq req) {
        FsrsCard card = cardMapper.selectById(cardId);
        if (card == null) {
            throw new BusinessException(404, "未找到卡片");
        }
        ObjectNode back = card.getBackPayload() != null ? card.getBackPayload().deepCopy() : MAPPER.createObjectNode();
        if (req.contextMeaning() != null) back.put("contextMeaning", req.contextMeaning().trim());
        if (req.polysemyWarning() != null) back.put("polysemyWarning", req.polysemyWarning().trim());
        if (req.rootBreakdown() != null) back.put("rootBreakdown", req.rootBreakdown().trim());
        if (req.memoryHook() != null) back.put("memoryHook", req.memoryHook().trim());
        if (req.collocations() != null) {
            back.set("collocations", MAPPER.valueToTree(req.collocations()));
        }
        card.setBackPayload(back);
        if (Boolean.TRUE.equals(req.bringForward())) {
            card.setSuspended(false);
            card.setDueAt(OffsetDateTime.now());
            if (card.getPriority() == null || card.getPriority() < 12) {
                card.setPriority((short) 12);
            }
        }
        cardMapper.updateById(card);

        double targetRetention = phaseSettingService.getCurrentPhase().activePhase().getTargetRetention();
        RootFamily root = card.getRootFamilyId() != null ? rootMapper.selectById(card.getRootFamilyId()) : null;
        return toCardView(card, root, targetRetention, OffsetDateTime.now());
    }

    @Transactional
    public FsrsCard toggleSuspend(Long cardId, Boolean suspended) {
        FsrsCard card = cardMapper.selectById(cardId);
        if (card == null) {
            throw new BusinessException(404, "未找到卡片");
        }
        boolean next = suspended != null ? suspended : !Boolean.TRUE.equals(card.getSuspended());
        card.setSuspended(next);
        cardMapper.updateById(card);
        return card;
    }

    public List<CardView> searchCards(String domain, String query, Boolean suspendedOnly) {
        return searchCards(domain, query, suspendedOnly, false);
    }

    public List<CardView> searchCards(String domain, String query, Boolean suspendedOnly, Boolean stubbornOnly) {
        LambdaQueryWrapper<FsrsCard> qw = new LambdaQueryWrapper<>();
        if (domain != null && !domain.isBlank()) {
            qw.eq(FsrsCard::getDomain, domain.trim().toUpperCase());
        }
        if (Boolean.TRUE.equals(suspendedOnly)) {
            qw.eq(FsrsCard::getSuspended, true);
        }
        if (Boolean.TRUE.equals(stubbornOnly)) {
            qw.ge(FsrsCard::getLapses, 1);
            qw.orderByDesc(FsrsCard::getLapses);
        }
        qw.orderByDesc(FsrsCard::getPriority).orderByDesc(FsrsCard::getId);
        List<FsrsCard> cards = cardMapper.selectList(qw);
        if (query != null && !query.isBlank()) {
            String q = query.trim().toLowerCase();
            cards = cards.stream().filter(c -> {
                String f = c.getFrontPayload() != null ? c.getFrontPayload().toString().toLowerCase() : "";
                String b = c.getBackPayload() != null ? c.getBackPayload().toString().toLowerCase() : "";
                return f.contains(q) || b.contains(q) || c.getSubjectTag().toLowerCase().contains(q);
            }).toList();
        }
        var phaseView = phaseSettingService.getCurrentPhase();
        Map<Long, RootFamily> rootMap = loadRootMap(cards);
        OffsetDateTime now = OffsetDateTime.now();
        return cards.stream()
                .limit(100)
                .map(c -> toCardView(c, c.getRootFamilyId() != null ? rootMap.get(c.getRootFamilyId()) : null, phaseView.activePhase().getTargetRetention(), now))
                .toList();
    }

    public List<RootFamilySummary> listRootFamilies() {
        List<RootFamily> roots = rootMapper.selectList(new LambdaQueryWrapper<RootFamily>()
                .orderByAsc(RootFamily::getId));
        List<FsrsCard> rootCards = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                .isNotNull(FsrsCard::getRootFamilyId));
        Map<Long, List<FsrsCard>> grouped = rootCards.stream()
                .collect(Collectors.groupingBy(FsrsCard::getRootFamilyId));
        return roots.stream()
                .map(r -> new RootFamilySummary(
                        r,
                        grouped.getOrDefault(r.getId(), List.of()).stream()
                                .map(c -> new RootWordBrief(
                                        c.getId(),
                                        c.getFrontPayload().path("word").asText(""),
                                        c.getBackPayload().path("contextMeaning").asText(""),
                                        c.getState(),
                                        Boolean.TRUE.equals(c.getSuspended())
                                )).toList()
                )).toList();
    }

    public FsrsCalculation calculateNext(FsrsCard card, int rating, double elapsedDays, double targetRetention) {
        String state = card.getState();
        double d = card.getDifficulty() != null ? card.getDifficulty() : 5.0;
        double s = card.getStability() != null ? card.getStability() : 0.0;

        if ("NEW".equals(state) || s <= 0.0) {
            double nextS = W[rating - 1];
            double nextD = clampD(W[4] - Math.exp(W[5] * (rating - 1)) + 1.0);
            if (rating == 1) {
                return new FsrsCalculation(nextD, nextS, "LEARNING", 0.01); // ~15 分钟内复测
            }
            String nextState = rating == 4 ? "REVIEW" : "LEARNING";
            double interval = rating == 4 ? nextInterval(nextS, targetRetention) : (rating == 3 ? 1.0 : 0.5);
            return new FsrsCalculation(nextD, nextS, nextState, interval);
        }

        double retrievability = Math.pow(1.0 + FACTOR * (elapsedDays / Math.max(0.1, s)), DECAY);
        double nextD = clampD(d - W[6] * (rating - 3));
        nextD = W[7] * W[4] + (1.0 - W[7]) * nextD; // 均值回归防难度极端漂移

        if (rating == 1) {
            double forgetS = W[11]
                    * Math.pow(nextD, -W[12])
                    * (Math.pow(s + 1.0, W[13]) - 1.0)
                    * Math.exp(W[14] * (1.0 - retrievability));
            forgetS = Math.max(0.2, Math.min(s, forgetS));
            return new FsrsCalculation(nextD, forgetS, "RELEARNING", 0.01);
        }

        double hardPenalty = rating == 2 ? W[15] : 1.0;
        double easyBonus = rating == 4 ? W[16] : 1.0;
        double stabilityFactor = 1.0 + Math.exp(W[8])
                * (11.0 - nextD)
                * Math.pow(s, -W[9])
                * (Math.exp((1.0 - retrievability) * W[10]) - 1.0)
                * hardPenalty
                * easyBonus;
        double nextS = Math.max(s + 0.1, s * stabilityFactor);
        double interval = Math.max(1.0, nextInterval(nextS, targetRetention));
        return new FsrsCalculation(nextD, nextS, "REVIEW", interval);
    }

    public double nextInterval(double stability, double targetRetention) {
        double r = Math.max(0.75, Math.min(0.98, targetRetention));
        double raw = (stability / FACTOR) * (Math.pow(r, 1.0 / DECAY) - 1.0);
        return Math.max(1.0, Math.round(raw * 10.0) / 10.0);
    }

    private double clampD(double d) {
        return Math.max(1.0, Math.min(10.0, Math.round(d * 100.0) / 100.0));
    }

    private Map<Integer, String> previewIntervals(FsrsCard card, double targetRetention, OffsetDateTime now) {
        double elapsed = card.getLastReviewAt() == null ? 0.0
                : Math.max(0.0, Duration.between(card.getLastReviewAt(), now).toMinutes() / 1440.0);
        Map<Integer, String> previews = new LinkedHashMap<>();
        for (int r = 1; r <= 4; r++) {
            double days = calculateNext(card, r, elapsed, targetRetention).scheduledDays();
            previews.put(r, formatDays(days));
        }
        return previews;
    }

    private String formatDays(double days) {
        if (days < 1.0 / 24.0) return "15分钟";
        if (days < 1.0) return Math.round(days * 24) + "小时";
        long rounded = Math.round(days);
        if (rounded >= 30) return (Math.round(rounded / 3.0) / 10.0) + "个月";
        return rounded + "天";
    }

    private List<FsrsCard> interleaveByRoot(List<FsrsCard> cards) {
        Map<String, Queue<FsrsCard>> buckets = new LinkedHashMap<>();
        for (FsrsCard c : cards) {
            String key = c.getRootFamilyId() != null ? "R_" + c.getRootFamilyId() : "TAG_" + c.getSubjectTag();
            buckets.computeIfAbsent(key, k -> new ArrayDeque<>()).add(c);
        }
        List<FsrsCard> result = new ArrayList<>(cards.size());
        while (result.size() < cards.size()) {
            for (Queue<FsrsCard> q : buckets.values()) {
                if (!q.isEmpty()) result.add(q.poll());
            }
        }
        return result;
    }

    private int countNewLearnedToday(String domain) {
        LocalDate today = StudyDayClock.today();
        OffsetDateTime start = OffsetDateTime.ofInstant(StudyDayClock.startOfStudyDay(today), StudyDayClock.DEFAULT_ZONE);
        OffsetDateTime end = OffsetDateTime.ofInstant(StudyDayClock.endOfStudyDay(today), StudyDayClock.DEFAULT_ZONE);
        List<FsrsReviewLog> logs = logMapper.selectList(new LambdaQueryWrapper<FsrsReviewLog>()
                .eq(FsrsReviewLog::getStateBefore, "NEW")
                .ge(FsrsReviewLog::getReviewedAt, start)
                .lt(FsrsReviewLog::getReviewedAt, end));
        if (logs.isEmpty()) return 0;
        Set<Long> cardIds = logs.stream().map(FsrsReviewLog::getCardId).collect(Collectors.toSet());
        Set<Long> domainCardIds = cardMapper.selectByIds(cardIds).stream()
                .filter(c -> domain.equalsIgnoreCase(c.getDomain()))
                .map(FsrsCard::getId)
                .collect(Collectors.toSet());
        return (int) logs.stream().filter(l -> domainCardIds.contains(l.getCardId())).count();
    }

    private int countReviewedToday(String domain) {
        LocalDate today = StudyDayClock.today();
        OffsetDateTime start = OffsetDateTime.ofInstant(StudyDayClock.startOfStudyDay(today), StudyDayClock.DEFAULT_ZONE);
        OffsetDateTime end = OffsetDateTime.ofInstant(StudyDayClock.endOfStudyDay(today), StudyDayClock.DEFAULT_ZONE);
        List<FsrsReviewLog> logs = logMapper.selectList(new LambdaQueryWrapper<FsrsReviewLog>()
                .ge(FsrsReviewLog::getReviewedAt, start)
                .lt(FsrsReviewLog::getReviewedAt, end));
        if (logs.isEmpty()) return 0;
        Set<Long> cardIds = logs.stream().map(FsrsReviewLog::getCardId).collect(Collectors.toSet());
        Set<Long> domainCardIds = cardMapper.selectByIds(cardIds).stream()
                .filter(c -> domain.equalsIgnoreCase(c.getDomain()))
                .map(FsrsCard::getId)
                .collect(Collectors.toSet());
        return (int) logs.stream().filter(l -> domainCardIds.contains(l.getCardId())).count();
    }

    private Map<Long, RootFamily> loadRootMap(List<FsrsCard> cards) {
        Set<Long> ids = cards.stream().map(FsrsCard::getRootFamilyId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) return Collections.emptyMap();
        return rootMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(RootFamily::getId, r -> r));
    }

    private CardView toCardView(FsrsCard c, RootFamily root, double targetRetention, OffsetDateTime now) {
        return new CardView(
                c.getId(), c.getDomain(), c.getSubjectTag(), c.getRootFamilyId(), root,
                c.getPriority(), Boolean.TRUE.equals(c.getSuspended()),
                c.getFrontPayload(), c.getBackPayload(),
                c.getDifficulty(), c.getStability(), c.getReps(), c.getLapses(),
                c.getState(), c.getDueAt(), previewIntervals(c, targetRetention, now)
        );
    }

    public List<CardView> listBySubjectTag(String domain, String tag) {
        String targetDomain = (domain == null || domain.isBlank()) ? "CS408_CONCEPT" : domain.trim().toUpperCase();
        String targetTag = tag == null ? "" : tag.trim();
        if (targetTag.isBlank()) return List.of();
        List<FsrsCard> cards = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, targetDomain)
                .eq(FsrsCard::getSubjectTag, targetTag)
                .eq(FsrsCard::getSuspended, false)
                .orderByAsc(FsrsCard::getDueAt)
                .orderByDesc(FsrsCard::getId));
        var phaseView = phaseSettingService.getCurrentPhase();
        double targetRetention = phaseView.activePhase().getTargetRetention();
        Map<Long, RootFamily> rootMap = loadRootMap(cards);
        OffsetDateTime now = OffsetDateTime.now();
        return cards.stream()
                .map(c -> toCardView(c, c.getRootFamilyId() != null ? rootMap.get(c.getRootFamilyId()) : null, targetRetention, now))
                .toList();
    }

    @Transactional
    public CardView createConceptCard(CreateConceptCardReq req) {
        String question = req.question() == null ? "" : req.question().trim();
        String answer = req.answer() == null ? "" : req.answer().trim();
        if (question.isBlank() || answer.isBlank()) {
            throw new BusinessException("抽背问题与参考答案不能为空");
        }
        String nodeCode = req.nodeCode() == null || req.nodeCode().isBlank() ? "CS408" : req.nodeCode().trim();
        String nodeTitle = req.nodeTitle() == null ? "" : req.nodeTitle().trim();
        String subject = req.subject() == null ? "CS408" : req.subject().trim().toUpperCase();
        String hint = req.hint() == null ? "" : req.hint().trim();

        OffsetDateTime now = OffsetDateTime.now();
        ObjectNode front = MAPPER.createObjectNode();
        front.put("question", question);
        front.put("nodeCode", nodeCode);
        front.put("nodeTitle", nodeTitle);
        front.put("subject", subject);

        ObjectNode back = MAPPER.createObjectNode();
        back.put("answer", answer);
        if (!hint.isBlank()) {
            back.put("hint", hint);
        }

        FsrsCard card = new FsrsCard();
        card.setDomain("CS408_CONCEPT");
        card.setSubjectTag(nodeCode);
        card.setPriority((short) 10);
        card.setSuspended(false);
        card.setDifficulty(5.0);
        card.setStability(0.0);
        card.setReps(0);
        card.setLapses(0);
        card.setState("NEW");
        card.setDueAt(now);
        card.setCreatedAt(now);
        card.setFrontPayload(front);
        card.setBackPayload(back);
        cardMapper.insert(card);

        var phaseView = phaseSettingService.getCurrentPhase();
        return toCardView(card, null, phaseView.activePhase().getTargetRetention(), now);
    }

    public List<ForecastDay> getDueForecast(String domain, int days) {
        String targetDomain = (domain == null || domain.isBlank()) ? "EN_VOCAB" : domain.trim().toUpperCase();
        int horizon = Math.max(1, Math.min(14, days));
        List<FsrsCard> activeCards = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, targetDomain)
                .eq(FsrsCard::getSuspended, false)
                .ne(FsrsCard::getState, "NEW")
                .isNotNull(FsrsCard::getDueAt));

        LocalDate today = StudyDayClock.today();
        List<ForecastDay> out = new ArrayList<>(horizon);
        for (int i = 0; i < horizon; i++) {
            LocalDate d = today.plusDays(i);
            OffsetDateTime start = OffsetDateTime.ofInstant(StudyDayClock.startOfStudyDay(d), StudyDayClock.DEFAULT_ZONE);
            OffsetDateTime end = OffsetDateTime.ofInstant(StudyDayClock.endOfStudyDay(d), StudyDayClock.DEFAULT_ZONE);
            final int dayIdx = i;
            int cnt = (int) activeCards.stream().filter(c -> {
                OffsetDateTime due = c.getDueAt();
                if (due == null) return false;
                if (dayIdx == 0) return due.isBefore(end);
                return !due.isBefore(start) && due.isBefore(end);
            }).count();
            String label = i == 0 ? "今天" : (i == 1 ? "明天" : d.getMonthValue() + "/" + d.getDayOfMonth());
            out.add(new ForecastDay(d.toString(), label, cnt));
        }
        return out;
    }

    public record FsrsCalculation(double nextD, double nextS, String nextState, double scheduledDays) {}
    public record ReviewReq(int rating, Boolean interleaved) {}

    public record CardView(
            Long id, String domain, String subjectTag, Long rootFamilyId, RootFamily rootFamily,
            Short priority, boolean suspended,
            com.fasterxml.jackson.databind.JsonNode frontPayload,
            com.fasterxml.jackson.databind.JsonNode backPayload,
            Double difficulty, Double stability, Integer reps, Integer lapses,
            String state, OffsetDateTime dueAt, Map<Integer, String> intervalPreviews
    ) {}

    public record DueQueueResponse(
            String domain, boolean bufferMode, double targetRetention,
            int dueTotal, int newTotal, int reviewedToday, List<CardView> cards
    ) {}

    public record CardSnapshot(
            Long cardId, Double difficulty, Double stability, Integer reps, Integer lapses,
            String state, OffsetDateTime dueAt, OffsetDateTime lastReviewAt
    ) {}
    public record ReviewResult(CardView card, double scheduledDays, Long reviewLogId, CardSnapshot previousSnapshot) {}
    public record UndoReviewReq(Long reviewLogId, CardSnapshot snapshot) {}
    public record UpdateCardNoteReq(
            String contextMeaning, String polysemyWarning, String rootBreakdown,
            String memoryHook, List<String> collocations, Boolean bringForward
    ) {}
    public record RootWordBrief(Long cardId, String word, String contextMeaning, String state, boolean suspended) {}
    public record RootFamilySummary(RootFamily root, List<RootWordBrief> words) {}
    public record CreateConceptCardReq(String nodeCode, String nodeTitle, String subject, String question, String answer, String hint) {}
    public record ForecastDay(String date, String label, int count) {}
}
