package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.domain.entity.FsrsCard;
import com.kaoyan.boya.service.FsrsEngineService;
import com.kaoyan.boya.service.ImportService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class FsrsImportController {
    private final FsrsEngineService fsrsService;
    private final ImportService importService;

    public FsrsImportController(FsrsEngineService fsrsService, ImportService importService) {
        this.fsrsService = fsrsService;
        this.importService = importService;
    }

    @GetMapping("/cards/due")
    public ApiResponse<FsrsEngineService.DueQueueResponse> dueQueue(
            @RequestParam(defaultValue = "EN_VOCAB") String domain,
            @RequestParam(defaultValue = "true") boolean interleaved,
            @RequestParam(defaultValue = "0") int extraNew,
            @RequestParam(defaultValue = "false") boolean stubbornOnly) {
        return ApiResponse.ok(fsrsService.getDueQueue(domain, interleaved, extraNew, stubbornOnly));
    }

    @GetMapping("/cards/by-tag")
    public ApiResponse<List<FsrsEngineService.CardView>> byTag(
            @RequestParam(defaultValue = "CS408_CONCEPT") String domain,
            @RequestParam String tag) {
        return ApiResponse.ok(fsrsService.listBySubjectTag(domain, tag));
    }

    @PostMapping("/cards/concept")
    public ApiResponse<FsrsEngineService.CardView> createConceptCard(
            @RequestBody FsrsEngineService.CreateConceptCardReq req) {
        return ApiResponse.ok(fsrsService.createConceptCard(req));
    }

    @GetMapping("/cards/forecast")
    public ApiResponse<List<FsrsEngineService.ForecastDay>> forecast(
            @RequestParam(defaultValue = "EN_VOCAB") String domain,
            @RequestParam(defaultValue = "7") int days) {
        return ApiResponse.ok(fsrsService.getDueForecast(domain, days));
    }

    @GetMapping("/cards/search")
    public ApiResponse<List<FsrsEngineService.CardView>> search(
            @RequestParam(required = false) String domain,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean suspendedOnly,
            @RequestParam(required = false) Boolean stubbornOnly) {
        return ApiResponse.ok(fsrsService.searchCards(domain, q, suspendedOnly, stubbornOnly));
    }

    @PostMapping("/cards/{id}/review")
    public ApiResponse<FsrsEngineService.ReviewResult> review(
            @PathVariable Long id,
            @RequestBody FsrsEngineService.ReviewReq req) {
        return ApiResponse.ok(fsrsService.reviewCard(id, req));
    }

    @PostMapping("/cards/review-undo")
    public ApiResponse<FsrsEngineService.CardView> undoReview(@RequestBody FsrsEngineService.UndoReviewReq req) {
        return ApiResponse.ok(fsrsService.undoReview(req));
    }

    @PutMapping("/cards/{id}/note")
    public ApiResponse<FsrsEngineService.CardView> updateNote(
            @PathVariable Long id,
            @RequestBody FsrsEngineService.UpdateCardNoteReq req) {
        return ApiResponse.ok(fsrsService.updateCardNote(id, req));
    }

    @PostMapping("/cards/{id}/suspend")
    public ApiResponse<FsrsCard> suspend(
            @PathVariable Long id,
            @RequestParam(required = false) Boolean suspended) {
        return ApiResponse.ok(fsrsService.toggleSuspend(id, suspended));
    }

    @GetMapping("/roots")
    public ApiResponse<List<FsrsEngineService.RootFamilySummary>> roots() {
        return ApiResponse.ok(fsrsService.listRootFamilies());
    }

    @PostMapping("/import/vocab-pack")
    public ApiResponse<ImportService.ImportResult> importVocab(@RequestBody ImportService.VocabPackReq req) {
        return ApiResponse.ok(importService.importVocabPack(req));
    }

    @PostMapping("/import/sentences")
    public ApiResponse<ImportService.ImportResult> importSentences(@RequestBody ImportService.SentencePackReq req) {
        return ApiResponse.ok(importService.importSentences(req));
    }
}
