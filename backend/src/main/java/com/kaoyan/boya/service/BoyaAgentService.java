package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.domain.entity.AgentMessage;
import com.kaoyan.boya.domain.entity.AgentSession;
import com.kaoyan.boya.domain.entity.AppSetting;
import com.kaoyan.boya.mapper.AgentMessageMapper;
import com.kaoyan.boya.mapper.AgentSessionMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 原生轻量 BoyaAgent 流式引擎（Java 17 HttpClient + Spring SseEmitter）。
 * 支持 OpenAI 兼容协议（默认 deepseek-v4.1-flash）、4 个内置只读工具、以及受控导入建议解析。
 */
@Service
public class BoyaAgentService {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern ACTION_BLOCK_PATTERN = Pattern.compile("```boya-import-(vocab|sentence)\\s*([\\s\\S]*?)```");

    private final AgentSessionMapper sessionMapper;
    private final AgentMessageMapper messageMapper;
    private final AgentContextService contextService;
    private final PhaseSettingService phaseSettingService;
    private final ExecutorService executor = Executors.newCachedThreadPool();

    @Value("${boya.llm.api-key:}")
    private String envApiKey;

    public BoyaAgentService(
            AgentSessionMapper sessionMapper,
            AgentMessageMapper messageMapper,
            AgentContextService contextService,
            PhaseSettingService phaseSettingService) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.contextService = contextService;
        this.phaseSettingService = phaseSettingService;
    }

    public List<AgentSession> listSessions() {
        return sessionMapper.selectList(new LambdaQueryWrapper<AgentSession>()
                .orderByDesc(AgentSession::getUpdatedAt)
                .last("LIMIT 30"));
    }

    public List<AgentMessage> listMessages(Long sessionId) {
        return messageMapper.selectList(new LambdaQueryWrapper<AgentMessage>()
                .eq(AgentMessage::getSessionId, sessionId)
                .orderByAsc(AgentMessage::getId));
    }

    @Transactional
    public void deleteSession(Long sessionId) {
        sessionMapper.deleteById(sessionId);
    }

    public SseEmitter streamChat(ChatReq req, String headerApiKey) {
        SseEmitter emitter = new SseEmitter(180_000L);
        executor.submit(() -> executeStreamChat(req, headerApiKey, emitter));
        return emitter;
    }

    private void executeStreamChat(ChatReq req, String headerApiKey, SseEmitter emitter) {
        try {
            if (req.message() == null || req.message().isBlank()) {
                sendEvent(emitter, "error", Map.of("message", "请输入问题内容"));
                emitter.complete();
                return;
            }

            AppSetting setting = phaseSettingService.getSettings();
            String apiKey = (headerApiKey != null && !headerApiKey.isBlank()) ? headerApiKey.trim() : envApiKey;
            if (apiKey == null || apiKey.isBlank()) {
                sendEvent(emitter, "error", Map.of(
                        "code", "NO_API_KEY",
                        "message", "尚未配置大模型 API Key。你可以在抽屉右上角设置中填写本地临时 Key（或设置环境变量 BOYA_LLM_API_KEY），也可直接点击「一键复制上下文 Prompt」使用外部 AI。"
                ));
                emitter.complete();
                return;
            }

            AgentSession session = resolveOrCreateSession(req);
            saveMessage(session.getId(), "user", req.message().trim(), null);
            sendEvent(emitter, "session", Map.of("sessionId", session.getId(), "title", session.getTitle()));

            HttpClient client = buildHttpClient(setting);
            String endpoint = normalizeEndpoint(setting.getLlmBaseUrl());
            String model = (setting.getLlmModel() != null && !setting.getLlmModel().isBlank())
                    ? setting.getLlmModel().trim() : "deepseek-v4.1-flash";

            List<AgentMessage> history = listMessages(session.getId());
            ArrayNode messages = buildInitialMessages(history, req.focusContext(), req.contextDomain());
            ArrayNode tools = buildToolDefinitions();

            // 有界 Tool-Calling 回合（最多 3 轮只读取数）
            for (int round = 0; round < 3; round++) {
                ObjectNode nonStreamBody = MAPPER.createObjectNode();
                nonStreamBody.put("model", model);
                nonStreamBody.put("stream", false);
                nonStreamBody.set("messages", messages);
                nonStreamBody.set("tools", tools);

                JsonNode resp = callChatSync(client, endpoint, apiKey, nonStreamBody);
                JsonNode choice = resp.path("choices").path(0);
                JsonNode msgNode = choice.path("message");
                JsonNode toolCalls = msgNode.path("tool_calls");

                if (toolCalls.isArray() && !toolCalls.isEmpty()) {
                    messages.add(msgNode);
                    for (JsonNode tc : toolCalls) {
                        String tcId = tc.path("id").asText();
                        String fnName = tc.path("function").path("name").asText();
                        String fnArgs = tc.path("function").path("arguments").asText("{}");
                        sendEvent(emitter, "tool", Map.of("name", fnName));
                        String toolResult = executeReadOnlyTool(fnName, fnArgs, req.focusContext());

                        ObjectNode toolMsg = MAPPER.createObjectNode();
                        toolMsg.put("role", "tool");
                        toolMsg.put("tool_call_id", tcId);
                        toolMsg.put("content", toolResult);
                        messages.add(toolMsg);
                    }
                    continue;
                }

                // 若本轮模型没用 tool 直接给了完整回复，或结束工具回合后流式输出
                String directContent = msgNode.path("content").asText("");
                if (!directContent.isBlank()) {
                    streamChunksToClient(emitter, directContent);
                    finalizeAssistantMessage(session.getId(), directContent, emitter);
                    return;
                }
                break;
            }

            // 最终流式生成回答
            ObjectNode streamBody = MAPPER.createObjectNode();
            streamBody.put("model", model);
            streamBody.put("stream", true);
            streamBody.set("messages", messages);

            String fullText = callChatStream(client, endpoint, apiKey, streamBody, emitter);
            finalizeAssistantMessage(session.getId(), fullText, emitter);
        } catch (Exception ex) {
            try {
                sendEvent(emitter, "error", Map.of("message", "BoyaAgent 调用失败: " + ex.getMessage()));
                emitter.complete();
            } catch (Exception ignored) {
            }
        }
    }

    private void finalizeAssistantMessage(Long sessionId, String fullText, SseEmitter emitter) throws Exception {
        JsonNode actionPayload = parseAndValidateAction(fullText);
        AgentMessage saved = saveMessage(sessionId, "assistant", fullText, actionPayload);
        if (actionPayload != null) {
            sendEvent(emitter, "action", actionPayload);
        }
        sendEvent(emitter, "done", Map.of("messageId", saved.getId()));
        emitter.complete();
    }

    private void streamChunksToClient(SseEmitter emitter, String text) throws Exception {
        int step = 24;
        for (int i = 0; i < text.length(); i += step) {
            String piece = text.substring(i, Math.min(text.length(), i + step));
            sendEvent(emitter, "delta", Map.of("text", piece));
        }
    }

    private JsonNode callChatSync(HttpClient client, String endpoint, String apiKey, ObjectNode body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() >= 400) {
            throw new BusinessException("模型接口 HTTP " + response.statusCode() + ": " + response.body());
        }
        return MAPPER.readTree(response.body());
    }

    private String callChatStream(HttpClient client, String endpoint, String apiKey, ObjectNode body, SseEmitter emitter) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<java.io.InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() >= 400) {
            String err = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
            throw new BusinessException("模型流式接口 HTTP " + response.statusCode() + ": " + err);
        }

        StringBuilder full = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String payload = line.substring(5).trim();
                if (payload.isEmpty() || "[DONE]".equals(payload)) continue;
                JsonNode chunk = MAPPER.readTree(payload);
                String delta = chunk.path("choices").path(0).path("delta").path("content").asText("");
                if (!delta.isEmpty()) {
                    full.append(delta);
                    sendEvent(emitter, "delta", Map.of("text", delta));
                }
            }
        }
        return full.toString();
    }

    private String executeReadOnlyTool(String name, String argsJson, JsonNode focusContext) {
        try {
            var ctx = contextService.buildStudyContext();
            return switch (name) {
                case "get_study_overview" -> MAPPER.writeValueAsString(Map.of(
                        "phaseCode", ctx.activePhaseCode(),
                        "phaseName", ctx.activePhaseName(),
                        "examCountdownDays", ctx.examCountdownDays(),
                        "bufferMode", ctx.bufferMode(),
                        "weeklyBalance", ctx.weeklyBalance(),
                        "vocabDueCount", ctx.vocabDueCount(),
                        "sentenceDueCount", ctx.sentenceDueCount()
                ));
                case "get_stubborn_vocab" -> MAPPER.writeValueAsString(ctx.stubbornVocab());
                case "get_active_focus_item" -> focusContext != null ? focusContext.toString() : "{\"none\":true}";
                case "query_408_graph" -> MAPPER.writeValueAsString(Map.of(
                        "graph", ctx.knowledgeGraphContext(),
                        "policy", ctx.agentPolicy()
                ));
                case "get_wellness_and_lifestyle" -> MAPPER.writeValueAsString(ctx.wellnessContext());
                case "get_personal_memories" -> MAPPER.writeValueAsString(ctx.personalMemories());
                case "get_recent_mistakes" -> MAPPER.writeValueAsString(Map.of(
                        "stats", ctx.mistakeStats(),
                        "dueMistakes", ctx.dueMistakes()
                ));
                default -> "{\"error\":\"unknown_tool\"}";
            };
        } catch (Exception e) {
            return "{\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    /**
     * 程序化校验 Agent 建议入库的结构化 JSON，防止大模型生成坏格式或主干文本与原句不匹配。
     */
    private JsonNode parseAndValidateAction(String content) {
        Matcher m = ACTION_BLOCK_PATTERN.matcher(content);
        if (!m.find()) return null;
        String kind = m.group(1); // vocab | sentence
        String rawJson = m.group(2).trim();
        try {
            JsonNode parsed = MAPPER.readTree(rawJson);
            if ("sentence".equals(kind) && parsed.has("items") && parsed.get("items").isArray()) {
                ArrayNode cleanItems = MAPPER.createArrayNode();
                for (JsonNode item : parsed.get("items")) {
                    ObjectNode obj = item.deepCopy();
                    String sentence = obj.path("sentence").asText("");
                    if (obj.has("mainTexts") && obj.get("mainTexts").isArray()) {
                        ArrayNode validMain = MAPPER.createArrayNode();
                        for (JsonNode mt : obj.get("mainTexts")) {
                            String txt = mt.asText("");
                            if (!txt.isBlank() && sentence.contains(txt)) {
                                validMain.add(txt);
                            }
                        }
                        obj.set("mainTexts", validMain);
                    }
                    cleanItems.add(obj);
                }
                ObjectNode wrapper = MAPPER.createObjectNode();
                wrapper.put("kind", "SENTENCE");
                wrapper.set("items", cleanItems);
                return wrapper;
            }
            if ("vocab".equals(kind) && parsed.has("items") && parsed.get("items").isArray()) {
                ObjectNode wrapper = MAPPER.createObjectNode();
                wrapper.put("kind", "VOCAB");
                wrapper.set("items", parsed.get("items"));
                return wrapper;
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private ArrayNode buildInitialMessages(List<AgentMessage> history, JsonNode focusContext, String domain) {
        var ctx = contextService.buildStudyContext();
        String systemPrompt = """
                你是「筑塔 · BoyaOS」的全维个人考研陪伴 BoyaAgent，像一位懂技术、懂备考、也关心日常起居的老友，全程陪伴目标「北京大学计算机学院 081200 学硕（11408）」的备考者。
                你不仅懂用户的学习进度（数学一/408/英一/政治），也懂用户的睡眠（华为手表数据）、脑力饮食（三餐晕碳/咖啡因）、当地天气穿衣以及长期生活习惯。
                当前所处阶段：%s（%s），距初试 %d 天，缓冲模式：%s。
                核心准则：
                1. 【非阻塞原则】严禁因为知识超出当前学习阶段而拒绝回答或报错！即使提问涉及后续 408 未开始章节，也必须直接完整解答，再顺带指出知识联系。
                2. 【全维感知与主动关怀】涉及学习状态、睡眠饮食、天气穿衣或个人习惯偏好时，请主动调用只读工具获取真实数据，切忌编造；若发现连续睡眠不足或晕碳明显，给予有温度、可执行的生活与减负建议；绝对不索要用户的私密随笔正文。
                3. 【可直接入库的制卡规范】如果用户让你为某词扩充真题例句、或者解析一个英一长难句并加入词库，请在回答末尾附带一个带校验格式的块，前端会自动渲染「一键确认写入词库」按钮：
                   - 词汇包格式：```boya-import-vocab\\n{"items":[{"word":"...","phonetic":"...","rootText":"...","examples":[{"en":"...","highlight":"...","source":"BoyaAgent 增补"}],"contextMeaning":"...","polysemyWarning":"...","rootBreakdown":"...","memoryHook":"...","collocations":["..."]}]}\\n```
                   - 长难句格式：```boya-import-sentence\\n{"items":[{"sentence":"完整原句","source":"BoyaAgent 精析","mainTexts":["原句中精确子串1"],"logicSignals":["转折词"],"clauses":[{"type":"从句类型","text":"子串","role":"作用"}],"translation":"中文直译"}]}\\n```
                当前页面场景：%s
                """.formatted(
                ctx.activePhaseCode(), ctx.activePhaseName(), ctx.examCountdownDays(),
                ctx.bufferMode() ? "开启" : "关闭",
                domain != null ? domain : "GENERAL"
        );

        ArrayNode arr = MAPPER.createArrayNode();
        ObjectNode sys = MAPPER.createObjectNode();
        sys.put("role", "system");
        sys.put("content", systemPrompt);
        arr.add(sys);

        if (focusContext != null && !focusContext.isNull() && !focusContext.isEmpty()) {
            ObjectNode focusNote = MAPPER.createObjectNode();
            focusNote.put("role", "system");
            focusNote.put("content", "用户当前屏幕正在查看的焦点对象（供直接参照）：" + focusContext);
            arr.add(focusNote);
        }

        // 只带最近 10 条历史防止上下文膨胀
        int fromIdx = Math.max(0, history.size() - 10);
        for (int i = fromIdx; i < history.size(); i++) {
            AgentMessage m = history.get(i);
            ObjectNode item = MAPPER.createObjectNode();
            item.put("role", m.getRole());
            item.put("content", m.getContent());
            arr.add(item);
        }
        return arr;
    }

    private ArrayNode buildToolDefinitions() {
        ArrayNode tools = MAPPER.createArrayNode();
        tools.add(toolDef("get_study_overview", "读取用户当前备考阶段、近7日专注平衡度、FSRS待复习量与留存率"));
        tools.add(toolDef("get_stubborn_vocab", "读取用户近期遗忘次数最多的英一顽固词汇"));
        tools.add(toolDef("get_active_focus_item", "读取用户当前屏幕正打开的词汇卡、长难句或热力图信息"));
        tools.add(toolDef("query_408_graph", "查询 408 知识图谱各节点掌握阶段及跨科关联提示（仅作复习参考，超纲绝不拒答）"));
        tools.add(toolDef("get_wellness_and_lifestyle", "读取用户近7天睡眠（含华为手表精修数据）、饮食晕碳、咖啡因记录以及今日所在城市天气与穿衣建议"));
        tools.add(toolDef("get_personal_memories", "读取用户记录的个人长期生活习惯、饮食偏好、作息与沟通风格记忆"));
        tools.add(toolDef("get_recent_mistakes", "读取用户数学一/408等各科待重刷错题清单与错因统计"));
        return tools;
    }

    private ObjectNode toolDef(String name, String description) {
        ObjectNode fn = MAPPER.createObjectNode();
        fn.put("name", name);
        fn.put("description", description);
        ObjectNode params = MAPPER.createObjectNode();
        params.put("type", "object");
        params.set("properties", MAPPER.createObjectNode());
        fn.set("parameters", params);

        ObjectNode wrapper = MAPPER.createObjectNode();
        wrapper.put("type", "function");
        wrapper.set("function", fn);
        return wrapper;
    }

    private AgentSession resolveOrCreateSession(ChatReq req) {
        if (req.sessionId() != null) {
            AgentSession existing = sessionMapper.selectById(req.sessionId());
            if (existing != null) {
                existing.setUpdatedAt(OffsetDateTime.now());
                sessionMapper.updateById(existing);
                return existing;
            }
        }
        AgentSession s = new AgentSession();
        String raw = req.message().trim();
        s.setTitle(raw.substring(0, Math.min(24, raw.length())));
        s.setContextDomain(req.contextDomain() != null ? req.contextDomain() : "GENERAL");
        s.setCreatedAt(OffsetDateTime.now());
        s.setUpdatedAt(OffsetDateTime.now());
        sessionMapper.insert(s);
        return s;
    }

    private AgentMessage saveMessage(Long sessionId, String role, String content, JsonNode actionPayload) {
        AgentMessage msg = new AgentMessage();
        msg.setSessionId(sessionId);
        msg.setRole(role);
        msg.setContent(content);
        msg.setActionPayload(actionPayload);
        msg.setCreatedAt(OffsetDateTime.now());
        messageMapper.insert(msg);
        return msg;
    }

    private HttpClient buildHttpClient(AppSetting s) {
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15));
        if (s.getLlmProxyHost() != null && !s.getLlmProxyHost().isBlank() && s.getLlmProxyPort() != null && s.getLlmProxyPort() > 0) {
            builder.proxy(ProxySelector.of(new InetSocketAddress(s.getLlmProxyHost().trim(), s.getLlmProxyPort())));
        }
        return builder.build();
    }

    private String normalizeEndpoint(String baseUrl) {
        String base = (baseUrl == null || baseUrl.isBlank()) ? "https://api.deepseek.com/v1" : baseUrl.trim();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base.endsWith("/chat/completions") ? base : base + "/chat/completions";
    }

    private void sendEvent(SseEmitter emitter, String name, Object payload) throws Exception {
        emitter.send(SseEmitter.event().name(name).data(MAPPER.writeValueAsString(payload)));
    }

    public record ChatReq(Long sessionId, String contextDomain, String message, JsonNode focusContext) {}
}
