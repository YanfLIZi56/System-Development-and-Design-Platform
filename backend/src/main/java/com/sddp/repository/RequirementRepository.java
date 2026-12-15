package com.sddp.repository;

import com.sddp.domain.Requirement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RequirementRepository extends JpaRepository<Requirement, Long> {
    List<Requirement> findByProjectIdOrderBySeqAscIdAsc(Long projectId);
    long countByProjectIdAndStatus(Long projectId, String status);
    List<Requirement> findByProjectIdAndStatus(Long projectId, String status);
}
