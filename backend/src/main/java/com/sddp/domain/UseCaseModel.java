package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 用例：FPA 的事务计数单位。类与接口只是证据，不是计数单位。 */
@Getter
@Setter
@Entity
@Table(name = "use_case_model")
public class UseCaseModel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    private Long aggregateId;
    private String code;
    private String name;
    /** COMMAND 写操作 / QUERY 查询 / REPORT 加工输出 */
    private String kind = "COMMAND";
    /** CREATE/UPDATE/DELETE/APPROVE/IMPORT/EXPORT/QUERY/STAT */
    private String action = "CREATE";
    @Column(length = 1000)
    private String description;
    /** 触发者角色 */
    private String actors;
    /** 输出/输入元素（DET 来源），逗号分隔 */
    @Column(length = 2000)
    private String elements;
    /** 该用例引用的其他聚合 ID（逗号分隔），用于计算 FTR */
    private String refAggregates;
    /** 依据用例推导出的事务类型：EI/EQ/EO */
    private String fpType = "EI";
    private String reuse = "new";
    private Boolean countable = true;
    private Integer seq = 0;
}
