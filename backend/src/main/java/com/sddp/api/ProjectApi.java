package com.sddp.api;

import com.sddp.domain.EstimationParam;
import com.sddp.domain.Project;
import com.sddp.engine.ViewService;
import com.sddp.repository.EstimationParamRepository;
import com.sddp.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectApi {

    private final ProjectRepository projectRepo;
    private final EstimationParamRepository paramRepo;
    private final ViewService viewService;

    @GetMapping
    public List<Project> list() {
        return projectRepo.findAllByOrderByUpdatedAtDesc();
    }

    @PostMapping
    @Transactional
    public Project create(@RequestBody Project p) {
        p.setId(null);
        p.setCreatedAt(Instant.now());
        Project saved = projectRepo.save(p);
        EstimationParam param = new EstimationParam();
        param.setProjectId(saved.getId());
        paramRepo.save(param);
        return saved;
    }

    @GetMapping("/{id}")
    public Project get(@PathVariable Long id) {
        return projectRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("项目不存在"));
    }

    @PutMapping("/{id}")
    public Project update(@PathVariable Long id, @RequestBody Project p) {
        Project db = projectRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("项目不存在"));
        db.setName(p.getName());
        db.setClient(p.getClient());
        db.setVersion(p.getVersion());
        db.setDescription(p.getDescription());
        db.setScope(p.getScope());
        db.setOutOfScope(p.getOutOfScope());
        return projectRepo.save(db);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public Map<String, Object> delete(@PathVariable Long id) {
        projectRepo.deleteById(id);
        return Map.of("ok", true);
    }

    @GetMapping("/{id}/overview")
    public Map<String, Object> overview(@PathVariable Long id) {
        return viewService.overview(id);
    }

    @GetMapping("/{id}/params")
    public EstimationParam params(@PathVariable Long id) {
        EstimationParam p = paramRepo.findByProjectId(id);
        if (p == null) {
            p = new EstimationParam();
            p.setProjectId(id);
            paramRepo.save(p);
        }
        return p;
    }

    @PutMapping("/{id}/params")
    public EstimationParam updateParams(@PathVariable Long id, @RequestBody EstimationParam in) {
        EstimationParam p = paramRepo.findByProjectId(id);
        if (p == null) {
            p = new EstimationParam();
            p.setProjectId(id);
        }
        p.setProductivity(in.getProductivity());
        p.setHoursPerDay(in.getHoursPerDay());
        p.setDaysPerMonth(in.getDaysPerMonth());
        p.setRate(in.getRate());
        p.setBuffer(in.getBuffer());
        p.setRufNew(in.getRufNew());
        p.setRufMod(in.getRufMod());
        p.setRufReuse(in.getRufReuse());
        p.setGsc(in.getGsc());
        return paramRepo.save(p);
    }
}
