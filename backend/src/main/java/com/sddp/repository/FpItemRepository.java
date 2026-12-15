package com.sddp.repository;

import com.sddp.domain.FpItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FpItemRepository extends JpaRepository<FpItem, Long> {
    List<FpItem> findByProjectIdOrderBySeqAscIdAsc(Long projectId);
    void deleteByProjectId(Long projectId);
}
