package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.kaoyan.boya.common.StudyDayClock;
import com.kaoyan.boya.domain.entity.AgentMemory;
import com.kaoyan.boya.domain.entity.DailyJournal;
import com.kaoyan.boya.domain.entity.FsrsCard;
import com.kaoyan.boya.domain.entity.KnowledgeEdge;
import com.kaoyan.boya.domain.entity.KnowledgeNode;
import com.kaoyan.boya.mapper.DailyJournalMapper;
import com.kaoyan.boya.mapper.FsrsCardMapper;
import com.kaoyan.boya.mapper.KnowledgeEdgeMapper;
import com.kaoyan.boya.mapper.KnowledgeNodeMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AgentContextService {
    private final PhaseSettingService phaseSettingService;
    private final FocusHeatmapService focusHeatmapService;
    private final FsrsCardMapper cardMapper;
    private final DailyJournalMapper journalMapper;
    private final KnowledgeNodeMapper nodeMapper;
    private final KnowledgeEdgeMapper edgeMapper;
    private final WellnessService wellnessService;
    private final CompanionService companionService;
    private final MistakeService mistakeService;

    public AgentContextService(
            PhaseSettingService phaseSettingService,
            FocusHeatmapService focusHeatmapService,
            FsrsCardMapper cardMapper,
            DailyJournalMapper journalMapper,
            KnowledgeNodeMapper nodeMapper,
            KnowledgeEdgeMapper edgeMapper,
            WellnessService wellnessService,
            CompanionService companionService,
            MistakeService mistakeService) {
        this.phaseSettingService = phaseSettingService;
        this.focusHeatmapService = focusHeatmapService;
        this.cardMapper = cardMapper;
        this.journalMapper = journalMapper;
        this.nodeMapper = nodeMapper;
        this.edgeMapper = edgeMapper;
        this.wellnessService = wellnessService;
        this.companionService = companionService;
        this.mistakeService = mistakeService;
    }

    /**
     * 聚合全周期学习上下文：严格隔离随笔日记正文，只读取客观精力评分与学习状态。
     * 严格声明 neverRefuseOutOfStage = true。
     */
    public StudyContextSnapshot buildStudyContext() {
        var phaseView = phaseSettingService.getCurrentPhase();
        var weekly = focusHeatmapService.getWeeklyInsights();
        OffsetDateTime now = OffsetDateTime.now();

        List<FsrsCard> stubborn = cardMapper.selectList(new LambdaQueryWrapper<FsrsCard>()
                        .eq(FsrsCard::getDomain, "EN_VOCAB")
                        .eq(FsrsCard::getSuspended, false)
                        .ge(FsrsCard::getLapses, 1)
                        .orderByDesc(FsrsCard::getLapses)
                        .orderByDesc(FsrsCard::getPriority)
                        .last("LIMIT 10"));

        List<StubbornWordInfo> stubbornList = stubborn.stream()
                .map(c -> new StubbornWordInfo(
                        c.getId(),
                        c.getFrontPayload().path("word").asText(""),
                        c.getBackPayload().path("contextMeaning").asText(""),
                        c.getLapses()
                )).toList();

        int vocabDue = Math.toIntExact(cardMapper.selectCount(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, "EN_VOCAB")
                .eq(FsrsCard::getSuspended, false)
                .le(FsrsCard::getDueAt, now)));

        int sentenceDue = Math.toIntExact(cardMapper.selectCount(new LambdaQueryWrapper<FsrsCard>()
                .eq(FsrsCard::getDomain, "EN_SENTENCE")
                .eq(FsrsCard::getSuspended, false)
                .le(FsrsCard::getDueAt, now)));

        LocalDate today = StudyDayClock.today();
        List<DailyJournal> recentJournals = journalMapper.selectList(new LambdaQueryWrapper<DailyJournal>()
                .ge(DailyJournal::getEntryDate, today.minusDays(6))
                .le(DailyJournal::getEntryDate, today));
        OptionalDouble avgEnergy = recentJournals.stream()
                .filter(j -> j.getEnergyScore() != null)
                .mapToInt(DailyJournal::getEnergyScore)
                .average();

        // 408 知识图谱状态汇总
        List<KnowledgeNode> nodes = nodeMapper.selectList(null);
        List<KnowledgeEdge> edges = edgeMapper.selectList(null);
        KnowledgeGraphContext graphContext = buildGraphContext(nodes, edges);

        // V2 身心稳态（睡眠/饮食）+ 天气穿衣 + 个人长期记忆
        WellnessService.WeeklyWellnessView weeklyWellness = wellnessService.getWeeklyWellness();
        CompanionService.WeatherBrief weather = companionService.getWeatherBrief();
        List<String> personalMemories = companionService.listMemories().stream()
                .filter(m -> Boolean.TRUE.equals(m.getPinned()))
                .map(m -> "[" + m.getCategory() + "] " + m.getContent())
                .toList();
        WellnessContext wellnessContext = new WellnessContext(
                weeklyWellness.avgSleepHours(),
                weeklyWellness.avgSleepScore(),
                weeklyWellness.huaweiImportedDays(),
                weeklyWellness.carbCrashDays(),
                weeklyWellness.lateCaffeineDays(),
                weeklyWellness.insights(),
                weather
        );

        MistakeService.MistakeStats mistakeStats = mistakeService.getStats();
        List<MistakeService.MistakeView> dueMistakes = mistakeService.listMistakes(null, null, null, true, null, null)
                .stream().limit(8).toList();

        AgentPolicy policy = new AgentPolicy(
                "SOFT_CONTEXT_BRIDGING",
                true,
                "你是用户的全维个人考研陪伴（吃穿住行学）：优先结合当前阶段、408图谱、数一/408错题短板、近期睡眠/饮食与天气穿衣给出有温度的建议；若用户提问涉及未开始阶段或超前知识点，必须正常完整解答，绝不拒绝或报错，仅可顺带补充前置知识联系。"
        );

        return new StudyContextSnapshot(
                phaseView.settings().getTargetSchool(),
                phaseView.activePhase().getPhaseCode(),
                phaseView.activePhase().getPhaseName(),
                phaseView.mode(),
                phaseView.examDate(),
                phaseView.countdownDays(),
                Boolean.TRUE.equals(phaseView.settings().getBufferMode()),
                new WeeklyBalance(
                        weekly.deepBlocks(),
                        weekly.passiveBlocks(),
                        weekly.weeklyRecallRate(),
                        weekly.subjectMinutes(),
                        avgEnergy.isPresent() ? Math.round(avgEnergy.getAsDouble() * 10.0) / 10.0 : null
                ),
                vocabDue,
                sentenceDue,
                stubbornList,
                graphContext,
                wellnessContext,
                personalMemories,
                mistakeStats,
                dueMistakes,
                policy
        );
    }

    public String buildCopyablePrompt(String focusContextText, String userQuestion) {
        StudyContextSnapshot ctx = buildStudyContext();
        StringBuilder sb = new StringBuilder();
        sb.append("你是「筑塔 · BoyaOS」的考研专属助教（服务 28 考研北京大学计算机学院 081200 学硕 · 11408）。\n");
        sb.append("【当前备考状态】\n");
        sb.append("- 阶段：").append(ctx.activePhaseCode()).append("（").append(ctx.activePhaseName()).append("，模式：").append(ctx.phaseMode()).append("）\n");
        sb.append("- 距离初试：").append(ctx.examCountdownDays()).append(" 天 | 缓冲模式：").append(ctx.bufferMode() ? "开启" : "关闭").append("\n");
        sb.append("- 近7日专注块：高质量自主输出 ").append(ctx.weeklyBalance().deepBlocks())
          .append(" 块 / 被动听课 ").append(ctx.weeklyBalance().passiveBlocks())
          .append(" 块 | 各科分钟分布：").append(ctx.weeklyBalance().subjectMinutes()).append("\n");
        sb.append("- FSRS 周留存率：").append(Math.round(ctx.weeklyBalance().weeklyRecallRate() * 100)).append("% | 待复习词：")
          .append(ctx.vocabDueCount()).append("，长难句：").append(ctx.sentenceDueCount()).append("\n");
        if (ctx.weeklyBalance().avgEnergyScore() != null) {
            sb.append("- 近7日客观精力均分：").append(ctx.weeklyBalance().avgEnergyScore()).append("/5\n");
        }
        if (!ctx.stubbornVocab().isEmpty()) {
            sb.append("- 高频遗忘顽固词：")
              .append(ctx.stubbornVocab().stream().map(StubbornWordInfo::word).collect(Collectors.joining(", ")))
              .append("\n");
        }
        if (!ctx.knowledgeGraphContext().completedNodes().isEmpty() || !ctx.knowledgeGraphContext().learningNodes().isEmpty()) {
            sb.append("- 408 图谱已掌握：").append(ctx.knowledgeGraphContext().completedNodes())
              .append(" | 正在学：").append(ctx.knowledgeGraphContext().learningNodes()).append("\n");
        }
        if (ctx.wellnessContext() != null) {
            var w = ctx.wellnessContext();
            sb.append("- 近7日身心稳态：日均睡眠 ").append(w.avgSleepHours() != null ? w.avgSleepHours() + "h" : "未记录")
              .append(" | 华为睡眠均分 ").append(w.avgSleepScore() != null ? w.avgSleepScore() : "暂无")
              .append(" | 午餐高碳水 ").append(w.carbCrashDays()).append("天")
              .append(" | 14点后咖啡因 ").append(w.lateCaffeineDays()).append("天\n");
            if (w.weather() != null) {
                sb.append("- 今日天气与穿衣（").append(w.weather().city()).append("）：")
                  .append(w.weather().condition()).append(" ").append(w.weather().clothingTip()).append("\n");
            }
        }
        if (ctx.personalMemories() != null && !ctx.personalMemories().isEmpty()) {
            sb.append("- 个人长期习惯与偏好：\n");
            for (String mem : ctx.personalMemories()) {
                sb.append("  * ").append(mem).append("\n");
            }
        }
        sb.append("【重要准则】").append(ctx.agentPolicy().instruction()).append("\n");
        if (focusContextText != null && !focusContextText.isBlank()) {
            sb.append("\n【我当前屏幕上正在看的内容】\n").append(focusContextText.trim()).append("\n");
        }
        if (userQuestion != null && !userQuestion.isBlank()) {
            sb.append("\n【我的问题】\n").append(userQuestion.trim());
        }
        return sb.toString();
    }

    private KnowledgeGraphContext buildGraphContext(List<KnowledgeNode> nodes, List<KnowledgeEdge> edges) {
        if (nodes.isEmpty()) {
            return new KnowledgeGraphContext(List.of(), List.of(), List.of(), List.of());
        }
        Map<Long, KnowledgeNode> nodeMap = nodes.stream().collect(Collectors.toMap(KnowledgeNode::getId, n -> n));
        List<String> completed = new ArrayList<>();
        List<String> learning = new ArrayList<>();
        List<String> notStarted = new ArrayList<>();
        for (KnowledgeNode n : nodes) {
            String label = n.getSubject() + ":" + n.getTitle();
            switch (n.getMasteryStatus()) {
                case "COMPLETED" -> completed.add(label);
                case "LEARNING" -> learning.add(label);
                default -> notStarted.add(label);
            }
        }
        List<String> crossLinks = new ArrayList<>();
        for (KnowledgeEdge e : edges) {
            KnowledgeNode src = nodeMap.get(e.getSourceNodeId());
            KnowledgeNode dst = nodeMap.get(e.getTargetNodeId());
            if (src != null && dst != null
                    && ("LEARNING".equals(dst.getMasteryStatus()) && "COMPLETED".equals(src.getMasteryStatus()))) {
                crossLinks.add(src.getSubject() + ":" + src.getTitle()
                        + " -[" + e.getRelationType() + "]-> "
                        + dst.getSubject() + ":" + dst.getTitle());
            }
        }
        return new KnowledgeGraphContext(completed, learning, notStarted, crossLinks);
    }

    public record StubbornWordInfo(Long cardId, String word, String contextMeaning, Integer lapses) {}
    public record WeeklyBalance(int deepBlocks, int passiveBlocks, double weeklyRecallRate, Map<String, Integer> subjectMinutes, Double avgEnergyScore) {}
    public record KnowledgeGraphContext(List<String> completedNodes, List<String> learningNodes, List<String> notStartedNodes, List<String> crossLinksForCurrentLearning) {}
    public record WellnessContext(
            Double avgSleepHours,
            Integer avgSleepScore,
            int huaweiImportedDays,
            int carbCrashDays,
            int lateCaffeineDays,
            List<String> insights,
            CompanionService.WeatherBrief weather
    ) {}
    public record AgentPolicy(String mode, boolean neverRefuseOutOfStage, String instruction) {}

    public record StudyContextSnapshot(
            String targetSchool,
            String activePhaseCode,
            String activePhaseName,
            String phaseMode,
            LocalDate examDate,
            long examCountdownDays,
            boolean bufferMode,
            WeeklyBalance weeklyBalance,
            int vocabDueCount,
            int sentenceDueCount,
            List<StubbornWordInfo> stubbornVocab,
            KnowledgeGraphContext knowledgeGraphContext,
            WellnessContext wellnessContext,
            List<String> personalMemories,
            MistakeService.MistakeStats mistakeStats,
            List<MistakeService.MistakeView> dueMistakes,
            AgentPolicy agentPolicy
    ) {}
}
