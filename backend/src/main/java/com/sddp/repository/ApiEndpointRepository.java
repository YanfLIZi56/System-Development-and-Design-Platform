package com.sddp.repository;

import com.sddp.domain.ApiEndpoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApiEndpointRepository extends JpaRepository<ApiEndpoint, Long> {
    List<ApiEndpoint> findByProjectIdOrderBySeqAscIdAsc(Long projectId);
    void deleteByProjectId(Long projectId);
}
