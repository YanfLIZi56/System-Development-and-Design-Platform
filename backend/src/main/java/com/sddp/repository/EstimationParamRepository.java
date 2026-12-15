package com.sddp.repository;

import com.sddp.domain.EstimationParam;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EstimationParamRepository extends JpaRepository<EstimationParam, Long> {
    EstimationParam findByProjectId(Long projectId);
}
