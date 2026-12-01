package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.service.MistakeService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/mistakes")
public class MistakeController {
    private final MistakeService mistakeService;

    public MistakeController(MistakeService mistakeService) {
        this.mistakeService = mistakeService;
    }

    @GetMapping
    public ApiResponse<List<MistakeService.MistakeView>> list(
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) Long nodeId,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false) Boolean dueOnly,
            @RequestParam(required = false) Integer masteryLevel,
            @RequestParam(required = false) String q) {
        return ApiResponse.ok(mistakeService.listMistakes(subject, nodeId, reason, dueOnly, masteryLevel, q));
    }

    @GetMapping("/stats")
    public ApiResponse<MistakeService.MistakeStats> stats() {
        return ApiResponse.ok(mistakeService.getStats());
    }

    @PostMapping
    public ApiResponse<MistakeService.MistakeView> create(@RequestBody MistakeService.MistakeReq req) {
        return ApiResponse.ok(mistakeService.createMistake(req));
    }

    @PutMapping("/{id}")
    public ApiResponse<MistakeService.MistakeView> update(
            @PathVariable Long id,
            @RequestBody MistakeService.MistakeReq req) {
        return ApiResponse.ok(mistakeService.updateMistake(id, req));
    }

    @PostMapping("/{id}/review")
    public ApiResponse<MistakeService.MistakeView> review(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body) {
        boolean passed = Boolean.TRUE.equals(body.get("passed"));
        return ApiResponse.ok(mistakeService.markReview(id, passed));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        mistakeService.deleteMistake(id);
        return ApiResponse.ok(null);
    }
}
