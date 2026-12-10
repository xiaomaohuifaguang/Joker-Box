package com.cat.simple.ai.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 模型渠道数据对象（严格对应 cat_ai_channel 表字段）
 */
@Data
@TableName("cat_ai_channel")
public class AiChannelDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 渠道名称
     */
    private String name;

    /**
     * 关联供应商 ID（为空表示自定义渠道）
     */
    @TableField("provider_id")
    private Integer providerId;

    /**
     * 自定义 Base URL
     */
    @TableField("base_url")
    private String baseUrl;

    /**
     * 加密存储的 API Key（敏感字段，严禁原样返回前端）
     */
    @TableField("api_key")
    private String apiKey;

}
