package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.domain.entity.DailyHabitLog;
import com.kaoyan.boya.service.HabitService;
import com.kaoyan.boya.service.JournalService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
public class HabitJournalController {
    private final HabitService habitService;
    private final JournalService journalService;

    public HabitJournalController(HabitService habitService, JournalService journalService) {
        this.habitService = habitService;
        this.journalService = journalService;
    }

    @GetMapping("/habits/today")
    public ApiResponse<DailyHabitLog> getTodayHabits() {
        return ApiResponse.ok(habitService.getOrInitToday());
    }

    @PostMapping("/habits/today/toggle")
    public ApiResponse<DailyHabitLog> toggleHabit(@RequestBody HabitService.ToggleHabitReq req) {
        return ApiResponse.ok(habitService.toggleHabit(req));
    }

    @PostMapping("/habits/today/neural-replay")
    public ApiResponse<DailyHabitLog> neuralReplay() {
        return ApiResponse.ok(habitService.incrementNeuralReplay());
    }

    @PostMapping("/habits/today/english-time")
    public ApiResponse<DailyHabitLog> addEnglishTime(@RequestBody HabitService.AddEnglishTimeReq req) {
        return ApiResponse.ok(habitService.addEnglishStudySeconds(req.deltaSeconds()));
    }

    @GetMapping("/journal/{date}")
    public ApiResponse<JournalService.JournalView> getJournal(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(journalService.getJournal(date));
    }

    @PutMapping("/journal/{date}")
    public ApiResponse<JournalService.JournalView> saveJournal(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody JournalService.SaveJournalReq req) {
        return ApiResponse.ok(journalService.saveJournal(date, req));
    }

    @PostMapping("/journal/{date}/sync-snapshot")
    public ApiResponse<JournalService.JournalView> syncSnapshot(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(journalService.syncSnapshot(date));
    }

    @GetMapping("/journal/calendar")
    public ApiResponse<List<JournalService.JournalCalendarItem>> calendar(
            @RequestParam(required = false) String month) {
        return ApiResponse.ok(journalService.listMonthCalendar(month));
    }
}
