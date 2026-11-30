package com.kaoyan.boya.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.service.WellnessService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/wellness")
public class WellnessController {
    private final WellnessService wellnessService;

    public WellnessController(WellnessService wellnessService) {
        this.wellnessService = wellnessService;
    }

    @PutMapping("/{date}")
    public ApiResponse<JsonNode> saveDaily(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody JsonNode payload) {
        return ApiResponse.ok(wellnessService.saveDailyWellness(date, payload));
    }

    @PostMapping("/import/huawei")
    public ApiResponse<WellnessService.HuaweiImportResult> importHuawei(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(wellnessService.importHuaweiSleepFile(file));
    }

    @GetMapping("/weekly")
    public ApiResponse<WellnessService.WeeklyWellnessView> weekly() {
        return ApiResponse.ok(wellnessService.getWeeklyWellness());
    }
}
