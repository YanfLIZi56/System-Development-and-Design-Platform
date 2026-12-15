package com.sddp.engine.model;

import java.util.List;
import java.util.Map;

/** 估算结果汇总（纯计算产物，不落库，随时按当前清单重算）。 */
public record EstimationSummary(
        double ufp,
        double ufpWeighted,
        int tdi,
        double vaf,
        double afp,
        double hours,
        double days,
        double months,
        double cost,
        double quote,
        double unitPrice,
        int itemCount,
        Map<String, TypeStat> byType,
        Map<String, ModuleStat> byModule,
        List<Scenario> scenarios
) {
    public record TypeStat(int count, double fp, double ratio) {
    }

    public record ModuleStat(int count, double fp, double weighted, double ratio) {
    }

    /** 敏感性分析：乐观 / 基准 / 保守 */
    public record Scenario(String name, String assumption, double days, double quote) {
    }
}
