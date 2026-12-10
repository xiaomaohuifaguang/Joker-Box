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
 * AI 系统级提示词数据对象（严格对应 cat_ai_system_prompt 表字段）
 */
@Data
@TableName("cat_ai_system_prompt")
public class AiSystemPromptDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Integer id;

    /**
     * 提示词描述
     */
    private String description;

    /**
     * 提示词正文
     */
    private String prompt;

    /**
     * 创建人用户 ID（字符串形式，兼容历史库字段）
     */
    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
