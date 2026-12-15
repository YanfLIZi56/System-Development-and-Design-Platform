package com.sddp.repository;

import com.sddp.domain.AiCandidate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiCandidateRepository extends JpaRepository<AiCandidate, Long> {
    List<AiCandidate> findByProjectIdAndStatusOrderByIdAsc(Long projectId, String status);
    List<AiCandidate> findByProjectIdOrderByIdAsc(Long projectId);
    void deleteByProjectIdAndStatusAndKind(Long projectId, String status, String kind);
}
