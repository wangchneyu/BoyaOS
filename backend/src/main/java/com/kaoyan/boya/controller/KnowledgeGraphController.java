package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.domain.entity.KnowledgeEdge;
import com.kaoyan.boya.domain.entity.KnowledgeNode;
import com.kaoyan.boya.service.KnowledgeGraphService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/graph")
public class KnowledgeGraphController {
    private final KnowledgeGraphService graphService;

    public KnowledgeGraphController(KnowledgeGraphService graphService) {
        this.graphService = graphService;
    }

    @GetMapping
    public ApiResponse<KnowledgeGraphService.GraphView> getGraph() {
        return ApiResponse.ok(graphService.getFullGraph());
    }

    @GetMapping("/recommend")
    public ApiResponse<List<KnowledgeGraphService.RecommendedNode>> recommend(
            @RequestParam(defaultValue = "3") int limit) {
        return ApiResponse.ok(graphService.getRecommendedNextNodes(limit));
    }

    @PutMapping("/nodes/{id}")
    public ApiResponse<KnowledgeNode> updateNode(
            @PathVariable Long id,
            @RequestBody KnowledgeGraphService.UpdateNodeReq req) {
        return ApiResponse.ok(graphService.updateNodeStatus(id, req));
    }

    @PostMapping("/nodes")
    public ApiResponse<KnowledgeNode> createNode(@RequestBody KnowledgeGraphService.CreateNodeReq req) {
        return ApiResponse.ok(graphService.createNode(req));
    }

    @DeleteMapping("/nodes/{id}")
    public ApiResponse<Void> deleteNode(@PathVariable Long id) {
        graphService.deleteNode(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/edges")
    public ApiResponse<KnowledgeEdge> createEdge(@RequestBody KnowledgeGraphService.CreateEdgeReq req) {
        return ApiResponse.ok(graphService.createEdge(req));
    }

    @DeleteMapping("/edges/{id}")
    public ApiResponse<Void> deleteEdge(@PathVariable Long id) {
        graphService.deleteEdge(id);
        return ApiResponse.ok(null);
    }
}
