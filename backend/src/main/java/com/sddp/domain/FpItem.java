package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 功能点估算项：由聚合/用例推导出的快照，重算时整体刷新。 */
@Getter
@Setter
@Entity
@Table(name = "fp_item")
public class FpItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    /** AGGREGATE 数据功能 / USE_CASE 事务功能 */
    private String sourceType;
    private Long sourceId;
    private String name;
    private String module;
    /** ILF / EIF / EI / EO / EQ */
    private String fpType;
    private Integer det = 0;
    private Integer ret = 0;
    private Integer ftr = 0;
    /** 低 / 中 / 高 */
    private String complexity = "低";
    private Integer weight = 0;
    private Double ruf = 1.0;
    private Double fpAdj = 0.0;
    /** 推导依据，评审时可展开 */
    @Column(length = 1000)
    private String basis;
    /** 引用证据：表名、接口路径等 */
    @Column(length = 1000)
    private String evidence;
    private Integer seq = 0;
}
