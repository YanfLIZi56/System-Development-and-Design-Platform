package com.sddp.api;

import com.sddp.domain.*;
import com.sddp.engine.DerivationService;
import com.sddp.engine.Naming;
import com.sddp.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 设计主线 API：需求 → 上下文 → 聚合/字段 → 用例，最后统一触发推导。
 *
 * <p>约定：任何结构变更后都要调 POST /derive，重新生成功能点、接口与门禁结论。
 * 这样"改了模型估算自动跟着变"不需要额外同步逻辑。
 */
@RestController
@RequestMapping("/api/projects/{pid}")
@RequiredArgsConstructor
public class DesignApi {

    private final RequirementRepository reqRepo;
    private final BoundedContextModelRepository ctxRepo;
    private final AggregateModelRepository aggRepo;
    private final FieldDefRepository fieldRepo;
    private final UseCaseModelRepository useCaseRepo;
    private final DerivationService derivationService;

    // ---------------- 需求 ----------------
    @GetMapping("/requirements")
    public List<Requirement> requirements(@PathVariable Long pid) {
        return reqRepo.findByProjectIdOrderBySeqAscIdAsc(pid);
    }

    @PostMapping("/requirements")
    public Requirement addRequirement(@PathVariable Long pid, @RequestBody Requirement r) {
        r.setId(null);
        r.setProjectId(pid);
        r.setSeq(reqRepo.findByProjectIdOrderBySeqAscIdAsc(pid).size());
        return reqRepo.save(r);
    }

    @PutMapping("/requirements/{id}")
    public Requirement updateRequirement(@PathVariable Long pid, @PathVariable Long id, @RequestBody Requirement in) {
        Requirement r = reqRepo.findById(id).orElseThrow();
        r.setCode(in.getCode());
        r.setTitle(in.getTitle());
        r.setDetail(in.getDetail());
        r.setModule(in.getModule());
        r.setSource(in.getSource());
        r.setPriority(in.getPriority());
        r.setStatus(in.getStatus());
        r.setConflictNote(in.getConflictNote());
        r.setContextId(in.getContextId());
        return reqRepo.save(r);
    }

    @DeleteMapping("/requirements/{id}")
    public Map<String, Object> deleteRequirement(@PathVariable Long pid, @PathVariable Long id) {
        reqRepo.deleteById(id);
        return Map.of("ok", true);
    }

    // ---------------- 上下文 ----------------
    @GetMapping("/contexts")
    public List<BoundedContextModel> contexts(@PathVariable Long pid) {
        return ctxRepo.findByProjectIdOrderBySeqAscIdAsc(pid);
    }

    @PostMapping("/contexts")
    public BoundedContextModel addContext(@PathVariable Long pid, @RequestBody BoundedContextModel c) {
        c.setId(null);
        c.setProjectId(pid);
        c.setSeq(ctxRepo.findByProjectIdOrderBySeqAscIdAsc(pid).size());
        return ctxRepo.save(c);
    }

    @PutMapping("/contexts/{id}")
    public BoundedContextModel updateContext(@PathVariable Long pid, @PathVariable Long id,
                                             @RequestBody BoundedContextModel in) {
        BoundedContextModel c = ctxRepo.findById(id).orElseThrow();
        c.setName(in.getName());
        c.setDescription(in.getDescription());
        c.setType(in.getType());
        c.setTrack(in.getTrack());
        c.setActors(in.getActors());
        return ctxRepo.save(c);
    }

    @DeleteMapping("/contexts/{id}")
    @Transactional
    public Map<String, Object> deleteContext(@PathVariable Long pid, @PathVariable Long id) {
        ctxRepo.deleteById(id);
        return Map.of("ok", true);
    }

