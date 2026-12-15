package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** 一次 AI 流程执行记录：可回溯、可对比不同模式的效果。 */
@Getter
@Setter
@Entity
@Table(name = "ai_run")
public class AiRun {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    /** HEURISTIC 离线规则 / LLM 大模型 / SPRING_AI */
    private String mode;
    private String model;
    /** SUCCESS / FAILED */
    private String status = "RUNNING";
    private Integer inputChars = 0;
    private Integer reqCount = 0;
    private Integer contextCount = 0;
    private Integer aggregateCount = 0;
    private Integer useCaseCount = 0;
    private Integer apiCount = 0;
    private Long latencyMs = 0L;
    @Column(length = 8000)
    private String stepLog;
    @Column(length = 2000)
    private String error;
    private Instant createdAt = Instant.now();
}
