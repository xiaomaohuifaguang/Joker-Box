package com.cat.simple.ai.model.entity;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 渠道联合供应商查询内部投影（含密态 apiKey，仅供 Service 内部流转，禁止直接返回 Controller）
 */
@Data
public class AiChannelDetail implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer id;
    private String name;
    private Integer providerId;
    private String baseUrl;
    private String apiKey;
    private Boolean isCustom;
    private String providerName;
    private String providerBaseUrl;

}
