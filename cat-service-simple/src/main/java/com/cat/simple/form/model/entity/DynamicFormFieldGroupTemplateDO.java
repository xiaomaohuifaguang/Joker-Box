package com.cat.simple.form.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 动态表单字段分组模板持久化对象（映射表 {@code cat_dynamic_form_field__group_template}，保留历史双下划线表名）
 */
@Data
@Accessors(chain = true)
@TableName("cat_dynamic_form_field__group_template")
public class DynamicFormFieldGroupTemplateDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private String title;

    private String description;

    @TableField("fields_template")
    private String fieldsTemplate;

    @TableField("linkage_rules")
    private String linkageRules;

}
