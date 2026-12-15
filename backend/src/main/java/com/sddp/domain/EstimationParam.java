package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 每个项目一套估算参数与 GSC 评分，改完即重算。 */
@Getter
@Setter
@Entity
@Table(name = "estimation_param")
public class EstimationParam {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    private Double productivity = 8.0;
    private Double hoursPerDay = 8.0;
    private Double daysPerMonth = 21.75;
    private Double rate = 1500.0;
    private Double buffer = 0.15;
    private Double rufNew = 1.0;
    private Double rufMod = 0.6;
    private Double rufReuse = 0.2;
    /** 14 项 GSC，逗号分隔，0/1/2/3/4/5 */
    @Column(length = 200)
    private String gsc = "0,0,0,0,0,0,0,0,0,0,0,0,0,0";
    private String currency = "CNY";
}
