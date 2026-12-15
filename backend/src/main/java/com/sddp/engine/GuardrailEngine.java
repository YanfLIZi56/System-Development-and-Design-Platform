package com.sddp.engine;

import com.sddp.domain.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 质量门禁：把评审最常挑的刺做成规则，让人只看告警项。
 *
 * <p>规则刻意保持"可解释"：每条都说明为什么，而不是给一个分数。
 * 规则清单见 {@link #RULE_CATALOG}，前端"质量门禁"页会展示全部规则。
 */
public final class GuardrailEngine {

    public static final List<String> RULE_CATALOG = List.of(
            "GR01 项目必须至少有一个 ILF，否则数据域缺失",
            "GR02 EI 必须引用数据功能（FTR ≥ 1）",
            "GR03 聚合必须有业务字段（DET ≥ 1）",
            "GR04 事务必须有界面/报文字段（DET ≥ 1）",
            "GR05 每个 ILF 至少要有 1 个事务读写",
            "GR06 单个 ILF 的事务数应在 2~8 之间（过少疑漏登，过多疑过度拆分）",
            "GR07 名称含统计/汇总/导出语义的事务应为 EO 而非 EQ",
            "GR08 外部只读数据（EIF）不得被写操作用例引用",
            "GR09 跨上下文同名聚合需确认是否概念重复",
            "GR10 需求必须归属限界上下文，否则设计无法追溯",
            "GR11 值对象/技术实体不应计入 FPA",
            "GR12 TDI 打分需在合理区间（0 < TDI ≤ 70）"
    );

    private GuardrailEngine() {
    }

    public static List<GuardrailIssue> check(Long projectId,
                                             List<BoundedContextModel> contexts,
                                             List<AggregateModel> aggregates,
                                             List<UseCaseModel> useCases,
                                             Map<Long, List<FieldDef>> fieldsByAgg,
                                             List<FpItem> items,
                                             List<Requirement> requirements,
                                             EstimationParam param) {
        List<GuardrailIssue> out = new ArrayList<>();
        Map<Long, AggregateModel> aggById = aggregates.stream()
                .collect(Collectors.toMap(AggregateModel::getId, a -> a, (a, b) -> a));
        Map<Long, FpItem> fpByAgg = items.stream()
                .filter(i -> "AGGREGATE".equals(i.getSourceType()))
                .collect(Collectors.toMap(FpItem::getSourceId, i -> i, (a, b) -> a));

        long ilfCount = items.stream().filter(i -> FpaCalculator.ILF.equals(i.getFpType())).count();
        if (ilfCount == 0) {
            out.add(issue(projectId, "ERROR", "GR01", "PROJECT", projectId, "缺少内部逻辑文件（ILF）",
                    "整份设计没有任何聚合被识别为 ILF，说明业务数据没有被建模。事务都是基于数据文件的，缺 ILF 会让 UFP 明显偏低。",
                    "先补聚合根：找出系统自己维护的核心业务实体（单据、档案、库存等）。"));
        }

        for (UseCaseModel uc : useCases) {
            if (Boolean.FALSE.equals(uc.getCountable())) {
                continue;
            }
            AggregateModel agg = aggById.get(uc.getAggregateId());
            String fpType = uc.getFpType() != null ? uc.getFpType() : Naming.fpTypeOf(uc.getAction());
            if (FpaCalculator.EI.equals(fpType) && agg == null) {
                out.add(issue(projectId, "ERROR", "GR02", "USE_CASE", uc.getId(), "EI 未绑定聚合：" + uc.getName(),
                        "写操作必须落在一个聚合上，否则无法确定它维护了哪个数据功能，FTR 会算成 0。",
                        "给该用例指定所属聚合，或补上引用的聚合。"));
            }
            int det = uc.getElements() == null || uc.getElements().isBlank() ? 0
                    : (int) Arrays.stream(uc.getElements().split("[,，;；\\n\\t]+")).filter(s -> !s.isBlank()).count();
            if (det == 0) {
                out.add(issue(projectId, "WARN", "GR04", "USE_CASE", uc.getId(), "事务未填界面/报文字段：" + uc.getName(),
                        "DET 为空会被判成「低」复杂度，事务权重被低估。",
                        "列出该界面/报文的输入或输出字段。"));
            }
            boolean derived = uc.getName() != null && uc.getName().matches(".*(统计|汇总|报表|导出|对账|分析|打印).*");
            if (FpaCalculator.EQ.equals(fpType) && derived) {
                out.add(issue(projectId, "WARN", "GR07", "USE_CASE", uc.getId(), "疑似类型误判（EQ → EO）：" + uc.getName(),
                        "名称含加工/汇总语义，若输出包含计算或派生数据，应登记为 EO（权重高于 EQ）。",
                        "确认输出是否含派生数据，是则改为 EO。"));
            }
            boolean trueWrite = List.of("UPDATE", "DELETE").contains(uc.getAction());
            if (agg != null && Boolean.TRUE.equals(agg.getExternal()) && FpaCalculator.EI.equals(fpType) && trueWrite) {
                out.add(issue(projectId, "ERROR", "GR08", "USE_CASE", uc.getId(), "外部只读数据被写操作引用：" + uc.getName(),
                        "EIF 表示本系统不维护的外部数据，写它意味着边界判断错了。",
                        "要么改为本系统维护的聚合（ILF），要么把该用例改成查询/同步。"));
            }
        }

        for (AggregateModel agg : aggregates) {
            List<FieldDef> fields = fieldsByAgg.getOrDefault(agg.getId(), List.of());
            long bizFields = fields.stream().filter(f -> Boolean.TRUE.equals(f.getCountable())).count();
            if (bizFields == 0 && Boolean.TRUE.equals(agg.getCountable())) {
                out.add(issue(projectId, "ERROR", "GR03", "AGGREGATE", agg.getId(), "聚合没有业务字段：" + agg.getName(),
                        "DET 由业务字段得出，为空则复杂度判定失效，ILF 权重会停在 7 FP。",
                        "补齐该聚合的业务字段清单。"));
            }
            if ("VO".equals(agg.getKind()) && Boolean.TRUE.equals(agg.getCountable())) {
                out.add(issue(projectId, "INFO", "GR11", "AGGREGATE", agg.getId(), "值对象被计入 FPA：" + agg.getName(),
                        "值对象不是独立的数据文件，计入会重复计数。",
                        "把「计入 FPA」关掉。"));
            }
            List<UseCaseModel> own = useCases.stream()
                    .filter(u -> agg.getId().equals(u.getAggregateId()) && !Boolean.FALSE.equals(u.getCountable()))
                    .toList();
            if (own.isEmpty() && Boolean.TRUE.equals(agg.getCountable())) {
                out.add(issue(projectId, "ERROR", "GR05", "AGGREGATE", agg.getId(), "数据文件无事务读写：" + agg.getName(),
                        "ILF 若没有任何事务维护或查询，要么漏登了相关功能，要么这条不该计入。",
                        "补 CRUD/查询用例，或确认该数据功能不在范围内。"));
            } else if (Boolean.TRUE.equals(agg.getCountable()) && (own.size() < 2 || own.size() > 8)) {
                out.add(issue(projectId, "WARN", "GR06", "AGGREGATE", agg.getId(),
                        "事务数与经验区间不符：" + agg.getName() + "（" + own.size() + " 个）",
                        own.size() < 2 ? "只有一个事务，通常意味着漏登了查询入口或维护功能。" : "事务过多通常意味着把多个聚合合成了一个，或按接口而非用例计数。",
                        "复核该聚合的用例清单。"));
            }
            FpItem fp = fpByAgg.get(agg.getId());
            if (fp != null && fp.getDet() > 40) {
                out.add(issue(projectId, "WARN", "GR03", "AGGREGATE", agg.getId(), "DET 偏大，请核对口径：" + agg.getName(),
                        "当前 DET=" + fp.getDet() + "，超过 40 通常是把多个实体合并登记了。",
                        "考虑拆分聚合，或确认字段统计口径。"));
            }
        }

        // GR09 跨上下文同名聚合
        Map<String, List<AggregateModel>> byName = aggregates.stream()
                .collect(Collectors.groupingBy(AggregateModel::getName));
        byName.forEach((name, list) -> {
            Set<Long> ctxs = list.stream().map(AggregateModel::getContextId).collect(Collectors.toSet());
            if (list.size() > 1 && ctxs.size() > 1) {
                out.add(issue(projectId, "WARN", "GR09", "AGGREGATE", list.get(0).getId(), "跨上下文同名聚合：" + name,
                        "同一概念出现在多个限界上下文，要么是概念重复（设计冗余），要么确实含义不同（应改名区分）。",
                        "确认是否合并，或重命名为不同概念。"));
            }
        });

        // GR10 需求归属
        for (Requirement r : requirements) {
            if ("CONFIRMED".equals(r.getStatus()) && r.getContextId() == null) {
                out.add(issue(projectId, "WARN", "GR10", "REQUIREMENT", r.getId(), "需求未归属上下文：" + r.getCode() + " " + r.getTitle(),
                        "需求没挂到限界上下文，设计产物就无法回溯到需求，评审会问「这条需求落在哪」。",
                        "把需求分配到对应上下文。"));
            }
        }

        // GR12 TDI
        int tdi = parseTdi(param);
        if (tdi > 70) {
            out.add(issue(projectId, "WARN", "GR12", "PROJECT", projectId, "TDI 过高：" + tdi,
                    "VAF 已顶到区间上沿，评审通常要求逐项说明理由。",
                    "复核 14 项系统特征打分，或提供打分依据。"));
        }

        out.sort(Comparator.comparing((GuardrailIssue i) -> switch (i.getSeverity()) {
            case "ERROR" -> 0;
            case "WARN" -> 1;
            default -> 2;
        }).thenComparing(GuardrailIssue::getRuleCode));
        return out;
    }

    public static int parseTdi(EstimationParam p) {
        if (p == null || p.getGsc() == null || p.getGsc().isBlank()) {
            return 0;
        }
        int sum = 0;
        for (String s : p.getGsc().split(",")) {
            try {
                sum += Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return sum;
    }

    private static GuardrailIssue issue(Long projectId, String severity, String code, String targetType,
                                        Long targetId, String title, String message, String suggestion) {
        GuardrailIssue i = new GuardrailIssue();
        i.setProjectId(projectId);
        i.setSeverity(severity);
        i.setRuleCode(code);
        i.setTargetType(targetType);
        i.setTargetId(targetId);
        i.setTargetName(title);
        i.setTitle(title);
        i.setMessage(message);
        i.setSuggestion(suggestion);
        return i;
    }
}