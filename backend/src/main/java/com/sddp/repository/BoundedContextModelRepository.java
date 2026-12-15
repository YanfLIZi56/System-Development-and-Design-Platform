package com.sddp.repository;

import com.sddp.domain.BoundedContextModel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BoundedContextModelRepository extends JpaRepository<BoundedContextModel, Long> {
    List<BoundedContextModel> findByProjectIdOrderBySeqAscIdAsc(Long projectId);
}
