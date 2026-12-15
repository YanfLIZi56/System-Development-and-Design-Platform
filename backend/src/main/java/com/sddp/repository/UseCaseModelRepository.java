package com.sddp.repository;

import com.sddp.domain.UseCaseModel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UseCaseModelRepository extends JpaRepository<UseCaseModel, Long> {
    List<UseCaseModel> findByProjectIdOrderBySeqAscIdAsc(Long projectId);
    List<UseCaseModel> findByAggregateIdOrderBySeqAscIdAsc(Long aggregateId);
}
