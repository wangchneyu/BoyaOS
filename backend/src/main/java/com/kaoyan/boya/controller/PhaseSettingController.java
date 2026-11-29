package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.domain.entity.AppSetting;
import com.kaoyan.boya.domain.entity.StudyPhaseConfig;
import com.kaoyan.boya.service.PhaseSettingService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class PhaseSettingController {
    private final PhaseSettingService service;

    public PhaseSettingController(PhaseSettingService service) {
        this.service = service;
    }

    @GetMapping("/settings")
    public ApiResponse<AppSetting> getSettings() {
        return ApiResponse.ok(service.getSettings());
    }

    @PutMapping("/settings")
    public ApiResponse<AppSetting> updateSettings(@RequestBody PhaseSettingService.SettingUpdateReq req) {
        return ApiResponse.ok(service.updateSettings(req));
    }

    @GetMapping("/phases")
    public ApiResponse<List<StudyPhaseConfig>> listPhases() {
        return ApiResponse.ok(service.listPhases());
    }

    @GetMapping("/phases/current")
    public ApiResponse<PhaseSettingService.CurrentPhaseView> getCurrentPhase() {
        return ApiResponse.ok(service.getCurrentPhase());
    }

    @PutMapping("/phases/{code}")
    public ApiResponse<StudyPhaseConfig> updatePhase(
            @PathVariable String code,
            @RequestBody PhaseSettingService.PhaseUpdateReq req) {
        return ApiResponse.ok(service.updatePhase(code, req));
    }

    @PostMapping("/phases/override/{code}")
    public ApiResponse<PhaseSettingService.CurrentPhaseView> overridePhase(@PathVariable String code) {
        return ApiResponse.ok(service.overridePhase(code));
    }

    @PostMapping("/phases/auto")
    public ApiResponse<PhaseSettingService.CurrentPhaseView> resetAuto() {
        return ApiResponse.ok(service.resetAutoPhase());
    }
}
