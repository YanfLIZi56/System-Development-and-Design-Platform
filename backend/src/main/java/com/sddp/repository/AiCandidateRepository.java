package com.sddp.repository;

import com.sddp.domain.AiCandidate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface AiCandidateRepository extends JpaRepository<AiCandidate, Long> {
    List<AiCandidate> findByProjectIdAndStatusOrderByIdAsc(Long projectId, String status);
    List<AiCandidate> findByProjectIdOrderByIdAsc(Long projectId);

    /**
     * 重跑流程前清掉上一轮的 PENDING 候选。
     *
     * <p>派生 delete 方法默认不带事务，运行期会抛
     * "No EntityManager with actual transaction available for current thread"。
     * 这里显式声明事务边界——一个短事务，别指望调用方的长事务。
     */
    @Transactional
    void deleteByProjectIdAndStatusAndKind(Long projectId, String status, String kind);
}