package com.sddp.repository;

import com.sddp.domain.AggregateModel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AggregateModelRepository extends JpaRepository<AggregateModel, Long> {
    List<AggregateModel> findByProjectIdOrderBySeqAscIdAsc(Long projectId);
    List<AggregateModel> findByContextIdOrderBySeqAscIdAsc(Long contextId);
}
