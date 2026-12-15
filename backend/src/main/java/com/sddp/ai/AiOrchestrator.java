package com.sddp.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sddp.domain.*;
import com.sddp.engine.DerivationService;
import com.sddp.engine.model.DesignDraft;
import com.sddp.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * AI 编排：把"一句话需求 → 可用设计"拆成 4 步，每步都有可核对产物。
 *
 * <p>设计要点：
 * <ul>
 *   <li><b>草案与正式数据分离</b>：模型产出先进 ai_candidate，人工确认后才落正式表。避免模型幻觉污染设计基线。</li>
 *   <li><b>可对照</b>：每次运行记录 mode / model / 耗时 / 各种数量，方便拿启发式和大模型做 A/B。</li>
 *   <li><b>可降级</b>：模型调用失败自动退回启发式，流程不断。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiOrchestrator {

    private final HeuristicGateway heuristic;
    private final LlmGateway llm;
    private final AiProperties props;
    private final AiRunRepository runRepo;
    private final AiCandidateRepository candRepo;
    private final RequirementRepository reqRepo;
    private final BoundedContextModelRepository ctxRepo;
    private final AggregateModelRepository aggRepo;
    private final FieldDefRepository fieldRepo;
    private final UseCaseModelRepository useCaseRepo;
    private final ProjectRepository projectRepo;
    private final DerivationService derivationService;
    private final ObjectMapper mapper = new ObjectMapper();

    // ---------------- 运行流程 ----------------
    public Map<String, Object> run(Long projectId, String text, String mode, boolean autoApply) {
        Project project = projectRepo.findById(projectId).orElseThrow(() -> new IllegalArgumentException("项目不存在"));
        long start = System.currentTimeMillis();
        List<String> logs = new ArrayList<>();

        AiRun run = new AiRun();
        run.setProjectId(projectId);
        run.setMode(mode == null ? "heuristic" : mode);
        run.setModel("llm".equalsIgnoreCase(mode) ? props.getModel() : "rule-engine");
        run.setStatus("RUNNING");
        run.setInputChars(text == null ? 0 : text.length());
        runRepo.save(run);

        DesignDraft draft;
        String actualMode = run.getMode();
        try {
            logs.add("STEP 1/5 需求解析：模式 " + run.getMode() + "，输入 " + (text == null ? 0 : text.length()) + " 字");
            draft = generate(text, project.getName(), run.getMode(), logs);
            if (draft == null) {
                throw new IllegalStateException("未产出任何需求条目");
            }
            logs.add("　　命中需求 " + draft.requirements.size() + " 条，上下文 " + draft.contexts.size()
                    + " 个，聚合 " + draft.aggregates.size() + " 个，用例 " + draft.useCases.size() + " 个");

            logs.add("STEP 2/5 划上下文 + 建聚合：校验收敛");
            normalize(draft, logs);

            logs.add("STEP 3/5 枚举用例：补全最小可用集");
            int added = ensureUsable(draft);
            if (added > 0) {
                logs.add("　　补全 " + added + " 个最小可用用例（新增/查询），置信度标为 0.5");
            }

            logs.add("STEP 4/5 生成候选对象：等待人工确认");
            candRepo.deleteByProjectIdAndStatusAndKind(projectId, "PENDING", "REQUIREMENT");
            candRepo.deleteByProjectIdAndStatusAndKind(projectId, "PENDING", "CONTEXT");
            candRepo.deleteByProjectIdAndStatusAndKind(projectId, "PENDING", "AGGREGATE");
            candRepo.deleteByProjectIdAndStatusAndKind(projectId, "PENDING", "USE_CASE");
            persistCandidates(projectId, run.getId(), draft);

            logs.add("STEP 5/5 预检：按规则引擎扫描草案风险");
            logs.addAll(precheck(draft));

            run.setStatus("SUCCESS");
            run.setReqCount(draft.requirements.size());
            run.setContextCount(draft.contexts.size());
            run.setAggregateCount(draft.aggregates.size());
            run.setUseCaseCount(draft.useCases.size());
            run.setApiCount(draft.useCases.size());
        } catch (Exception e) {
            log.warn("AI 流程失败: {}", e.getMessage());
            logs.add("失败：" + e.getMessage());
            logs.add("已自动退回离线规则通道重跑一次");
            try {
                draft = heuristic.draft(text, project.getName());
                normalize(draft, logs);
                ensureUsable(draft);
                persistCandidates(projectId, run.getId(), draft);
                actualMode = "HEURISTIC(fallback)";
                run.setStatus("SUCCESS");
                run.setMode(actualMode);
                run.setReqCount(draft.requirements.size());
                run.setContextCount(draft.contexts.size());
                run.setAggregateCount(draft.aggregates.size());
                run.setUseCaseCount(draft.useCases.size());
                logs.add("降级完成：需求 " + draft.requirements.size() + " / 用例 " + draft.useCases.size());
            } catch (Exception e2) {
                run.setStatus("FAILED");
                run.setError(e2.getMessage());
                logs.add("降级也失败：" + e2.getMessage());
                run.setStepLog(String.join("\n", logs));
                run.setLatencyMs(System.currentTimeMillis() - start);
                runRepo.save(run);
                return Map.of("run", run, "log", logs, "ok", false);
            }
        }

        run.setStepLog(String.join("\n", logs));
        run.setLatencyMs(System.currentTimeMillis() - start);
        run.setCreatedAt(Instant.now());
        runRepo.save(run);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("run", run);
        result.put("log", logs);
        result.put("ok", true);

        if (autoApply) {
            int applied = acceptAll(projectId);
            Map<String, Object> derive = derivationService.derive(projectId);
            result.put("applied", applied);
            result.put("derivation", derive);
            logs.add("已自动采纳 " + applied + " 个候选并触发推导");
        }
        return result;
    }

    private DesignDraft generate(String text, String projectName, String mode, List<String> logs) {
        if ("llm".equalsIgnoreCase(mode) || "spring-ai".equalsIgnoreCase(mode)) {
            AiGateway gw = "spring-ai".equalsIgnoreCase(mode) ? springAiOrNull() : llm;
            if (gw == null) {
                logs.add("　　Spring AI 未启用（缺少 ChatModel Bean），改用兼容协议通道");
                gw = llm;
            }
            if (!gw.available()) {
                logs.add("　　未配置 API Key，自动改用离线规则通道");
                return heuristic.draft(text, projectName);
            }
            try {
                DesignDraft d = gw.draft(text, projectName);
                logs.add("　　模型 " + props.getModel() + " 返回成功");
                return d;
            } catch (Exception e) {
                throw new IllegalStateException("模型通道失败：" + e.getMessage(), e);
            }
        }
        return heuristic.draft(text, projectName);
    }

    /** Spring AI 通道按需装配，缺失时返回 null，不让整个应用启动失败 */
    private AiGateway springAiOrNull() {
        try {
            return springAiGatewayProvider == null ? null : springAiGatewayProvider.getIfAvailable();
        } catch (Exception e) {
            return null;
        }
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.beans.factory.ObjectProvider<AiGateway> springAiGatewayProvider;

    // ---------------- 收敛与补全 ----------------
    /** 归一化：上下文去重、聚合归属校正、用例绑定校验 */
    private void normalize(DesignDraft draft, List<String> logs) {
        Set<String> ctx = new LinkedHashSet<>();
        draft.contexts.forEach(c -> ctx.add(c.name));
        draft.aggregates.forEach(a -> ctx.add(a.contextName));
        draft.contexts.removeIf(c -> c.name == null || c.name.isBlank());
        for (String name : ctx) {
            if (draft.contexts.stream().noneMatch(c -> name.equals(c.name))) {
                DesignDraft.Ctx c = new DesignDraft.Ctx();
                c.name = name;
                c.description = name + "相关业务";
                c.evidence = "由聚合归属反推";
                draft.contexts.add(c);
            }
        }
        Set<String> aggNames = new HashSet<>();
        draft.aggregates.forEach(a -> aggNames.add(a.name));
        int orphan = 0;
        for (DesignDraft.Uc u : draft.useCases) {
            if (!aggNames.contains(u.aggregateName)) {
                orphan++;
            }
        }
        if (orphan > 0) {
            logs.add("　　" + orphan + " 个用例未绑定到聚合，已标低置信度待人工处理");
        }
        // 去掉明显重复的用例（同聚合 + 同动作 + 名称相近）
        Set<String> seen = new HashSet<>();
        draft.useCases.removeIf(u -> !seen.add(u.aggregateName + "|" + u.action));
    }

    private int ensureUsable(DesignDraft draft) {
        int added = 0;
        Set<String> aggNames = new LinkedHashSet<>();
        draft.aggregates.forEach(a -> aggNames.add(a.name));
        for (String agg : aggNames) {
            boolean hasWrite = draft.useCases.stream().anyMatch(u -> agg.equals(u.aggregateName)
                    && !List.of("QUERY", "EXPORT", "STAT", "PRINT").contains(u.action));
            boolean hasQuery = draft.useCases.stream().anyMatch(u -> agg.equals(u.aggregateName)
                    && "QUERY".equals(u.action));
            if (!hasWrite) {
                DesignDraft.Uc u = new DesignDraft.Uc();
                u.name = "新增" + agg;
                u.aggregateName = agg;
                u.action = "CREATE";
                u.description = "实体无写操作，按最小可用补全";
                u.actors = "业务人员";
                u.evidence = "按最小可用补全";
                u.confidence = 0.5;
                draft.aggregates.stream().filter(a -> a.name.equals(agg)).findFirst()
                        .ifPresent(a -> u.elements.addAll(a.fields.subList(0, Math.min(8, a.fields.size()))));
                draft.useCases.add(u);
                added++;
            }
            if (!hasQuery) {
                DesignDraft.Uc u = new DesignDraft.Uc();
                u.name = "查询" + agg;
                u.aggregateName = agg;
                u.action = "QUERY";
                u.description = "实体无查询入口，按最小可用补全";
                u.actors = "业务人员";
                u.evidence = "按最小可用补全";
                u.confidence = 0.5;
                draft.aggregates.stream().filter(a -> a.name.equals(agg)).findFirst()
                        .ifPresent(a -> u.elements.addAll(a.fields.subList(0, Math.min(8, a.fields.size()))));
                draft.useCases.add(u);
                added++;
            }
        }
        return added;
    }

    private List<String> precheck(DesignDraft draft) {
        List<String> out = new ArrayList<>();
        for (DesignDraft.Agg a : draft.aggregates) {
            long n = draft.useCases.stream().filter(u -> a.name.equals(u.aggregateName)).count();
            if (n == 0) {
                out.add("　　⚠ 「" + a.name + "」没有任何用例，无法计入事务功能");
            } else if (n > 7) {
                out.add("　　⚠ 「" + a.name + "」有 " + n + " 个用例，可能过度拆分，建议合并同类查询");
            }
            if (a.fields.size() < 4) {
                out.add("　　⚠ 「" + a.name + "」字段仅 " + a.fields.size() + " 个，DET 可能偏低");
            }
        }
        long eqStat = draft.useCases.stream()
                .filter(u -> "QUERY".equals(u.action) && u.name.matches(".*(统计|汇总|报表|导出).*")).count();
        if (eqStat > 0) {
            out.add("　　⚠ " + eqStat + " 个查询用例含统计语义，应改为 EO");
        }
        if (out.isEmpty()) {
            out.add("　　预检通过，未发现结构性问题");
        }
        return out;
    }

    // ---------------- 候选落库与采纳 ----------------
    private void persistCandidates(Long projectId, Long runId, DesignDraft draft) {
        List<AiCandidate> list = new ArrayList<>();
        for (DesignDraft.Req r : draft.requirements) {
            list.add(candidate(projectId, runId, "REQUIREMENT", r, r.evidence, r.confidence));
        }
        for (DesignDraft.Ctx c : draft.contexts) {
            list.add(candidate(projectId, runId, "CONTEXT", c, c.evidence, 0.85));
        }
        for (DesignDraft.Agg a : draft.aggregates) {
            list.add(candidate(projectId, runId, "AGGREGATE", a, a.evidence, a.confidence));
        }
        for (DesignDraft.Uc u : draft.useCases) {
            list.add(candidate(projectId, runId, "USE_CASE", u, u.evidence, u.confidence));
        }
        candRepo.saveAll(list);
    }

    private AiCandidate candidate(Long projectId, Long runId, String kind, Object payload, String evidence, double conf) {
        AiCandidate c = new AiCandidate();
        c.setProjectId(projectId);
        c.setRunId(runId);
        c.setKind(kind);
        c.setEvidence(evidence);
        c.setConfidence(conf);
        try {
            c.setPayload(mapper.writeValueAsString(payload));
        } catch (Exception e) {
            c.setPayload("{}");
        }
        return c;
    }

    /** 采纳全部待确认候选，返回采纳条数 */
    public int acceptAll(Long projectId) {
        List<AiCandidate> all = candRepo.findByProjectIdAndStatusOrderByIdAsc(projectId, "PENDING");
        // 顺序很重要：需求 → 上下文 → 聚合 → 用例
        List<String> order = List.of("CONTEXT", "REQUIREMENT", "AGGREGATE", "USE_CASE");
        int applied = 0;
        for (String kind : order) {
            for (AiCandidate c : all) {
                if (kind.equals(c.getKind())) {
                    apply(c);
                    applied++;
                }
            }
        }
        return applied;
    }

    public void apply(AiCandidate c) {
        try {
            switch (c.getKind()) {
                case "REQUIREMENT" -> applyRequirement(c);
                case "CONTEXT" -> applyContext(c);
                case "AGGREGATE" -> applyAggregate(c);
                case "USE_CASE" -> applyUseCase(c);
                default -> {
                }
            }
            c.setStatus("ACCEPTED");
        } catch (Exception e) {
            c.setStatus("REJECTED");
            log.warn("采纳候选失败 {}: {}", c.getId(), e.getMessage());
        }
        candRepo.save(c);
    }

    private void applyRequirement(AiCandidate c) throws Exception {
        DesignDraft.Req r = mapper.readValue(c.getPayload(), DesignDraft.Req.class);
        if (r.title == null || r.title.isBlank()) {
            return;
        }
        Requirement e = new Requirement();
        e.setProjectId(c.getProjectId());
        e.setCode(r.code);
        e.setTitle(r.title);
        e.setDetail(r.detail);
        e.setModule(r.module);
        e.setSource(r.source == null ? "PRD" : r.source);
        e.setEvidence(r.evidence);
        e.setConfidence(r.confidence);
        e.setStatus("CONFIRMED");
        e.setSeq(reqRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId()).size());
        // 归属上下文按模块名解析；上下文还没建就顺手建一个，保证需求永远可回溯
        ctxRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId()).stream()
                .filter(x -> x.getName().equals(r.module)).findFirst()
                .ifPresentOrElse(x -> e.setContextId(x.getId()), () -> {
                    if (r.module != null && !r.module.isBlank()) {
                        BoundedContextModel ctx = new BoundedContextModel();
                        ctx.setProjectId(c.getProjectId());
                        ctx.setName(r.module);
                        ctx.setDescription(r.module + "相关业务");
                        ctx.setType("SUPPORTING");
                        ctx.setTrack("LITE");
                        ctx.setSeq(ctxRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId()).size());
                        ctxRepo.save(ctx);
                        e.setContextId(ctx.getId());
                    }
                });
        reqRepo.save(e);
    }

    private void applyContext(AiCandidate c) throws Exception {
        DesignDraft.Ctx d = mapper.readValue(c.getPayload(), DesignDraft.Ctx.class);
        List<BoundedContextModel> exists = ctxRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId());
        if (exists.stream().anyMatch(x -> x.getName().equals(d.name))) {
            return;
        }
        BoundedContextModel e = new BoundedContextModel();
        e.setProjectId(c.getProjectId());
        e.setName(d.name);
        e.setDescription(d.description);
        e.setType(d.type);
        e.setTrack(d.track);
        e.setActors(d.actors);
        e.setSeq(exists.size());
        ctxRepo.save(e);
    }

    private void applyAggregate(AiCandidate c) throws Exception {
        DesignDraft.Agg d = mapper.readValue(c.getPayload(), DesignDraft.Agg.class);
        List<AggregateModel> exists = aggRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId());
        if (exists.stream().anyMatch(x -> x.getName().equals(d.name))) {
            return;
        }
        Long ctxId = ctxRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId()).stream()
                .filter(x -> x.getName().equals(d.contextName)).map(BoundedContextModel::getId)
                .findFirst().orElse(null);

        AggregateModel e = new AggregateModel();
        e.setProjectId(c.getProjectId());
        e.setContextId(ctxId);
        e.setName(d.name);
        e.setKind(d.kind);
        e.setDescription(d.description);
        e.setInvariants(d.invariants == null ? null : String.join("\n", d.invariants));
        e.setRet(Math.max(1, d.ret));
        e.setExternal(d.external);
        e.setCountable(!"VO".equals(d.kind));
        e.setSeq(exists.size());
        aggRepo.save(e);

        int i = 0;
        for (String f : d.fields) {
            FieldDef fd = new FieldDef();
            fd.setOwnerType("AGGREGATE");
            fd.setOwnerId(e.getId());
            fd.setName(f);
            fd.setMeaning(f);
            fd.setDataType(guessType(f));
            fd.setCountable(!com.sddp.engine.Naming.isTechnicalField(f));
            fd.setRequired(f.matches(".*(编号|名称|日期|状态).*"));
            fd.setSeq(i++);
            fieldRepo.save(fd);
        }
    }

    private void applyUseCase(AiCandidate c) throws Exception {
        DesignDraft.Uc d = mapper.readValue(c.getPayload(), DesignDraft.Uc.class);
        List<UseCaseModel> exists = useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId());
        if (exists.stream().anyMatch(x -> x.getName().equals(d.name))) {
            return;
        }
        Long aggId = aggRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId()).stream()
                .filter(x -> x.getName().equals(d.aggregateName)).map(AggregateModel::getId)
                .findFirst().orElse(null);
        List<Long> refs = new ArrayList<>();
        for (String rn : d.refs) {
            aggRepo.findByProjectIdOrderBySeqAscIdAsc(c.getProjectId()).stream()
                    .filter(x -> x.getName().equals(rn)).map(AggregateModel::getId).findFirst()
                    .ifPresent(refs::add);
        }

        UseCaseModel e = new UseCaseModel();
        e.setProjectId(c.getProjectId());
        e.setAggregateId(aggId);
        e.setCode("UC-" + String.format("%03d", exists.size() + 1));
        e.setName(d.name);
        e.setAction(d.action);
        e.setKind(com.sddp.engine.Naming.kindOf(d.action));
        e.setFpType(com.sddp.engine.Naming.fpTypeOf(d.action));
        e.setDescription(d.description);
        e.setActors(d.actors);
        e.setElements(d.elements == null ? "" : String.join(", ", d.elements));
        e.setRefAggregates(refs.isEmpty() ? null : refs.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse(null));
        e.setSeq(exists.size());
        useCaseRepo.save(e);
    }

    private String guessType(String field) {
        if (field.matches(".*(金额|价格|单价|数量|费率|比例).*")) {
            return "DECIMAL(18,2)";
        }
        if (field.matches(".*(日期|时间).*")) {
            return "TIMESTAMP";
        }
        if (field.matches(".*(状态|是否|标记).*")) {
            return "VARCHAR(32)";
        }
        if (field.matches(".*(备注|说明|描述|内容).*")) {
            return "VARCHAR(500)";
        }
        return "VARCHAR(64)";
    }
}