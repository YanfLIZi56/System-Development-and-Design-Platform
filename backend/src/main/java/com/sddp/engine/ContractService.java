package com.sddp.engine;

import com.sddp.domain.*;
import com.sddp.engine.model.EstimationSummary;
import com.sddp.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 制品导出：把模型渲染成开发能直接用的东西——OpenAPI、DDL、Markdown 设计说明书。
 *
 * <p>原则：图是导航，制品才是真相。所以这里输出的都是可提交进仓库的文本。
 */
@Service
@RequiredArgsConstructor
public class ContractService {

    private final ApiEndpointRepository apiRepo;
    private final AggregateModelRepository aggRepo;
    private final FieldDefRepository fieldRepo;
    private final BoundedContextModelRepository ctxRepo;
    private final UseCaseModelRepository useCaseRepo;
    private final RequirementRepository reqRepo;
    private final FpItemRepository fpRepo;
    private final GuardrailIssueRepository issueRepo;
    private final ProjectRepository projectRepo;
    private final EstimationService estimationService;

    // ---------------- OpenAPI ----------------
    public Map<String, Object> openApi(Long projectId) {
        Project project = projectRepo.findById(projectId).orElseThrow();
        List<ApiEndpoint> apis = apiRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<AggregateModel> aggs = aggRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("openapi", "3.0.3");
        root.put("info", Map.of("title", project.getName() + " API", "version", project.getVersion()));

        Map<String, Object> paths = new LinkedHashMap<>();
        for (ApiEndpoint api : apis) {
            Map<String, Object> op = new LinkedHashMap<>();
            op.put("summary", api.getSummary());
            op.put("operationId", "op" + api.getId());
            op.put("tags", List.of(tagOf(api, aggs)));
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("200", Map.of("description", "OK",
                    "content", Map.of("application/json", Map.of("schema",
                            Map.of("$ref", "#/components/schemas/" + simpleDto(api.getResponseDto()))))));
            op.put("responses", resp);
            if (!"GET".equals(api.getMethod())) {
                op.put("requestBody", Map.of("required", true,
                        "content", Map.of("application/json", Map.of("schema",
                                Map.of("$ref", "#/components/schemas/" + api.getRequestDto())))));
            } else {
                op.put("parameters", List.of(Map.of("name", "keyword", "in", "query",
                        "required", false, "schema", Map.of("type", "string"))));
            }
            // 同一路径+同一方法只允许一个操作，冲突时加序号后缀，避免清单静默丢接口
            String path = api.getPath();
            String verb = api.getMethod().toLowerCase();
            while (true) {
                Object exist = paths.get(path);
                if (exist == null || !((Map<?, ?>) exist).containsKey(verb)) {
                    break;
                }
                path = api.getPath() + "-" + (api.getSeq() == null ? 0 : api.getSeq());
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> pathItem = (Map<String, Object>) paths.computeIfAbsent(
                    path, k -> new LinkedHashMap<String, Object>());
            pathItem.put(verb, op);
        }
        root.put("paths", paths);

        Map<String, Object> schemas = new LinkedHashMap<>();
        for (AggregateModel agg : aggs) {
            List<FieldDef> fields = fieldRepo.findByOwnerTypeAndOwnerIdOrderBySeqAscIdAsc("AGGREGATE", agg.getId());
            Map<String, Object> props = new LinkedHashMap<>();
            for (FieldDef f : fields) {
                props.put(f.getName(), Map.of("type", jsonType(f.getDataType()),
                        "description", f.getMeaning() == null ? f.getName() : f.getMeaning()));
            }
            String cls = Naming.className(agg.getName(), null, agg.getSeq() == null ? 0 : agg.getSeq());
            schemas.put(cls + "Dto", Map.of("type", "object", "properties", props));
            schemas.put(cls + "Vo", Map.of("type", "object", "properties", props));
        }
        root.put("components", Map.of("schemas", schemas));
        return root;
    }

    private String tagOf(ApiEndpoint api, List<AggregateModel> aggs) {
        return aggs.stream().filter(a -> a.getId().equals(api.getAggregateId()))
                .map(AggregateModel::getName).findFirst().orElse("common");
    }

    private String simpleDto(String dto) {
        if (dto == null) {
            return "Object";
        }
        return dto.replace("Result<", "").replace("Page<", "").replace(">", "");
    }

    private String jsonType(String sqlType) {
        if (sqlType == null) {
            return "string";
        }
        String t = sqlType.toLowerCase();
        if (t.contains("int") || t.contains("bigint")) {
            return "integer";
        }
        if (t.contains("decimal") || t.contains("numeric")) {
            return "number";
        }
        if (t.contains("bool")) {
            return "boolean";
        }
        if (t.contains("date") || t.contains("time")) {
            return "string";
        }
        return "string";
    }

    // ---------------- DDL ----------------
    public String ddl(Long projectId) {
        StringBuilder sb = new StringBuilder();
        sb.append("-- Generated by SDDP. 由聚合推导建表语句，字段口径唯一。\n\n");
        List<AggregateModel> aggs = aggRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        for (AggregateModel agg : aggs) {
            if (Boolean.FALSE.equals(agg.getCountable())) {
                continue;
            }
            String table = Naming.tableName(agg.getName(), agg.getTableName(), agg.getSeq() == null ? 0 : agg.getSeq());
            List<FieldDef> fields = fieldRepo.findByOwnerTypeAndOwnerIdOrderBySeqAscIdAsc("AGGREGATE", agg.getId());
            sb.append("-- ").append(agg.getName());
            if (agg.getDescription() != null && !agg.getDescription().isBlank()) {
                sb.append("：").append(agg.getDescription());
            }
            sb.append("\nCREATE TABLE ").append(table).append(" (\n");
            List<String> cols = new ArrayList<>();
            boolean hasPk = fields.stream().anyMatch(f -> Boolean.TRUE.equals(f.getPrimaryKey()));
            if (!hasPk) {
                cols.add("  id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY");
            }
            for (FieldDef f : fields) {
                String col = "  " + (f.getColumnName() == null || f.getColumnName().isBlank()
                        ? toSnake(f.getName()) : f.getColumnName()) + " " + f.getDataType();
                if (Boolean.TRUE.equals(f.getPrimaryKey())) {
                    col += " PRIMARY KEY";
                }
                if (Boolean.TRUE.equals(f.getRequired())) {
                    col += " NOT NULL";
                }
                col += " COMMENT '" + (f.getMeaning() == null ? f.getName() : f.getMeaning()).replace("'", "") + "'";
                cols.add(col);
            }
            sb.append(String.join(",\n", cols)).append("\n);\n\n");
        }
        return sb.toString();
    }

    private String toSnake(String cn) {
        String en = Naming.toEnglish(cn);
        return en.isBlank() ? "col_" + Math.abs(cn.hashCode() % 1000) : en;
    }

    // ---------------- Markdown 设计说明书 ----------------
    public String markdown(Long projectId) {
        Project project = projectRepo.findById(projectId).orElseThrow();
        List<Requirement> reqs = reqRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<BoundedContextModel> ctxs = ctxRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<AggregateModel> aggs = aggRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<UseCaseModel> ucs = useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<ApiEndpoint> apis = apiRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<FpItem> fps = fpRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<GuardrailIssue> issues = issueRepo.findByProjectIdOrderBySeverityAscIdAsc(projectId);
        EstimationSummary est = estimationService.summary(projectId);

        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(project.getName()).append(" 系统设计说明书\n\n");
        sb.append("> 客户：").append(nz(project.getClient())).append("　版本：").append(nz(project.getVersion()))
                .append("　生成方式：SDDP 平台（需求→领域模型→契约→FPA）\n\n");

        sb.append("## 1. 设计范围\n\n").append(nz(project.getScope())).append("\n\n");
        if (project.getOutOfScope() != null && !project.getOutOfScope().isBlank()) {
            sb.append("**范围外**：").append(project.getOutOfScope()).append("\n\n");
        }

        sb.append("## 2. 需求基线\n\n| 编码 | 需求 | 归属模块 | 来源 | 优先级 |\n|---|---|---|---|---|\n");
        for (Requirement r : reqs) {
            if (!"CONFIRMED".equals(r.getStatus())) {
                continue;
            }
            sb.append("| ").append(r.getCode()).append(" | ").append(nz(r.getTitle())).append(" | ")
                    .append(nz(r.getModule())).append(" | ").append(nz(r.getSource())).append(" | ")
                    .append(nz(r.getPriority())).append(" |\n");
        }

        sb.append("\n## 3. 限界上下文\n\n| 上下文 | 类型 | 建模轨道 | 主要角色 |\n|---|---|---|---|\n");
        for (BoundedContextModel c : ctxs) {
            sb.append("| ").append(c.getName()).append(" | ").append(c.getType()).append(" | ")
                    .append("FULL_DDD".equals(c.getTrack()) ? "完整 DDD" : "精简 CRUD").append(" | ")
                    .append(nz(c.getActors())).append(" |\n");
        }

        sb.append("\n## 4. 聚合与实体\n\n");
        for (AggregateModel a : aggs) {
            List<FieldDef> fields = fieldRepo.findByOwnerTypeAndOwnerIdOrderBySeqAscIdAsc("AGGREGATE", a.getId());
            String cls = Naming.className(a.getName(), null, a.getSeq() == null ? 0 : a.getSeq());
            sb.append("### ").append(a.getName()).append("（").append(cls).append("）\n\n");
            sb.append("类型：").append(a.getKind()).append("　表：")
                    .append(Naming.tableName(a.getName(), a.getTableName(), a.getSeq() == null ? 0 : a.getSeq())).append("\n\n");
            if (a.getDescription() != null) {
                sb.append(a.getDescription()).append("\n\n");
            }
            if (a.getInvariants() != null && !a.getInvariants().isBlank()) {
                sb.append("**不变量**\n");
                for (String inv : a.getInvariants().split("\n")) {
                    if (!inv.isBlank()) {
                        sb.append("- ").append(inv.trim()).append("\n");
                    }
                }
                sb.append("\n");
            }
            sb.append("| 字段 | 类型 | 必填 | 含义 |\n|---|---|---|---|\n");
            for (FieldDef f : fields) {
                sb.append("| ").append(f.getName()).append(" | ").append(f.getDataType()).append(" | ")
                        .append(Boolean.TRUE.equals(f.getRequired()) ? "Y" : "").append(" | ")
                        .append(nz(f.getMeaning())).append(" |\n");
            }
            sb.append("\n");
        }

        sb.append("## 5. 用例与接口\n\n| 用例 | 动作 | 类型 | 接口 | 服务方法 |\n|---|---|---|---|---|\n");
        Map<Long, UseCaseModel> ucById = new HashMap<>();
        ucs.forEach(u -> ucById.put(u.getId(), u));
        for (UseCaseModel u : ucs) {
            AggregateModel agg = aggs.stream().filter(a -> a.getId().equals(u.getAggregateId())).findFirst().orElse(null);
            ApiEndpoint api = apis.stream().filter(a -> u.getId().equals(a.getUseCaseId())).findFirst().orElse(null);
            String service = (agg == null ? "Common" : Naming.className(agg.getName(), null, 0)) + "AppService."
                    + (u.getAction() == null ? "execute" : u.getAction().toLowerCase()) + "()";
            sb.append("| ").append(u.getName()).append(" | ").append(u.getAction()).append(" | ")
                    .append(u.getFpType()).append(" | ")
                    .append(api == null ? "-" : api.getMethod() + " " + api.getPath()).append(" | ")
                    .append(service).append(" |\n");
        }

        sb.append("\n## 6. 数据表\n\n```sql\n").append(ddl(projectId)).append("```\n");

        sb.append("\n## 7. 功能点与估算\n\n");
        sb.append("规模：UFP **").append(est.ufp()).append("** FP，复用加权 ").append(est.ufpWeighted())
                .append(" FP，VAF ").append(est.vaf()).append("，AFP **").append(est.afp()).append("** FP\n\n");
        sb.append("| 功能点 | 类型 | DET | RET | FTR | 复杂度 | FP | 模块 |\n|---|---|---|---|---|---|---|---|\n");
        for (FpItem i : fps) {
            sb.append("| ").append(i.getName()).append(" | ").append(i.getFpType()).append(" | ")
                    .append(i.getDet()).append(" | ").append(i.getRet()).append(" | ")
                    .append(i.getFtr()).append(" | ").append(i.getComplexity()).append(" | ")
                    .append(i.getWeight()).append(" | ").append(nz(i.getModule())).append(" |\n");
        }
        sb.append("\n工作量 **").append(est.days()).append("** 人日（").append(est.hours()).append(" 人时），")
                .append("建议报价 **").append(est.quote()).append("** 元（单 FP ").append(est.unitPrice()).append(" 元）\n\n");

        sb.append("## 8. 质量门禁结论\n\n");
        long err = issues.stream().filter(i -> "ERROR".equals(i.getSeverity())).count();
        sb.append(err == 0 ? "未发现阻断性问题。\n\n" : "存在 " + err + " 项必须修正的问题：\n\n");
        for (GuardrailIssue i : issues) {
            if (!"ERROR".equals(i.getSeverity())) {
                continue;
            }
            sb.append("- **").append(i.getRuleCode()).append("** ").append(i.getTitle()).append("：")
                    .append(i.getMessage()).append("\n");
        }
        return sb.toString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}