package com.cat.simple.gandashi.model.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 干大事主贴 OpenSearch 文档与 RocketMQ 向量化消息结构（逻辑索引 {@code gan_da_shi}）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class GanDaShiPostDocument implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer id;

    private String title;

    private String content;

    private String text;

    private String digest;

    private String deleted;

    private String createBy;

    private String createUsername;

    private String createByName;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;

    private Integer viewCount;

    /**
     * 正文纯文本向量（1024 维，由 RocketMQ 消费端异步补全）
     */
    private List<Float> textEmbeddings;

}
