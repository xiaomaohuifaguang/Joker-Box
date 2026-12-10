package com.cat.simple.ai.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 模型数据对象（严格对应 cat_ai_model 表字段）
 */
@Data
@TableName("cat_ai_model")
public class AiModelDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;

    /**
     * 模型展示名称
     */
    private String name;

    /**
     * 底层模型标识（例如 gpt-4o、bge-m3）
     */
    private String model;

    /**
     * 所属渠道 ID（为空表示独立自定义模型）
     */
    private Integer channelId;

    /**
     * 模型类型（CHAT / EMBEDDING）
     */
    private String type;

    /**
     * 向量维度（EMBEDDING 模型使用）
     */
    private Integer dimension;

    /**
     * 模型级覆盖 Base URL
     */
    private String baseUrl;

    /**
     * 是否支持视觉/图像理解
     */
    private Boolean vision;

    /**
     * 自定义 completions 请求路径
     */
    private String completionsPath;

    /**
     * 自定义 embeddings 请求路径
     */
    private String embeddingsPath;

    /**
     * 模型级加密 API Key（敏感字段，严禁原样返回前端）
     */
    private String apiKey;

    /**
     * 模型描述
     */
    private String description;

    /**
     * 创建人用户 ID（字符串形式，兼容历史库字段）
     */
    private String userId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

}
