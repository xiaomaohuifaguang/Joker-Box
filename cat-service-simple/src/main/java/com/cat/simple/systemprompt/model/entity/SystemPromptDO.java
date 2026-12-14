package com.cat.simple.systemprompt.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 系统提示表数据对象（严格对应 cat_system_prompt 表字段）
 */
@Data
@Accessors(chain = true)
@TableName("cat_system_prompt")
public class SystemPromptDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 系统提示 ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 系统提示内容
     */
    private String prompt;

    /**
     * 逻辑删除（0-正常，1-已删除）
     */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    /**
     * 创建人 ID（原表为 varchar）
     */
    private String createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 截止生效时间
     */
    private LocalDateTime deadTime;

}
