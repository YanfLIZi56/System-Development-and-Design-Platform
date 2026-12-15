package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 字段定义。既用于领域模型（业务字段），也用于数据库表（DDL）。 */
@Getter
@Setter
@Entity
@Table(name = "field_def")
public class FieldDef {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** AGGREGATE 或 TABLE */
    private String ownerType;
    private Long ownerId;
    private String name;
    private String columnName;
    private String dataType = "VARCHAR(64)";
    private Boolean required = false;
    private Boolean primaryKey = false;
    private Boolean foreignKey = false;
    /** 业务含义，用于客户视图展示 */
    private String meaning;
    /** 是否计入 DET：技术字段（created_at 等）默认 false */
    private Boolean countable = true;
    private Integer seq = 0;
}
