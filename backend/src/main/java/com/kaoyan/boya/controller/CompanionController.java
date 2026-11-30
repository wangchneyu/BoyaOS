package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.domain.entity.AgentMemory;
import com.kaoyan.boya.service.CompanionService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/companion")
public class CompanionController {
    private final CompanionService companionService;

    public CompanionController(CompanionService companionService) {
        this.companionService = companionService;
    }

    @GetMapping("/memories")
    public ApiResponse<List<AgentMemory>> listMemories() {
        return ApiResponse.ok(companionService.listMemories());
    }

    @PostMapping("/memories")
    public ApiResponse<AgentMemory> createMemory(@RequestBody CompanionService.MemoryReq req) {
        return ApiResponse.ok(companionService.createMemory(req));
    }

    @PutMapping("/memories/{id}")
    public ApiResponse<AgentMemory> updateMemory(@PathVariable Long id, @RequestBody CompanionService.MemoryReq req) {
        return ApiResponse.ok(companionService.updateMemory(id, req));
    }

    @DeleteMapping("/memories/{id}")
    public ApiResponse<Void> deleteMemory(@PathVariable Long id) {
        companionService.deleteMemory(id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/weather")
    public ApiResponse<CompanionService.WeatherBrief> weather() {
        return ApiResponse.ok(companionService.getWeatherBrief());
    }

    @GetMapping("/briefing")
    public ApiResponse<CompanionService.CompanionBriefing> briefing() {
        return ApiResponse.ok(companionService.getDailyBriefing());
    }
}
