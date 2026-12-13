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
 * 动态表单字段模板持久化对象（映射表 {@code cat_dynamic_form_field_template}）
 */
@Data
@Accessors(chain = true)
@TableName("cat_dynamic_form_field_template")
public class DynamicFormFieldTemplateDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private String title;

    private String description;

    @TableField("field_template")
    private String fieldTemplate;

}
