package com.kaoyan.boya.controller;

import com.kaoyan.boya.common.ApiResponse;
import com.kaoyan.boya.domain.entity.AgentMessage;
import com.kaoyan.boya.domain.entity.AgentSession;
import com.kaoyan.boya.service.AgentContextService;
import com.kaoyan.boya.service.BoyaAgentService;
import com.kaoyan.boya.service.ExportService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AgentExportController {
    private final AgentContextService contextService;
    private final BoyaAgentService agentService;
    private final ExportService exportService;

    public AgentExportController(
            AgentContextService contextService,
            BoyaAgentService agentService,
            ExportService exportService) {
        this.contextService = contextService;
        this.agentService = agentService;
        this.exportService = exportService;
    }

    @GetMapping("/agent/study-context")
    public ApiResponse<AgentContextService.StudyContextSnapshot> studyContext() {
        return ApiResponse.ok(contextService.buildStudyContext());
    }

    @PostMapping("/agent/prompt-preview")
    public ApiResponse<Map<String, String>> promptPreview(@RequestBody PromptPreviewReq req) {
        String prompt = contextService.buildCopyablePrompt(req.focusContextText(), req.question());
        return ApiResponse.ok(Map.of("prompt", prompt));
    }

    @GetMapping("/agent/sessions")
    public ApiResponse<List<AgentSession>> listSessions() {
        return ApiResponse.ok(agentService.listSessions());
    }

    @GetMapping("/agent/sessions/{id}/messages")
    public ApiResponse<List<AgentMessage>> listMessages(@PathVariable Long id) {
        return ApiResponse.ok(agentService.listMessages(id));
    }

    @DeleteMapping("/agent/sessions/{id}")
    public ApiResponse<Void> deleteSession(@PathVariable Long id) {
        agentService.deleteSession(id);
        return ApiResponse.ok(null);
    }

    @PostMapping(value = "/agent/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(
            @RequestBody BoyaAgentService.ChatReq req,
            @RequestHeader(value = "X-LLM-Key", required = false) String headerApiKey) {
        return agentService.streamChat(req, headerApiKey);
    }

    @GetMapping("/export/snapshot")
    public ApiResponse<Map<String, Object>> exportSnapshot() {
        return ApiResponse.ok(exportService.exportFullSnapshot());
    }

    public record PromptPreviewReq(String focusContextText, String question) {}
}
