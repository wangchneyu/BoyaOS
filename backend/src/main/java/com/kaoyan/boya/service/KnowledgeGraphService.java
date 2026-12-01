package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.domain.entity.KnowledgeEdge;
import com.kaoyan.boya.domain.entity.KnowledgeNode;
import com.kaoyan.boya.domain.entity.MistakeRecord;
import com.kaoyan.boya.mapper.KnowledgeEdgeMapper;
import com.kaoyan.boya.mapper.KnowledgeNodeMapper;
import com.kaoyan.boya.mapper.MistakeRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
public class KnowledgeGraphService {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> VALID_SUBJECTS = Set.of("DS", "CO", "OS", "CN");
    private static final Set<String> VALID_STATUSES = Set.of("NOT_STARTED", "LEARNING", "COMPLETED");
    private static final Set<String> VALID_RELATIONS = Set.of("PREREQUISITE", "SHARED_MECHANISM", "ANALOGY", "EXTENDS");

    private final KnowledgeNodeMapper nodeMapper;
    private final KnowledgeEdgeMapper edgeMapper;
    private final MistakeRecordMapper mistakeMapper;

    public KnowledgeGraphService(
            KnowledgeNodeMapper nodeMapper,
            KnowledgeEdgeMapper edgeMapper,
            MistakeRecordMapper mistakeMapper) {
        this.nodeMapper = nodeMapper;
        this.edgeMapper = edgeMapper;
        this.mistakeMapper = mistakeMapper;
    }

    public GraphView getFullGraph() {
        List<KnowledgeNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<KnowledgeNode>()
                .orderByAsc(KnowledgeNode::getId));
        List<KnowledgeEdge> edges = edgeMapper.selectList(new LambdaQueryWrapper<KnowledgeEdge>()
                .orderByAsc(KnowledgeEdge::getId));

        Map<String, SubjectStat> stats = new LinkedHashMap<>();
        for (String s : List.of("DS", "CO", "OS", "CN")) {
            List<KnowledgeNode> subNodes = nodes.stream().filter(n -> s.equals(n.getSubject())).toList();
            int total = subNodes.size();
            int completed = (int) subNodes.stream().filter(n -> "COMPLETED".equals(n.getMasteryStatus())).count();
            int learning = (int) subNodes.stream().filter(n -> "LEARNING".equals(n.getMasteryStatus())).count();
            stats.put(s, new SubjectStat(total, completed, learning, total - completed - learning));
        }

        List<MistakeRecord> nodeMistakes = mistakeMapper.selectList(new LambdaQueryWrapper<MistakeRecord>()
                .isNotNull(MistakeRecord::getKnowledgeNodeId));
        Map<Long, Integer> totalByNode = new HashMap<>();
        Map<Long, Integer> dueByNode = new HashMap<>();
        OffsetDateTime now = OffsetDateTime.now();
        for (MistakeRecord m : nodeMistakes) {
            Long nid = m.getKnowledgeNodeId();
            totalByNode.merge(nid, 1, Integer::sum);
            short lvl = m.getMasteryLevel() != null ? m.getMasteryLevel() : 0;
            if (lvl < 2 && (m.getNextReviewAt() == null || !m.getNextReviewAt().isAfter(now))) {
                dueByNode.merge(nid, 1, Integer::sum);
            }
        }
        Map<Long, NodeMistakeCount> mistakeCounts = new LinkedHashMap<>();
        for (Long nid : totalByNode.keySet()) {
            mistakeCounts.put(nid, new NodeMistakeCount(totalByNode.getOrDefault(nid, 0), dueByNode.getOrDefault(nid, 0)));
        }

