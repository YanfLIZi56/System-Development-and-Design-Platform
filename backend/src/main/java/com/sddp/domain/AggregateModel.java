package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 聚合/实体/值对象。聚合根默认推导为 ILF。 */
@Getter
@Setter
@Entity
@Table(name = "aggregate_model")
public class AggregateModel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    private Long contextId;
    private String name;
    /** AGGREGATE 聚合根 / ENTITY 实体 / VO 值对象 / EXTERNAL 外部系统数据 */
    private String kind = "AGGREGATE";
    @Column(length = 2000)
    private String description;
    /** 不变量，每行一条 */
    @Column(length = 2000)
    private String invariants;
    /** 记录类型数 RET，默认 1；有子类型时由人调整 */
    private Integer ret = 1;
    /** 是否外部系统只读数据 → EIF */
    private Boolean external = false;
    /** true 则计入 FPA；VO 与技术表默认不计 */
    private Boolean countable = true;
    /** 复用档：new / mod / reuse */
    private String reuse = "new";
    /** 物理表名，留空则自动推导 */
    private String tableName;
    private Integer seq = 0;
}
