package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 质量门禁问题项，重算时整体刷新。 */
@Getter
@Setter
@Entity
@Table(name = "guardrail_issue")
public class GuardrailIssue {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    /** ERROR / WARN / INFO */
    private String severity = "WARN";
    private String ruleCode;
    private String targetType;
    private Long targetId;
    private String targetName;
    private String title;
    @Column(length = 2000)
    private String message;
    @Column(length = 1000)
    private String suggestion;
}
