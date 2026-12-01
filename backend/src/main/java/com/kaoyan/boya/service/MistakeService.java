package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.domain.entity.KnowledgeNode;
import com.kaoyan.boya.domain.entity.MistakeRecord;
import com.kaoyan.boya.mapper.KnowledgeNodeMapper;
import com.kaoyan.boya.mapper.MistakeRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class MistakeService {
    private static final Set<String> VALID_SUBJECTS = Set.of("MATH", "CS408", "ENGLISH", "POLITICS");
    private static final Set<String> VALID_REASONS = Set.of("CONCEPT_GAP", "CALC_ERROR", "METHOD_STUCK", "TRAP");

    private final MistakeRecordMapper mistakeMapper;
    private final KnowledgeNodeMapper nodeMapper;

    public MistakeService(MistakeRecordMapper mistakeMapper, KnowledgeNodeMapper nodeMapper) {
        this.mistakeMapper = mistakeMapper;
        this.nodeMapper = nodeMapper;
    }

    public List<MistakeView> listMistakes(
            String subject, Long nodeId, String reason, Boolean dueOnly, Integer masteryLevel, String q) {
        LambdaQueryWrapper<MistakeRecord> qw = new LambdaQueryWrapper<>();
        if (subject != null && !subject.isBlank() && !"ALL".equalsIgnoreCase(subject)) {
            qw.eq(MistakeRecord::getSubject, subject.trim().toUpperCase());
        }
        if (nodeId != null) {
            qw.eq(MistakeRecord::getKnowledgeNodeId, nodeId);
        }
        if (reason != null && !reason.isBlank() && !"ALL".equalsIgnoreCase(reason)) {
            qw.eq(MistakeRecord::getMistakeReason, reason.trim().toUpperCase());
        }
        if (masteryLevel != null) {
            qw.eq(MistakeRecord::getMasteryLevel, masteryLevel.shortValue());
        }
        if (Boolean.TRUE.equals(dueOnly)) {
            qw.lt(MistakeRecord::getMasteryLevel, (short) 2)
              .le(MistakeRecord::getNextReviewAt, OffsetDateTime.now());
        }
        qw.orderByAsc(MistakeRecord::getMasteryLevel)
          .orderByAsc(MistakeRecord::getNextReviewAt)
          .orderByDesc(MistakeRecord::getId);

        List<MistakeRecord> list = mistakeMapper.selectList(qw);
        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            list = list.stream().filter(m ->
                    containsIgnoreCase(m.getTitle(), kw)
                    || containsIgnoreCase(m.getQuestionText(), kw)
                    || containsIgnoreCase(m.getSolutionNote(), kw)
                    || containsIgnoreCase(m.getSourceBook(), kw)
            ).toList();
        }

        Map<Long, String> nodeTitleMap = loadNodeTitles(list);
        return list.stream()
                .map(m -> toView(m, m.getKnowledgeNodeId() != null ? nodeTitleMap.get(m.getKnowledgeNodeId()) : null))
                .toList();
    }

    public MistakeStats getStats() {
        List<MistakeRecord> all = mistakeMapper.selectList(null);
        OffsetDateTime now = OffsetDateTime.now();
        int total = all.size();
        int dueTotal = 0;
        int masteredTotal = 0;
        Map<String, Integer> subjectTotal = new LinkedHashMap<>();
        Map<String, Integer> subjectDue = new LinkedHashMap<>();
        Map<String, Integer> reasonCounts = new LinkedHashMap<>();
        for (String s : List.of("MATH", "CS408", "ENGLISH", "POLITICS")) {
            subjectTotal.put(s, 0);
            subjectDue.put(s, 0);
        }

        for (MistakeRecord m : all) {
            String s = m.getSubject() != null ? m.getSubject() : "MATH";
            subjectTotal.merge(s, 1, Integer::sum);
            String r = m.getMistakeReason() != null ? m.getMistakeReason() : "CONCEPT_GAP";
            reasonCounts.merge(r, 1, Integer::sum);

            short lvl = m.getMasteryLevel() != null ? m.getMasteryLevel() : 0;
            if (lvl >= 2) {
                masteredTotal++;
            } else if (m.getNextReviewAt() == null || !m.getNextReviewAt().isAfter(now)) {
                dueTotal++;
                subjectDue.merge(s, 1, Integer::sum);
            }
        }
        return new MistakeStats(total, dueTotal, masteredTotal, subjectTotal, subjectDue, reasonCounts);
    }

    @Transactional
    public MistakeView createMistake(MistakeReq req) {
        String subj = req.subject() == null ? "MATH" : req.subject().trim().toUpperCase();
        if (!VALID_SUBJECTS.contains(subj)) {
            throw new BusinessException("无效学科（MATH/CS408/ENGLISH/POLITICS）");
        }
        if (req.title() == null || req.title().isBlank()) {
            throw new BusinessException("请填写错题标题或考点简述");
        }
        String reason = req.mistakeReason() == null ? "CONCEPT_GAP" : req.mistakeReason().trim().toUpperCase();
        if (!VALID_REASONS.contains(reason)) reason = "CONCEPT_GAP";

        OffsetDateTime now = OffsetDateTime.now();
        MistakeRecord rec = new MistakeRecord();
        rec.setSubject(subj);
        rec.setKnowledgeNodeId(req.knowledgeNodeId());
        rec.setTitle(req.title().trim());
        rec.setQuestionText(req.questionText() != null ? req.questionText().trim() : "");
        rec.setMistakeReason(reason);
        rec.setSolutionNote(req.solutionNote() != null ? req.solutionNote().trim() : "");
        rec.setSourceBook(req.sourceBook() != null ? req.sourceBook().trim() : "");
        rec.setMasteryLevel((short) 0);
        rec.setReviewCount(0);
        // 新错题默认 24 小时后进入首次防遗忘重刷，也可以立即重刷
        rec.setNextReviewAt(Boolean.TRUE.equals(req.dueImmediately()) ? now : now.plusHours(12));
        rec.setCreatedAt(now);
        rec.setUpdatedAt(now);
        mistakeMapper.insert(rec);

        String nodeTitle = resolveNodeTitle(rec.getKnowledgeNodeId());
        return toView(rec, nodeTitle);
    }

    @Transactional
    public MistakeView updateMistake(Long id, MistakeReq req) {
        MistakeRecord rec = mistakeMapper.selectById(id);
        if (rec == null) throw new BusinessException(404, "未找到错题记录");

        if (req.subject() != null && VALID_SUBJECTS.contains(req.subject().trim().toUpperCase())) {
            rec.setSubject(req.subject().trim().toUpperCase());
        }
        if (req.knowledgeNodeId() != null) {
            rec.setKnowledgeNodeId(req.knowledgeNodeId() > 0 ? req.knowledgeNodeId() : null);
        }
        if (req.title() != null && !req.title().isBlank()) rec.setTitle(req.title().trim());
        if (req.questionText() != null) rec.setQuestionText(req.questionText().trim());
        if (req.mistakeReason() != null && VALID_REASONS.contains(req.mistakeReason().trim().toUpperCase())) {
            rec.setMistakeReason(req.mistakeReason().trim().toUpperCase());
        }
        if (req.solutionNote() != null) rec.setSolutionNote(req.solutionNote().trim());
        if (req.sourceBook() != null) rec.setSourceBook(req.sourceBook().trim());
        rec.setUpdatedAt(OffsetDateTime.now());
        mistakeMapper.updateById(rec);

        return toView(rec, resolveNodeTitle(rec.getKnowledgeNodeId()));
    }

    @Transactional
    public MistakeView markReview(Long id, boolean passed) {
        MistakeRecord rec = mistakeMapper.selectById(id);
        if (rec == null) throw new BusinessException(404, "未找到错题记录");

        OffsetDateTime now = OffsetDateTime.now();
        int current = rec.getMasteryLevel() != null ? rec.getMasteryLevel() : 0;
        if (passed) {
            int next = Math.min(2, current + 1);
            rec.setMasteryLevel((short) next);
            rec.setNextReviewAt(next == 1 ? now.plusDays(3) : now.plusDays(21));
        } else {
            rec.setMasteryLevel((short) 0);
            rec.setNextReviewAt(now);
        }
        rec.setReviewCount((rec.getReviewCount() != null ? rec.getReviewCount() : 0) + 1);
        rec.setLastReviewedAt(now);
        rec.setUpdatedAt(now);
        mistakeMapper.updateById(rec);
        return toView(rec, resolveNodeTitle(rec.getKnowledgeNodeId()));
    }

    @Transactional
    public void deleteMistake(Long id) {
        mistakeMapper.deleteById(id);
    }

    private String resolveNodeTitle(Long nodeId) {
        if (nodeId == null) return null;
        KnowledgeNode n = nodeMapper.selectById(nodeId);
        return n != null ? n.getTitle() : null;
    }

    private Map<Long, String> loadNodeTitles(List<MistakeRecord> list) {
        Set<Long> ids = list.stream().map(MistakeRecord::getKnowledgeNodeId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) return Collections.emptyMap();
        return nodeMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(KnowledgeNode::getId, KnowledgeNode::getTitle));
    }

    private boolean containsIgnoreCase(String text, String kw) {
        return text != null && text.toLowerCase().contains(kw);
    }

    private MistakeView toView(MistakeRecord m, String nodeTitle) {
        OffsetDateTime now = OffsetDateTime.now();
        short lvl = m.getMasteryLevel() != null ? m.getMasteryLevel() : 0;
        boolean dueNow = lvl < 2 && (m.getNextReviewAt() == null || !m.getNextReviewAt().isAfter(now));
        return new MistakeView(
                m.getId(), m.getSubject(), m.getKnowledgeNodeId(), nodeTitle,
                m.getTitle(), m.getQuestionText(), m.getMistakeReason(), m.getSolutionNote(),
                m.getSourceBook(), lvl, dueNow,
                m.getReviewCount() != null ? m.getReviewCount() : 0,
                m.getNextReviewAt(), m.getLastReviewedAt(), m.getUpdatedAt()
        );
    }

    public record MistakeReq(
            String subject,
            Long knowledgeNodeId,
            String title,
            String questionText,
            String mistakeReason,
            String solutionNote,
            String sourceBook,
            Boolean dueImmediately
    ) {}

    public record MistakeView(
            Long id,
            String subject,
            Long knowledgeNodeId,
            String knowledgeNodeTitle,
            String title,
            String questionText,
            String mistakeReason,
            String solutionNote,
            String sourceBook,
            int masteryLevel,
            boolean dueNow,
            int reviewCount,
            OffsetDateTime nextReviewAt,
            OffsetDateTime lastReviewedAt,
            OffsetDateTime updatedAt
    ) {}

    public record MistakeStats(
            int total,
            int dueTotal,
            int masteredTotal,
            Map<String, Integer> subjectTotal,
            Map<String, Integer> subjectDue,
            Map<String, Integer> reasonCounts
    ) {}
}
