package com.sddp.repository;

import com.sddp.domain.AiRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiRunRepository extends JpaRepository<AiRun, Long> {
    List<AiRun> findByProjectIdOrderByIdDesc(Long projectId);
}
