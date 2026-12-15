package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** AI 产出的候选对象：必须人工确认才落库为正式设计，避免"看着专业但没法用"。 */
@Getter
@Setter
@Entity
@Table(name = "ai_candidate")
public class AiCandidate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    private Long runId;
    /** REQUIREMENT / CONTEXT / AGGREGATE / USE_CASE / API / TABLE */
    private String kind;
    /** 结构化内容，JSON 字符串 */
    @Column(length = 8000)
    private String payload;
    @Column(length = 1000)
    private String evidence;
    private Double confidence;
    private String status = "PENDING";
    private Instant createdAt = Instant.now();
}
