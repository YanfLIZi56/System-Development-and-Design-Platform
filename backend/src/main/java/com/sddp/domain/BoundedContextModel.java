package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 限界上下文：业务边界，对应客户视图里的「模块」。 */
@Getter
@Setter
@Entity
@Table(name = "bounded_context")
public class BoundedContextModel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    private String name;
    @Column(length = 1000)
    private String description;
    /** CORE 核心域 / SUPPORTING 支撑域 / GENERIC 通用域 */
    private String type = "SUPPORTING";
    /** FULL_DDD 完整建模 / CRUD 精简模板 */
    private String track = "FULL_DDD";
    /** 该上下文主要服务的使用者/角色，客户视图用来分组 */
    private String actors;
    private Integer seq = 0;
}
