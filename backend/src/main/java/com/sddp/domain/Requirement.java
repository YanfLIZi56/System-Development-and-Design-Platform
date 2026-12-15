package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 需求条目：单一真源。ID/编码一路贯穿到功能点，保证可追溯。 */
@Getter
@Setter
@Entity
@Table(name = "requirement")
public class Requirement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    /** REQ-001 */
    private String code;
    private String title;
    @Column(length = 4000)
    private String detail;
    private String module;
    /** CLIENT 甲方口径 / PRESALE 售前 / PRD 产品文档 / MANUAL 人工录入 */
    private String source = "MANUAL";
    private String priority = "P1";
    /** CANDIDATE 待确认 / CONFIRMED 已确认 / REJECTED 已剔除 */
    private String status = "CONFIRMED";
    /** AI 判定依据，例如「命中动词：登记/审核」 */
    @Column(length = 1000)
    private String evidence;
    private Double confidence;
    /** 三源冲突：与哪条需求冲突 */
    private Long conflictWith;
    @Column(length = 500)
    private String conflictNote;
    private Long contextId;
    private Integer seq = 0;
}
