package com.sddp.api;

import com.sddp.ai.AiOrchestrator;
import com.sddp.ai.AiProperties;
import com.sddp.domain.AiCandidate;
import com.sddp.domain.AiRun;
import com.sddp.repository.AiCandidateRepository;
import com.sddp.repository.AiRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 流程入口。刻意保留 heuristic / llm 两种模式：同一份需求可以各跑一次，
 * 直接对比"抽了多少、快多少"，这比任何主观评价都可靠。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AiApi {

    private final AiOrchestrator orchestrator;
    private final AiCandidateRepository candRepo;
    private final AiRunRepository runRepo;
    private final AiProperties props;

    public record RunRequest(String text, String mode, Boolean autoApply) {
    }

    @GetMapping("/ai/status")
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", props.getMode());
        m.put("model", props.getModel());
        m.put("baseUrl", props.getBaseUrl());
        m.put("llmConfigured", props.llmConfigured());
        m.put("channels", List.of(
                Map.of("name", "heuristic", "label", "离线规则引擎", "available", true,
                        "note", "确定性抽取，无需 API Key，可单测，作为效果基线"),
                Map.of("name", "llm", "label", "大模型（OpenAI 兼容）", "available", props.llmConfigured(),
                        "note", "DeepSeek / 通义 / vLLM / Ollama，配 sddp.ai.api-key 或环境变量 AI_API_KEY"),
                Map.of("name", "spring-ai", "label", "Spring AI ChatClient", "available",
                        "spring-ai".equals(props.getMode()),
                        "note", "需设 sddp.ai.mode=spring-ai 并配置 spring.ai.openai.*")
        ));
        return m;
    }

    @PostMapping("/projects/{pid}/ai/run")
    public Map<String, Object> run(@PathVariable Long pid, @RequestBody RunRequest req) {
        return orchestrator.run(pid, req.text(), req.mode(), Boolean.TRUE.equals(req.autoApply()));
    }

    @GetMapping("/projects/{pid}/ai/candidates")
    public List<AiCandidate> candidates(@PathVariable Long pid,
                                        @RequestParam(required = false) String status) {
        return status == null ? candRepo.findByProjectIdOrderByIdAsc(pid)
                : candRepo.findByProjectIdAndStatusOrderByIdAsc(pid, status);
    }

    @PostMapping("/ai/candidates/{id}/accept")
    public Map<String, Object> accept(@PathVariable Long id) {
        AiCandidate c = candRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("候选不存在"));
        orchestrator.apply(c);
        return Map.of("ok", true, "status", c.getStatus());
    }

    @PostMapping("/ai/candidates/{id}/reject")
    public Map<String, Object> reject(@PathVariable Long id) {
        AiCandidate c = candRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("候选不存在"));
        c.setStatus("REJECTED");
        candRepo.save(c);
        return Map.of("ok", true);
    }

    @PostMapping("/projects/{pid}/ai/accept-all")
    public Map<String, Object> acceptAll(@PathVariable Long pid) {
        int n = orchestrator.acceptAll(pid);
        return Map.of("ok", true, "applied", n);
    }

    @GetMapping("/projects/{pid}/ai/runs")
    public List<AiRun> runs(@PathVariable Long pid) {
        return runRepo.findByProjectIdOrderByIdDesc(pid);
    }
}
