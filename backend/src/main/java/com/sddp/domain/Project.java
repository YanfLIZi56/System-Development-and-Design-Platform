package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** 估算/设计项目。系统的聚合根，所有产物都挂在项目下。 */
@Getter
@Setter
@Entity
@Table(name = "project")
public class Project {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private String client;
    private String version = "V1.0";
    @Column(length = 2000)
    private String description;
    @Column(length = 2000)
    private String scope;
    @Column(length = 2000)
    private String outOfScope;
    /** 设计轨道：FULL_DDD（核心域）/ CRUD（支撑域） */
    private String defaultTrack = "FULL_DDD";

    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void touch() { this.updatedAt = Instant.now(); }
}
