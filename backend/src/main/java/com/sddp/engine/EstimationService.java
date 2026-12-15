package com.sddp.engine;

import com.sddp.domain.EstimationParam;
import com.sddp.domain.FpItem;
import com.sddp.repository.EstimationParamRepository;
import com.sddp.repository.FpItemRepository;
import com.sddp.engine.model.EstimationSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 估算服务：只做算术，不做判断。所有数字来自 FpItem 快照 + 项目参数，
 * 参数一改立刻重算，因此"改了参数重新计算"是天然成立的。
 */
@Service
@RequiredArgsConstructor
public class EstimationService {

    private final FpItemRepository fpRepo;
    private final EstimationParamRepository paramRepo;

    public EstimationSummary summary(Long projectId) {
        List<FpItem> items = fpRepo.findByProjectIdOrderBySeqAscIdAsc(projectId);
        EstimationParam p = paramRepo.findByProjectId(projectId);
        if (p == null) {
            p = new EstimationParam();
        }

        double ufp = items.stream().mapToDouble(i -> i.getWeight() == null ? 0 : i.getWeight()).sum();
        double weighted = items.stream().mapToDouble(i -> i.getFpAdj() == null ? 0 : i.getFpAdj()).sum();
        int tdi = GuardrailEngine.parseTdi(p);
        double vaf = FpaCalculator.vaf(tdi);
        double afp = weighted * vaf;
        double hours = afp * nz(p.getProductivity(), 8);
        double days = hours / Math.max(0.1, nz(p.getHoursPerDay(), 8));
        double months = days / Math.max(0.1, nz(p.getDaysPerMonth(), 21.75));
        double cost = days * nz(p.getRate(), 0);
        double quote = cost * (1 + nz(p.getBuffer(), 0));
        double unitPrice = afp > 0 ? quote / afp : 0;

        Map<String, EstimationSummary.TypeStat> byType = new LinkedHashMap<>();
        for (String t : List.of("ILF", "EIF", "EI", "EO", "EQ")) {
            int c = 0;
            double fp = 0;
            for (FpItem i : items) {
                if (t.equals(i.getFpType())) {
                    c++;
                    fp += i.getWeight() == null ? 0 : i.getWeight();
                }
            }
            byType.put(t, new EstimationSummary.TypeStat(c, round1(fp), ufp > 0 ? round1(fp / ufp * 100) : 0));
        }

        Map<String, EstimationSummary.ModuleStat> byModule = new LinkedHashMap<>();
        for (FpItem i : items) {
            String m = i.getModule() == null ? "未分模块" : i.getModule();
            EstimationSummary.ModuleStat old = byModule.get(m);
            int c = old == null ? 1 : old.count() + 1;
            double fp = (old == null ? 0 : old.fp()) + (i.getWeight() == null ? 0 : i.getWeight());
            double w = (old == null ? 0 : old.weighted()) + (i.getFpAdj() == null ? 0 : i.getFpAdj());
            byModule.put(m, new EstimationSummary.ModuleStat(c, round1(fp), round1(w), 0));
        }
        // 补占比并按 UFP 降序
        List<Map.Entry<String, EstimationSummary.ModuleStat>> entries = new ArrayList<>(byModule.entrySet());
        entries.sort((a, b) -> Double.compare(b.getValue().fp(), a.getValue().fp()));
        Map<String, EstimationSummary.ModuleStat> moduleSorted = new LinkedHashMap<>();
        for (var e : entries) {
            EstimationSummary.ModuleStat s = e.getValue();
            moduleSorted.put(e.getKey(), new EstimationSummary.ModuleStat(s.count(), s.fp(), s.weighted(),
                    ufp > 0 ? round1(s.fp() / ufp * 100) : 0));
        }

        List<EstimationSummary.Scenario> scenarios = List.of(
                new EstimationSummary.Scenario("乐观", "生产率提升 15%，需求稳定", round1(days * 0.85), Math.round(quote * 0.85)),
                new EstimationSummary.Scenario("基准", "按当前参数", round1(days), Math.round(quote)),
                new EstimationSummary.Scenario("保守", "生产率下降 20%，需求变更增多", round1(days * 1.2), Math.round(quote * 1.2))
        );

        return new EstimationSummary(round1(ufp), round1(weighted), tdi, vaf, round1(afp), round1(hours),
                round1(days), round2(months), Math.round(cost), Math.round(quote), Math.round(unitPrice),
                items.size(), byType, moduleSorted, scenarios);
    }

    private static double nz(Double v, double def) {
        return v == null ? def : v;
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}