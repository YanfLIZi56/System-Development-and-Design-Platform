package com.sddp.api;

import com.sddp.engine.ContractService;
import com.sddp.engine.EstimationService;
import com.sddp.engine.model.EstimationSummary;
import com.sddp.repository.FpItemRepository;
import com.sddp.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 制品导出：OpenAPI / DDL / Markdown 设计说明书 / FPA CSV */
@RestController
@RequestMapping("/api/projects/{pid}/export")
@RequiredArgsConstructor
public class ExportApi {

    private final ContractService contractService;
    private final EstimationService estimationService;
    private final FpItemRepository fpRepo;
    private final ProjectRepository projectRepo;

    @GetMapping("/openapi")
    public Map<String, Object> openApi(@PathVariable Long pid) {
        return contractService.openApi(pid);
    }

    @GetMapping(value = "/ddl", produces = "text/plain;charset=UTF-8")
    public String ddl(@PathVariable Long pid) {
        return contractService.ddl(pid);
    }

    @GetMapping(value = "/design.md", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<String> markdown(@PathVariable Long pid) {
        String md = contractService.markdown(pid);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''"
                        + enc(name(pid) + "-设计说明书.md"))
                .contentType(MediaType.TEXT_PLAIN)
                .body(md);
    }

    @GetMapping(value = "/fpa.csv", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<String> fpaCsv(@PathVariable Long pid) {
        StringBuilder sb = new StringBuilder("\ufeff");
        sb.append("序号,功能点,类型,模块,DET,RET,FTR,复杂度,权重FP,复用系数,加权FP,推导依据\n");
        var items = fpRepo.findByProjectIdOrderBySeqAscIdAsc(pid);
        int i = 1;
        for (var it : items) {
            sb.append(i++).append(",")
                    .append(q(it.getName())).append(",").append(it.getFpType()).append(",")
                    .append(q(it.getModule())).append(",").append(it.getDet()).append(",")
                    .append(it.getRet()).append(",").append(it.getFtr()).append(",")
                    .append(it.getComplexity()).append(",").append(it.getWeight()).append(",")
                    .append(it.getRuf()).append(",").append(it.getFpAdj()).append(",")
                    .append(q(it.getBasis())).append("\n");
        }
        EstimationSummary s = estimationService.summary(pid);
        sb.append("\nUFP,").append(s.ufp()).append(",复用加权,").append(s.ufpWeighted())
                .append(",TDI,").append(s.tdi()).append(",VAF,").append(s.vaf())
                .append(",AFP,").append(s.afp()).append(",人日,").append(s.days())
                .append(",报价,").append(s.quote()).append("\n");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''"
                        + enc(name(pid) + "-FPA.csv"))
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(sb.toString());
    }

    private String name(Long pid) {
        return projectRepo.findById(pid).map(p -> p.getName() == null ? "project" : p.getName()).orElse("project");
    }

    private String q(String s) {
        return "\"" + (s == null ? "" : s.replace("\"", "\"\"")) + "\"";
    }

    private String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
