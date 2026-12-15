package com.sddp.engine;

import com.sddp.domain.*;
import com.sddp.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 推导引擎：领域模型 → 功能点 + 接口契约。
 *
 * <p>三条关键口径（写死在代码里，不允许各项目自行解释）：
 * <ol>
 *   <li><b>聚合根 → ILF</b>，不是"表 → ILF"。明细/中间表/字典表不单独计数，避免系统性高估。</li>
 *   <li><b>用例 → 事务</b>，类与接口只是证据，不是计数单位。Command→EI，Query→EQ，Report→EO。</li>
 *   <li><b>DET 取业务字段</b>，技术字段（id / created_at / deleted）不计。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DerivationService {

    private final AggregateModelRepository aggregateRepo;
    private final UseCaseModelRepository useCaseRepo;
    private final FieldDefRepository fieldRepo;
    private final FpItemRepository fpRepo;
    private final ApiEndpointRepository apiRepo;
    private final GuardrailIssueRepository issueRepo;
    private final BoundedContextModelRepository ctxRepo;
    private final RequirementRepository reqRepo;
    private final EstimationParamRepository paramRepo;

    @Transactional
    public Map<String, Object> derive(Long projectId) {
        List<AggregateModel> aggregates = aggregateRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<UseCaseModel> useCases = useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        List<BoundedContextModel> contexts = ctxRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        Map<Long, String> ctxNames = contexts.stream()
                .collect(Collectors.toMap(BoundedContextModel::getId, BoundedContextModel::getName));
        Map<Long, AggregateModel> aggById = aggregates.stream()
                .collect(Collectors.toMap(AggregateModel::getId, a -> a));

        // 字段一次性取回，避免 N+1
        Map<Long, List<FieldDef>> fieldsByAgg = fieldRepo.findByOwnerTypeAndOwnerIdIn("AGGREGATE",
                        aggregates.stream().map(AggregateModel::getId).toList())
                .stream().collect(Collectors.groupingBy(FieldDef::getOwnerId));

        fpRepo.deleteByProjectId(projectId);
        issueRepo.deleteByProjectId(projectId);

        List<FpItem> items = new ArrayList<>();
        int seq = 0;

        // ---------- 数据功能：聚合 → ILF / EIF ----------
        for (AggregateModel agg : aggregates) {
            if (Boolean.FALSE.equals(agg.getCountable())) {
                continue;
            }
            List<FieldDef> fields = fieldsByAgg.getOrDefault(agg.getId(), List.of());
            int det = (int) fields.stream().filter(f -> Boolean.TRUE.equals(f.getCountable())).count();
            String fpType = Boolean.TRUE.equals(agg.getExternal()) ? FpaCalculator.EIF : FpaCalculator.ILF;
            int ret = Math.max(agg.getRet() == null ? 1 : agg.getRet(), 1);
            FpaCalculator.Result r = FpaCalculator.evaluate(fpType, det, ret, 0);
            double ruf = rufOf(projectId, agg.getReuse());

            FpItem it = new FpItem();
            it.setProjectId(projectId);
            it.setSourceType("AGGREGATE");
            it.setSourceId(agg.getId());
            it.setName(agg.getName());
            it.setModule(ctxNames.getOrDefault(agg.getContextId(), "未分模块"));
            it.setFpType(fpType);
            it.setDet(det);
            it.setRet(ret);
            it.setFtr(0);
            it.setComplexity(r.complexity());
            it.setWeight(r.weight());
            it.setRuf(ruf);
            it.setFpAdj(round2(r.weight() * ruf));
            it.setBasis(String.format("聚合%s「%s」→ %s；DET=%d（%d 个业务字段，已排除技术字段）；RET=%d；%s复杂度取 %d FP",
                    "EXTERNAL".equals(agg.getKind()) ? "（外部只读）" : "", agg.getName(), fpType,
                    det, det, ret, r.complexity(), r.weight()));
            it.setEvidence("表 " + Naming.tableName(agg.getName(), agg.getTableName(), agg.getSeq() == null ? 0 : agg.getSeq())
                    + " · 字段 " + fields.stream().filter(f -> Boolean.TRUE.equals(f.getCountable()))
                    .map(FieldDef::getName).limit(8).collect(Collectors.joining("、")));
            it.setSeq(seq++);
            items.add(it);
        }

        // ---------- 事务功能：用例 → EI / EO / EQ ----------
        for (UseCaseModel uc : useCases) {
            if (Boolean.FALSE.equals(uc.getCountable())) {
                continue;
            }
            AggregateModel agg = aggById.get(uc.getAggregateId());
            String fpType = uc.getFpType() != null ? uc.getFpType() : Naming.fpTypeOf(uc.getAction());
            int det = countElements(uc.getElements());
            if (det == 0 && FpaCalculator.EI.equals(fpType) && agg != null) {
                // 未填界面元素时，用聚合业务字段兜底，避免复杂度被判成"低"
                det = (int) fieldsByAgg.getOrDefault(agg.getId(), List.of()).stream()
                        .filter(f -> Boolean.TRUE.equals(f.getCountable())).count();
            }
            int ftr = countFtr(uc, agg);
            FpaCalculator.Result r = FpaCalculator.evaluate(fpType, det, 0, ftr);
            double ruf = rufOf(projectId, uc.getReuse());

            FpItem it = new FpItem();
            it.setProjectId(projectId);
            it.setSourceType("USE_CASE");
            it.setSourceId(uc.getId());
            it.setName(uc.getName());
            it.setModule(ctxNames.getOrDefault(agg == null ? null : agg.getContextId(), "未分模块"));
            it.setFpType(fpType);
            it.setDet(det);
            it.setRet(0);
            it.setFtr(ftr);
            it.setComplexity(r.complexity());
            it.setWeight(r.weight());
            it.setRuf(ruf);
            it.setFpAdj(round2(r.weight() * ruf));
            it.setBasis(String.format("用例「%s」（%s/%s）→ %s；DET=%d（界面/报文字段）；FTR=%d（引用 %d 个数据功能）；%s复杂度取 %d FP",
                    uc.getName(), uc.getKind(), uc.getAction(), fpType, det, ftr, ftr, r.complexity(), r.weight()));
            it.setEvidence("接口 " + pathOf(uc, agg) + " · 服务 " + serviceName(uc, agg));
            it.setSeq(seq++);
            items.add(it);
        }
        fpRepo.saveAll(items);

        // ---------- 接口契约：用例 → API ----------
        apiRepo.deleteByProjectId(projectId);
        int apiSeq = 0;
        List<ApiEndpoint> apis = new ArrayList<>();
        for (UseCaseModel uc : useCases) {
            AggregateModel agg = aggById.get(uc.getAggregateId());
            ApiEndpoint api = new ApiEndpoint();
            api.setProjectId(projectId);
            api.setUseCaseId(uc.getId());
            api.setAggregateId(uc.getAggregateId());
            api.setMethod(Naming.httpMethodOf(uc.getAction()));
            api.setPath(Naming.httpMethodOf(uc.getAction()).equals("GET")
                    ? pathOf(uc, agg) : pathOf(uc, agg));
            api.setSummary(uc.getName());
            String dto = agg == null ? "Object" : Naming.className(agg.getName(), null, 0);
            api.setRequestDto("GET".equals(api.getMethod()) ? "Query" : dto + "Dto");
            api.setResponseDto("Result<" + ("GET".equals(api.getMethod()) ? "Page<" + dto + "Vo>" : dto + "Vo") + ">");
            api.setFields(uc.getElements());
            api.setPermission(uc.getActors());
            api.setIdempotent(!"POST".equals(api.getMethod()));
            api.setNotes("由用例「" + uc.getName() + "」自动生成，可人工覆盖");
            api.setSeq(apiSeq++);
            apis.add(api);
        }
        apiRepo.saveAll(apis);

        // ---------- 质量门禁 ----------
        List<GuardrailIssue> issues = GuardrailEngine.check(projectId, contexts, aggregates, useCases,
                fieldsByAgg, items, requirementsOf(projectId), paramOf(projectId));
        issueRepo.saveAll(issues);

        return Map.of(
                "fpItems", items.size(),
                "apis", apis.size(),
                "issues", issues.size(),
                "errors", issues.stream().filter(i -> "ERROR".equals(i.getSeverity())).count()
        );
    }

    private List<Requirement> requirementsOf(Long projectId) {
        return reqRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
    }

    private EstimationParam paramOf(Long projectId) {
        EstimationParam p = paramRepo.findByProjectId(projectId);
        return p != null ? p : new EstimationParam();
    }

    private double rufOf(Long projectId, String reuse) {
        EstimationParam p = paramOf(projectId);
        if ("mod".equals(reuse)) {
            return p.getRufMod();
        }
        if ("reuse".equals(reuse)) {
            return p.getRufReuse();
        }
        return p.getRufNew();
    }

    private int countElements(String elements) {
        if (elements == null || elements.isBlank()) {
            return 0;
        }
        return (int) Arrays.stream(elements.split("[,，;；\\n\\t]+"))
                .map(String::trim).filter(s -> !s.isEmpty()).count();
    }

    private int countFtr(UseCaseModel uc, AggregateModel agg) {
        Set<Long> refs = new HashSet<>();
        if (agg != null) {
            refs.add(agg.getId());
        }
        if (uc.getRefAggregates() != null && !uc.getRefAggregates().isBlank()) {
            for (String s : uc.getRefAggregates().split(",")) {
                try {
                    refs.add(Long.parseLong(s.trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return refs.size();
    }

    public String pathOf(UseCaseModel uc, AggregateModel agg) {
        String seg = agg == null ? "common" : Naming.pathSegment(agg.getName(), agg.getSeq() == null ? 0 : agg.getSeq());
        String action = uc.getAction() == null ? "CREATE" : uc.getAction();
        String tail = switch (action) {
            case "CREATE" -> "";
            case "UPDATE" -> "/{id}";
            case "DELETE" -> "/{id}";
            case "QUERY" -> "";
            case "EXPORT", "STAT", "REPORT", "PRINT" -> "/" + action.toLowerCase();
            default -> "/" + action.toLowerCase();
        };
        return "/api/" + seg + tail;
    }

    public String serviceName(UseCaseModel uc, AggregateModel agg) {
        return (agg == null ? "Common" : Naming.className(agg.getName(), null, 0)) + "AppService." +
                switch (uc.getAction() == null ? "CREATE" : uc.getAction()) {
                    case "CREATE" -> "create";
                    case "UPDATE" -> "update";
                    case "DELETE" -> "delete";
                    case "APPROVE" -> "approve";
                    case "QUERY" -> "query";
                    case "IMPORT" -> "importData";
                    case "EXPORT" -> "export";
                    case "STAT", "REPORT" -> "statistics";
                    case "PRINT" -> "print";
                    default -> "execute";
                } + "()";
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}