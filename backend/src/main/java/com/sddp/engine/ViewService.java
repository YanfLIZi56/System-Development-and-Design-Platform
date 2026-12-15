package com.sddp.engine;

import com.sddp.domain.*;
import com.sddp.engine.model.EstimationSummary;
import com.sddp.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 三套视图：同一份模型的三个切面。
 *
 * <ul>
 *   <li><b>business</b>：给客户看。只出现角色、模块、单据、业务步骤——绝不出现类名。</li>
 *   <li><b>domain</b>：给开发看。上下文 → 聚合 → 用例 → 接口，带依赖连线。</li>
 *   <li><b>fpa</b>：给评审看。功能点明细 + 依据 + 门禁结论。</li>
 * </ul>
 *
 * 之所以分开渲染而不是"一张图三档详略"，是因为三种读者的关注点根本不同：
 * 客户看流程、开发看依赖、评审看计数依据。
 */
@Service
@RequiredArgsConstructor
public class ViewService {

    private final BoundedContextModelRepository ctxRepo;
    private final AggregateModelRepository aggRepo;
    private final UseCaseModelRepository useCaseRepo;
    private final ApiEndpointRepository apiRepo;
    private final FieldDefRepository fieldRepo;
    private final RequirementRepository reqRepo;
    private final FpItemRepository fpRepo;
    private final GuardrailIssueRepository issueRepo;
    private final ProjectRepository projectRepo;
    private final EstimationService estimationService;

    /** 客户视图：模块 → 单据 → 业务步骤 */
    public Map<String, Object> business(Long projectId) {
        Project p = projectRepo.findById(projectId).orElseThrow();
        List<BoundedContextModel> ctxs = ctxRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<AggregateModel> aggs = aggRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<UseCaseModel> ucs = useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);

        List<Map<String, Object>> modules = new ArrayList<>();
        for (BoundedContextModel c : ctxs) {
            List<AggregateModel> own = aggs.stream()
                    .filter(a -> c.getId().equals(a.getContextId())).toList();
            List<Map<String, Object>> docs = new ArrayList<>();
            List<Map<String, Object>> steps = new ArrayList<>();
            int stepNo = 1;
            for (AggregateModel a : own) {
                docs.add(Map.of("name", a.getName(),
                        "meaning", a.getDescription() == null ? a.getName() : a.getDescription(),
                        "external", Boolean.TRUE.equals(a.getExternal())));
                List<UseCaseModel> ownUc = ucs.stream().filter(u -> a.getId().equals(u.getAggregateId())).toList();
                for (UseCaseModel u : ownUc) {
                    steps.add(linked(Map.of(
                            "no", stepNo++,
                            "who", u.getActors() == null || u.getActors().isBlank() ? roleOf(c) : u.getActors(),
                            "what", actionLabel(u),
                            "object", a.getName(),
                            "name", u.getName(),
                            "kind", u.getKind()
                    )));
                }
            }
            if (docs.isEmpty() && steps.isEmpty()) {
                continue; // 空模块不进客户视图，避免"看起来有个模块但什么都没有"
            }
            modules.add(linked(Map.of(
                    "name", c.getName(),
                    "description", c.getDescription() == null ? "" : c.getDescription(),
                    "actors", roleOf(c),
                    "documents", docs,
                    "steps", steps,
                    "useCaseCount", steps.size(),
                    "aggregateCount", docs.size()
            )));
        }

        List<Map<String, Object>> flow = new ArrayList<>();
        for (int i = 0; i + 1 < modules.size(); i++) {
            flow.add(Map.of("from", modules.get(i).get("name"), "to", modules.get(i + 1).get("name")));
        }

