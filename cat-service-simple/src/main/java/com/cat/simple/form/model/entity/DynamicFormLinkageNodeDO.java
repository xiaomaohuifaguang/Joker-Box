package com.cat.simple.form.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cat.simple.form.mapper.handler.JsonValueTypeHandler;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 动态表单联动条件节点持久化对象（映射表 {@code cat_dynamic_form_linkage_node}）
 */
@Data
@Accessors(chain = true)
@TableName(value = "cat_dynamic_form_linkage_node", autoResultMap = true)
public class DynamicFormLinkageNodeDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.ASSIGN_UUID)
    private String id;

    private String ruleId;

    private String formId;

    private String version;

    private String parentId;

    /** 节点类型：AND / OR / CONDITION */
    private String nodeType;

    private String triggerFieldId;

    /** 条件运算符：EQ/NE/GT/LT/GE/LE/IN/NOT_IN/EMPTY/NOT_EMPTY/REGEX */
    private String triggerCondition;

    @TableField(typeHandler = JsonValueTypeHandler.class)
    private Object triggerValue;

    private Integer sortOrder;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
