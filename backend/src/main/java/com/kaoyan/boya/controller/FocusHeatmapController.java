package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.domain.entity.FocusSessionLog;
import com.kaoyan.boya.service.FocusHeatmapService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
public class FocusHeatmapController {
    private final FocusHeatmapService service;

    public FocusHeatmapController(FocusHeatmapService service) {
        this.service = service;
    }

    @GetMapping("/focus/running")
    public ApiResponse<List<FocusSessionLog>> listRunning() {
        return ApiResponse.ok(service.listRunningSessions());
    }

    @GetMapping("/focus/today")
    public ApiResponse<List<FocusSessionLog>> listToday() {
        return ApiResponse.ok(service.listTodaySessions());
    }

    @PostMapping("/focus/start")
    public ApiResponse<FocusSessionLog> start(@RequestBody FocusHeatmapService.StartFocusReq req) {
        return ApiResponse.ok(service.startSession(req));
    }

    @PostMapping("/focus/{id}/complete")
    public ApiResponse<FocusSessionLog> complete(
            @PathVariable Long id,
            @RequestBody FocusHeatmapService.CompleteFocusReq req) {
        return ApiResponse.ok(service.completeSession(id, req));
    }

    @PostMapping("/focus/{id}/abandon")
    public ApiResponse<FocusSessionLog> abandon(@PathVariable Long id) {
        return ApiResponse.ok(service.abandonSession(id));
    }

    @PostMapping("/focus/backfill")
    public ApiResponse<FocusSessionLog> backfill(@RequestBody FocusHeatmapService.BackfillFocusReq req) {
        return ApiResponse.ok(service.backfillToday(req));
    }

    @GetMapping("/heatmap")
    public ApiResponse<FocusHeatmapService.HeatmapResponse> heatmap(
            @RequestParam(defaultValue = "ALL") String subject,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.getHeatmap(subject, from, to));
    }

    @GetMapping("/insights/weekly")
    public ApiResponse<FocusHeatmapService.WeeklyInsights> weeklyInsights() {
        return ApiResponse.ok(service.getWeeklyInsights());
    }
}