        return linked(Map.of(
                "projectName", p.getName(),
                "client", p.getClient() == null ? "" : p.getClient(),
                "scope", p.getScope() == null || p.getScope().isBlank()
                        ? (p.getDescription() == null ? "" : "项目范围：" + p.getDescription())
                        : p.getScope(),
                "modules", modules,
                "flow", flow,
                "legend", List.of(
                        Map.of("term", "模块", "meaning", "业务上的一块职责，客户按这个划分验收范围"),
                        Map.of("term", "单据", "meaning", "业务上要留存的数据，例如捐赠单、发放单"),
                        Map.of("term", "业务步骤", "meaning", "谁在什么模块里做什么事")
                )
        ));
    }

    private String roleOf(BoundedContextModel c) {
        return c.getActors() == null || c.getActors().isBlank() ? "业务人员" : c.getActors();
    }

    private String actionLabel(UseCaseModel u) {
        return switch (u.getAction() == null ? "" : u.getAction()) {
            case "CREATE" -> "登记/新增";
            case "UPDATE" -> "修改";
            case "DELETE" -> "删除/作废";
            case "APPROVE" -> "审核";
            case "QUERY" -> "查询";
            case "EXPORT" -> "导出";
            case "STAT" -> "统计";
            case "IMPORT" -> "导入";
            case "PRINT" -> "打印";
            default -> "处理";
        };
    }

    /** 开发视图：上下文 → 聚合 → 用例 → 接口，带依赖边 */
    public Map<String, Object> domain(Long projectId) {
        List<BoundedContextModel> ctxs = ctxRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<AggregateModel> aggs = aggRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<UseCaseModel> ucs = useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<ApiEndpoint> apis = apiRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);

        List<Map<String, Object>> nodes = new ArrayList<>();
        List<Map<String, Object>> edges = new ArrayList<>();

        for (BoundedContextModel c : ctxs) {
            nodes.add(linked(Map.of("id", "ctx" + c.getId(), "label", c.getName(), "type", "context",
                    "sub", "FULL_DDD".equals(c.getTrack()) ? "完整 DDD" : "精简 CRUD",
                    "track", c.getTrack(), "ctxId", c.getId())));
        }
        for (AggregateModel a : aggs) {
            String cls = Naming.className(a.getName(), null, a.getSeq() == null ? 0 : a.getSeq());
            nodes.add(linked(Map.of("id", "agg" + a.getId(), "label", cls, "type", "aggregate",
                    "sub", a.getName() + " · " + (Boolean.TRUE.equals(a.getExternal()) ? "EIF" : "ILF"),
                    "cn", a.getName(), "ctxId", a.getContextId() == null ? 0 : a.getContextId(),
                    "kind", a.getKind(), "table", Naming.tableName(a.getName(), a.getTableName(), a.getSeq() == null ? 0 : a.getSeq()))));
            if (a.getContextId() != null) {
                edges.add(Map.of("source", "ctx" + a.getContextId(), "target", "agg" + a.getId(), "label", "包含"));
            }
        }
        for (UseCaseModel u : ucs) {
            nodes.add(linked(Map.of("id", "uc" + u.getId(), "label", u.getName(), "type", "usecase",
                    "sub", u.getFpType() + " · " + (u.getKind() == null ? "" : u.getKind()),
                    "action", u.getAction(), "aggId", u.getAggregateId() == null ? 0 : u.getAggregateId())));
            if (u.getAggregateId() != null) {
                edges.add(Map.of("source", "agg" + u.getAggregateId(), "target", "uc" + u.getId(), "label", "拥有"));
            }
        }
        for (ApiEndpoint api : apis) {
            nodes.add(linked(Map.of("id", "api" + api.getId(), "label", api.getMethod() + " " + api.getPath(),
                    "type", "api", "sub", api.getSummary() == null ? "" : api.getSummary())));
            if (api.getUseCaseId() != null) {
                edges.add(Map.of("source", "uc" + api.getUseCaseId(), "target", "api" + api.getId(), "label", "暴露"));
            }
        }
        return linked(Map.of("nodes", nodes, "edges", edges,
                "stats", Map.of("contexts", ctxs.size(), "aggregates", aggs.size(),
                        "useCases", ucs.size(), "apis", apis.size())));
    }

    /** 评审视图 */
    public Map<String, Object> fpa(Long projectId) {
        EstimationSummary est = estimationService.summary(projectId);
        List<FpItem> items = fpRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<GuardrailIssue> issues = issueRepo.findByProjectIdOrderBySeverityAscIdAsc(projectId);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (FpItem i : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", i.getId());
            row.put("name", i.getName());
            row.put("module", i.getModule() == null ? "" : i.getModule());
            row.put("fpType", i.getFpType());
            row.put("det", i.getDet());
            row.put("ret", i.getRet());
            row.put("ftr", i.getFtr());
            row.put("complexity", i.getComplexity());
            row.put("weight", i.getWeight());
            row.put("ruf", i.getRuf());
            row.put("fpAdj", i.getFpAdj());
            row.put("basis", i.getBasis() == null ? "" : i.getBasis());
            row.put("evidence", i.getEvidence() == null ? "" : i.getEvidence());
            row.put("sourceType", i.getSourceType());
            rows.add(row);
        }
        long errors = issues.stream().filter(i -> "ERROR".equals(i.getSeverity())).count();
        long warns = issues.stream().filter(i -> "WARN".equals(i.getSeverity())).count();
        return linked(Map.of("summary", est, "items", rows, "issues", issues,
                "errors", errors, "warns", warns, "rules", GuardrailEngine.RULE_CATALOG,
                "readyForReview", errors == 0));
    }

    /** 项目总览：追溯链各环节数量 + 当前卡点 */
    public Map<String, Object> overview(Long projectId) {
        Project p = projectRepo.findById(projectId).orElseThrow();
        List<Requirement> reqs = reqRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<UseCaseModel> ucs = useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<GuardrailIssue> issues = issueRepo.findByProjectIdOrderBySeverityAscIdAsc(projectId);
        EstimationSummary est = estimationService.summary(projectId);

        long pendingReq = reqs.stream().filter(r -> "CANDIDATE".equals(r.getStatus())).count();
        long errors = issues.stream().filter(i -> "ERROR".equals(i.getSeverity())).count();
        long warns = issues.stream().filter(i -> "WARN".equals(i.getSeverity())).count();

        List<String> nextActions = new ArrayList<>();
        if (reqs.isEmpty()) {
            nextActions.add("导入需求文档，先建立需求基线");
        }
        if (pendingReq > 0) {
            nextActions.add("有 " + pendingReq + " 条 AI 抽取的需求待确认");
        }
        if (errors > 0) {
            nextActions.add("有 " + errors + " 项阻断问题需修正后才能提交评审");
        }
        if (ucs.isEmpty()) {
            nextActions.add("为聚合枚举用例，事务功能才有来源");
        }
        if (nextActions.isEmpty()) {
            nextActions.add("可导出设计说明书与 FPA 表提交评审");
        }

        return linked(Map.of(
                "project", p,
                "chain", Map.of(
                        "requirements", reqs.size(),
                        "contexts", ctxRepo.findByProjectIdOrderBySeqAscIdAsc(projectId).size(),
                        "aggregates", aggRepo.findByProjectIdOrderBySeqAscIdAsc(projectId).size(),
                        "useCases", ucs.size(),
                        "apis", apiRepo.findByProjectIdOrderBySeqAscIdAsc(projectId).size(),
                        "fpItems", est.itemCount()
                ),
                "estimation", est,
                "issues", Map.of("errors", errors, "warns", warns),
                "nextActions", nextActions,
                "pendingRequirements", pendingReq
        ));
    }

    private static Map<String, Object> linked(Map<String, Object> m) {
        return new LinkedHashMap<>(m);
    }
}