        return new GraphView(nodes, edges, stats, mistakeCounts);
    }

    @Transactional
    public KnowledgeNode updateNodeStatus(Long id, UpdateNodeReq req) {
        KnowledgeNode node = nodeMapper.selectById(id);
        if (node == null) throw new BusinessException(404, "知识点节点不存在");
        if (req.masteryStatus() != null) {
            String st = req.masteryStatus().trim().toUpperCase();
            if (!VALID_STATUSES.contains(st)) {
                throw new BusinessException("无效掌握状态: " + st);
            }
            node.setMasteryStatus(st);
        }
        if (req.title() != null && !req.title().isBlank()) {
            node.setTitle(req.title().trim());
        }
        if (req.summaryTags() != null) {
            ArrayNode arr = MAPPER.createArrayNode();
            for (String tag : req.summaryTags()) {
                if (tag != null && !tag.isBlank()) arr.add(tag.trim());
            }
            node.setSummaryTags(arr);
        }
        if (req.posX() != null) node.setPosX(req.posX());
        if (req.posY() != null) node.setPosY(req.posY());
        if (req.noteMd() != null) node.setNoteMd(req.noteMd());
        node.setUpdatedAt(OffsetDateTime.now());
        nodeMapper.updateById(node);
        return node;
    }

    @Transactional
    public KnowledgeNode createNode(CreateNodeReq req) {
        String subj = req.subject() == null ? "" : req.subject().trim().toUpperCase();
        if (!VALID_SUBJECTS.contains(subj)) throw new BusinessException("无效 408 学科（DS/CO/OS/CN）");
        if (req.title() == null || req.title().isBlank()) throw new BusinessException("节点名称不能为空");

        KnowledgeNode node = new KnowledgeNode();
        node.setSubject(subj);
        node.setNodeCode(subj + "_CUSTOM_" + (System.currentTimeMillis() % 100000));
        node.setTitle(req.title().trim());
        node.setMasteryStatus("NOT_STARTED");
        ArrayNode arr = MAPPER.createArrayNode();
        if (req.summaryTags() != null) {
            for (String t : req.summaryTags()) {
                if (t != null && !t.isBlank()) arr.add(t.trim());
            }
        }
        node.setSummaryTags(arr);
        node.setPosX(req.posX() != null ? req.posX() : 0.0);
        node.setPosY(req.posY() != null ? req.posY() : 0.0);
        node.setUpdatedAt(OffsetDateTime.now());
        nodeMapper.insert(node);
        return node;
    }

    @Transactional
    public KnowledgeEdge createEdge(CreateEdgeReq req) {
        if (req.sourceNodeId() == null || req.targetNodeId() == null) {
            throw new BusinessException("起止节点不能为空");
        }
        if (req.sourceNodeId().equals(req.targetNodeId())) {
            throw new BusinessException("不能连接自身节点");
        }
        String rel = req.relationType() == null ? "SHARED_MECHANISM" : req.relationType().trim().toUpperCase();
        if (!VALID_RELATIONS.contains(rel)) rel = "SHARED_MECHANISM";

        KnowledgeEdge existing = edgeMapper.selectOne(new LambdaQueryWrapper<KnowledgeEdge>()
                .eq(KnowledgeEdge::getSourceNodeId, req.sourceNodeId())
                .eq(KnowledgeEdge::getTargetNodeId, req.targetNodeId())
                .eq(KnowledgeEdge::getRelationType, rel));
        if (existing != null) {
            existing.setDescription(req.description() != null ? req.description().trim() : existing.getDescription());
            edgeMapper.updateById(existing);
            return existing;
        }

        KnowledgeEdge edge = new KnowledgeEdge();
        edge.setSourceNodeId(req.sourceNodeId());
        edge.setTargetNodeId(req.targetNodeId());
        edge.setRelationType(rel);
        edge.setDescription(req.description() != null ? req.description().trim() : "");
        edgeMapper.insert(edge);
        return edge;
    }

    @Transactional
    public void deleteNode(Long id) {
        nodeMapper.deleteById(id);
    }

    @Transactional
    public void deleteEdge(Long id) {
        edgeMapper.deleteById(id);
    }

    public record NodeMistakeCount(int total, int due) {}
    public record SubjectStat(int total, int completed, int learning, int notStarted) {}
    public record GraphView(
            List<KnowledgeNode> nodes,
            List<KnowledgeEdge> edges,
            Map<String, SubjectStat> stats,
            Map<Long, NodeMistakeCount> nodeMistakes
    ) {}
    public record UpdateNodeReq(String masteryStatus, String title, List<String> summaryTags, Double posX, Double posY, String noteMd) {}
    public record CreateNodeReq(String subject, String title, List<String> summaryTags, Double posX, Double posY) {}
    public record CreateEdgeReq(Long sourceNodeId, Long targetNodeId, String relationType, String description) {}
}