    // ---------------- 聚合 ----------------
    @GetMapping("/aggregates")
    public List<Map<String, Object>> aggregates(@PathVariable Long pid) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (AggregateModel a : aggRepo.findByProjectIdOrderBySeqAscIdAsc(pid)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("aggregate", a);
            m.put("fields", fieldRepo.findByOwnerTypeAndOwnerIdOrderBySeqAscIdAsc("AGGREGATE", a.getId()));
            m.put("className", Naming.className(a.getName(), null, a.getSeq() == null ? 0 : a.getSeq()));
            m.put("tableName", Naming.tableName(a.getName(), a.getTableName(), a.getSeq() == null ? 0 : a.getSeq()));
            out.add(m);
        }
        return out;
    }

    @PostMapping("/aggregates")
    public AggregateModel addAggregate(@PathVariable Long pid, @RequestBody AggregateModel a) {
        a.setId(null);
        a.setProjectId(pid);
        a.setSeq(aggRepo.findByProjectIdOrderBySeqAscIdAsc(pid).size());
        return aggRepo.save(a);
    }

    @PutMapping("/aggregates/{id}")
    public AggregateModel updateAggregate(@PathVariable Long pid, @PathVariable Long id, @RequestBody AggregateModel in) {
        AggregateModel a = aggRepo.findById(id).orElseThrow();
        a.setName(in.getName());
        a.setContextId(in.getContextId());
        a.setKind(in.getKind());
        a.setDescription(in.getDescription());
        a.setInvariants(in.getInvariants());
        a.setRet(in.getRet());
        a.setExternal(in.getExternal());
        a.setCountable(in.getCountable());
        a.setReuse(in.getReuse());
        a.setTableName(in.getTableName());
        return aggRepo.save(a);
    }

    @DeleteMapping("/aggregates/{id}")
    @Transactional
    public Map<String, Object> deleteAggregate(@PathVariable Long pid, @PathVariable Long id) {
        fieldRepo.deleteByOwnerTypeAndOwnerId("AGGREGATE", id);
        aggRepo.deleteById(id);
        return Map.of("ok", true);
    }

    /** 整体替换字段清单：DDL / DET 都从这里取，所以允许一次性提交 */
    @PutMapping("/aggregates/{id}/fields")
    @Transactional
    public List<FieldDef> replaceFields(@PathVariable Long pid, @PathVariable Long id, @RequestBody List<FieldDef> fields) {
        fieldRepo.deleteByOwnerTypeAndOwnerId("AGGREGATE", id);
        int i = 0;
        List<FieldDef> saved = new ArrayList<>();
        for (FieldDef f : fields) {
            f.setId(null);
            f.setOwnerType("AGGREGATE");
            f.setOwnerId(id);
            f.setSeq(i++);
            if (f.getCountable() == null) {
                f.setCountable(!Naming.isTechnicalField(f.getName()));
            }
            if (f.getColumnName() == null || f.getColumnName().isBlank()) {
                String en = Naming.toEnglish(f.getName());
                f.setColumnName(en.isBlank() ? "col_" + (i) : en);
            }
            saved.add(fieldRepo.save(f));
        }
        return saved;
    }

    // ---------------- 用例 ----------------
    @GetMapping("/use-cases")
    public List<UseCaseModel> useCases(@PathVariable Long pid) {
        return useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(pid);
    }

    @PostMapping("/use-cases")
    public UseCaseModel addUseCase(@PathVariable Long pid, @RequestBody UseCaseModel u) {
        u.setId(null);
        u.setProjectId(pid);
        u.setSeq(useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(pid).size());
        if (u.getCode() == null) {
            u.setCode("UC-" + String.format("%03d", u.getSeq() + 1));
        }
        u.setKind(Naming.kindOf(u.getAction()));
        u.setFpType(Naming.fpTypeOf(u.getAction()));
        return useCaseRepo.save(u);
    }

    @PutMapping("/use-cases/{id}")
    public UseCaseModel updateUseCase(@PathVariable Long pid, @PathVariable Long id, @RequestBody UseCaseModel in) {
        UseCaseModel u = useCaseRepo.findById(id).orElseThrow();
        u.setName(in.getName());
        u.setAggregateId(in.getAggregateId());
        u.setAction(in.getAction());
        u.setKind(Naming.kindOf(in.getAction()));
        u.setFpType(in.getFpType() == null ? Naming.fpTypeOf(in.getAction()) : in.getFpType());
        u.setDescription(in.getDescription());
        u.setActors(in.getActors());
        u.setElements(in.getElements());
        u.setRefAggregates(in.getRefAggregates());
        u.setReuse(in.getReuse());
        u.setCountable(in.getCountable());
        return useCaseRepo.save(u);
    }

    @DeleteMapping("/use-cases/{id}")
    public Map<String, Object> deleteUseCase(@PathVariable Long pid, @PathVariable Long id) {
        useCaseRepo.deleteById(id);
        return Map.of("ok", true);
    }

    // ---------------- 推导 ----------------
    @PostMapping("/derive")
    public Map<String, Object> derive(@PathVariable Long pid) {
        return derivationService.derive(pid);
    }
}