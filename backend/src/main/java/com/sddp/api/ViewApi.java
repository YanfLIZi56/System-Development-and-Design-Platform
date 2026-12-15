package com.sddp.api;

import com.sddp.engine.ViewService;
import com.sddp.repository.FpItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 三套视图 + 功能点明细查询 */
@RestController
@RequestMapping("/api/projects/{pid}/views")
@RequiredArgsConstructor
public class ViewApi {

    private final ViewService viewService;
    private final FpItemRepository fpRepo;

    @GetMapping("/business")
    public Map<String, Object> business(@PathVariable Long pid) {
        return viewService.business(pid);
    }

    @GetMapping("/domain")
    public Map<String, Object> domain(@PathVariable Long pid) {
        return viewService.domain(pid);
    }

    @GetMapping("/fpa")
    public Map<String, Object> fpa(@PathVariable Long pid) {
        return viewService.fpa(pid);
    }
}
