package com.cat.simple.ai.model.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * QA 问答向量化消息与 OpenSearch 文档结构（逻辑索引 {@code qa}）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class QaVectorMessage implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * QA 文档主键（UUID）
     */
    private String id;

    /**
     * 会话唯一标识（UUID）
     */
    private String sessionId;

    /**
     * 提问消息唯一标识
     */
    private String questionMessageId;

    /**
     * 提问文本
     */
    private String question;

    /**
     * 提问向量（1024 维，由消费端补全）
     */
    private List<Float> questionEmbeddings;

    /**
     * 回答消息唯一标识
     */
    private String answerMessageId;

    /**
     * 回答文本
     */
    private String answer;

    /**
     * 回答向量（1024 维，由消费端补全）
     */
    private List<Float> answerEmbeddings;

    /**
     * 提问人用户 ID
     */
    private String createBy;

    /**
     * 创建时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;

}
