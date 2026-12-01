package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.service.VocabDictService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/dict")
public class VocabDictController {
    private final VocabDictService dictService;

    public VocabDictController(VocabDictService dictService) {
        this.dictService = dictService;
    }

    @GetMapping("/stats")
    public ApiResponse<VocabDictService.DictStats> stats() {
        return ApiResponse.ok(dictService.getStats());
    }

    @GetMapping("/lookup")
    public ApiResponse<List<VocabDictService.DictSearchResult>> lookup(
            @RequestParam(required = false, defaultValue = "") String q,
            @RequestParam(required = false, defaultValue = "ALL") String scope,
            @RequestParam(required = false, defaultValue = "24") Integer limit) {
        return ApiResponse.ok(dictService.lookup(q, scope, limit));
    }

    @PostMapping("/import-book")
    public ApiResponse<VocabDictService.BookImportResult> importBook(@RequestBody VocabDictService.ImportBookReq req) {
        return ApiResponse.ok(dictService.importBook(req));
    }

    @PostMapping("/add-word")
    public ApiResponse<VocabDictService.AddWordResult> addWord(@RequestBody VocabDictService.AddWordReq req) {
        return ApiResponse.ok(dictService.addOrMergeWord(req));
    }

    @PostMapping("/ai-draft")
    public ApiResponse<VocabDictService.AiDraftCard> aiDraft(
            @RequestBody VocabDictService.AiDraftReq req,
            @RequestHeader(value = "X-LLM-Api-Key", required = false) String apiKey) {
        return ApiResponse.ok(dictService.draftUnknownWord(req, apiKey));
    }
}
