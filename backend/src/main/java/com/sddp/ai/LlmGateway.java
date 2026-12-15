package com.sddp.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sddp.engine.model.DesignDraft;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.*;

/**
 * 大模型通道（OpenAI 兼容协议）。可指向 DeepSeek / 通义 / vLLM / Ollama，只换 baseUrl 与 model。
 *
 * <p>解析刻意做得"宽容"：模型经常多包一层、少几个字段、把数组写成字符串。
 * 与其让流程崩，不如把能救的救回来，救不回来的在 evidence 里标出来，交给人裁决。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LlmGateway implements AiGateway {

    private final AiProperties props;
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String mode() {
        return "LLM";
    }

    @Override
    public boolean available() {
        return props.llmConfigured();
    }

    @Override
    public DesignDraft draft(String requirementText, String projectName) {
        RestClient client = RestClient.builder()
                .baseUrl(props.getBaseUrl())
                .requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory() {{
                    setConnectTimeout((int) Duration.ofSeconds(20).toMillis());
                    setReadTimeout((int) Duration.ofSeconds(props.getTimeoutSeconds()).toMillis());
                }})
                .build();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", props.getModel());
        body.put("temperature", 0.2);
        body.put("messages", List.of(
                Map.of("role", "system", "content", DesignPrompt.SYSTEM),
                Map.of("role", "user", "content", DesignPrompt.user(projectName, requirementText))
        ));
        body.put("response_format", Map.of("type", "json_object"));

        String content;
        try {
            JsonNode resp = client.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + props.getApiKey())
                    .header("Content-Type", "application/json")
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            content = resp == null ? "" : resp.path("choices").path(0).path("message").path("content").asText("");
        } catch (Exception e) {
            log.warn("LLM 调用失败，退回启发式通道: {}", e.getMessage());
            throw new IllegalStateException("模型调用失败：" + e.getMessage(), e);
        }
        return parse(content);
    }

    /** 把模型输出解析成草案；解析失败抛异常由编排层决定是否降级 */
    public DesignDraft parse(String content) {
        DesignDraft d = new DesignDraft();
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("模型返回为空");
        }
        String json = clean(content);
        try {
            JsonNode root = mapper.readTree(json);
            // 有些模型会包一层 {"design": {...}}
            if (!root.has("requirements") && root.size() == 1) {
                JsonNode inner = root.elements().next();
                if (inner.isObject() && inner.has("requirements")) {
                    root = inner;
                }
            }
            for (JsonNode n : array(root, "requirements")) {
                DesignDraft.Req r = new DesignDraft.Req();
                r.code = text(n, "code", "REQ-?");
                r.title = text(n, "title", "");
                r.detail = text(n, "detail", "");
                r.module = text(n, "module", "通用");
                r.source = text(n, "source", "PRD");
                r.evidence = text(n, "evidence", "模型抽取");
                r.confidence = n.path("confidence").asDouble(0.8);
                if (!r.title.isBlank()) {
                    d.requirements.add(r);
                }
            }
            for (JsonNode n : array(root, "contexts")) {
                DesignDraft.Ctx c = new DesignDraft.Ctx();
                c.name = text(n, "name", "");
                c.description = text(n, "description", "");
                c.type = text(n, "type", "SUPPORTING");
                c.track = text(n, "track", "FULL_DDD");
                c.actors = text(n, "actors", "");
                c.evidence = text(n, "evidence", "模型划分");
                if (!c.name.isBlank()) {
                    d.contexts.add(c);
                }
            }
            Set<String> ctxNames = new HashSet<>();
            d.contexts.forEach(c -> ctxNames.add(c.name));
            for (JsonNode n : array(root, "aggregates")) {
                DesignDraft.Agg a = new DesignDraft.Agg();
                a.name = text(n, "name", "");
                a.contextName = text(n, "contextName", d.contexts.isEmpty() ? "通用" : d.contexts.get(0).name);
                a.kind = text(n, "kind", "AGGREGATE");
                a.description = text(n, "description", "");
                a.ret = n.path("ret").asInt(1);
                a.external = n.path("external").asBoolean(false);
                a.evidence = text(n, "evidence", "模型建模");
                a.confidence = n.path("confidence").asDouble(0.85);
                a.fields.addAll(strings(n, "fields"));
                a.invariants.addAll(strings(n, "invariants"));
                if (!a.name.isBlank()) {
                    d.aggregates.add(a);
                    ctxNames.add(a.contextName);
                }
            }
            // 模型可能给出用例但上下文缺失，补齐
            for (String cn : ctxNames) {
                if (d.contexts.stream().noneMatch(c -> c.name.equals(cn))) {
                    DesignDraft.Ctx c = new DesignDraft.Ctx();
                    c.name = cn;
                    c.description = cn + "相关业务";
                    c.evidence = "由聚合归属反推补全";
                    d.contexts.add(c);
                }
            }
            Set<String> aggNames = new HashSet<>();
            d.aggregates.forEach(a -> aggNames.add(a.name));
            for (JsonNode n : array(root, "useCases")) {
                DesignDraft.Uc u = new DesignDraft.Uc();
                u.name = text(n, "name", "");
                u.aggregateName = text(n, "aggregateName", "");
                u.action = text(n, "action", "CREATE").toUpperCase();
                u.description = text(n, "description", "");
                u.actors = text(n, "actors", "业务人员");
                u.evidence = text(n, "evidence", "模型枚举用例");
                u.confidence = n.path("confidence").asDouble(0.85);
                u.elements.addAll(strings(n, "elements"));
                u.refs.addAll(strings(n, "refs"));
                if (u.name.isBlank()) {
                    continue;
                }
                if (!aggNames.contains(u.aggregateName)) {
                    u.evidence = (u.evidence == null ? "" : u.evidence)
                            + "；聚合「" + u.aggregateName + "」未在草案中定义，已标记待人工处理";
                    u.confidence = Math.min(u.confidence, 0.5);
                }
                d.useCases.add(u);
            }
            d.assumptions.addAll(strings(root, "assumptions"));
            d.risks.addAll(strings(root, "risks"));
            d.conflicts.addAll(strings(root, "conflicts"));
        } catch (Exception e) {
            throw new IllegalStateException("模型输出不是合法 JSON：" + e.getMessage(), e);
        }
        if (d.requirements.isEmpty()) {
            throw new IllegalStateException("模型未返回任何需求条目");
        }
        return d;
    }

    private String clean(String content) {
        String s = content.trim();
        if (s.startsWith("```")) {
            int i = s.indexOf('{');
            int j = s.lastIndexOf('}');
            if (i >= 0 && j > i) {
                s = s.substring(i, j + 1);
            }
        }
        return s;
    }

    private List<JsonNode> array(JsonNode root, String key) {
        JsonNode n = root.path(key);
        if (n.isArray()) {
            List<JsonNode> out = new ArrayList<>();
            n.forEach(out::add);
            return out;
        }
        return List.of();
    }

    private List<String> strings(JsonNode n, String key) {
        List<String> out = new ArrayList<>();
        JsonNode arr = n.path(key);
        if (arr.isArray()) {
            arr.forEach(x -> {
                String v = x.asText("");
                if (!v.isBlank()) {
                    out.add(v.trim());
                }
            });
        } else if (arr.isTextual() && !arr.asText().isBlank()) {
            for (String s : arr.asText().split("[,，、]")) {
                if (!s.isBlank()) {
                    out.add(s.trim());
                }
            }
        }
        return out;
    }

    private String text(JsonNode n, String key, String def) {
        String v = n.path(key).asText(def);
        return v == null ? def : v.trim();
    }
}