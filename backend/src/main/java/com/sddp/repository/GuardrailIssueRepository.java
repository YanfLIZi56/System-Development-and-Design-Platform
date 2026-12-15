package com.sddp.repository;

import com.sddp.domain.GuardrailIssue;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GuardrailIssueRepository extends JpaRepository<GuardrailIssue, Long> {
    List<GuardrailIssue> findByProjectIdOrderBySeverityAscIdAsc(Long projectId);
    void deleteByProjectId(Long projectId);
}
