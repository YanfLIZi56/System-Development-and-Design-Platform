package com.sddp.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 接口契约：由用例推导，可直接导出 OpenAPI。 */
@Getter
@Setter
@Entity
@Table(name = "api_endpoint")
public class ApiEndpoint {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    private Long useCaseId;
    private Long aggregateId;
    private String method = "POST";
    private String path;
    private String summary;
    /** 请求/响应 DTO 名称 */
    private String requestDto;
    private String responseDto;
    /** 关键字段，逗号分隔，用于联调说明 */
    @Column(length = 2000)
    private String fields;
    private String permission;
    private Boolean idempotent = false;
    @Column(length = 1000)
    private String notes;
    private Integer seq = 0;
}
