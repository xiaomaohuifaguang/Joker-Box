package com.cat.simple.ai.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 供应商数据对象（严格对应 cat_ai_provider 表字段）
 */
@Data
@TableName("cat_ai_provider")
public class AiProviderDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 供应商名称
     */
    private String name;

    /**
     * 供应商默认 Base URL
     */
    @TableField("base_url")
    private String baseUrl;

}
