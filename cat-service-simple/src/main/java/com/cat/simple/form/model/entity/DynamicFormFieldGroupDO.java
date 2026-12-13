package com.cat.simple.form.model.entity;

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
 * 动态表单字段分组持久化对象（映射表 {@code cat_dynamic_form_field_group}）
 */
@Data
@Accessors(chain = true)
@TableName("cat_dynamic_form_field_group")
public class DynamicFormFieldGroupDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.ASSIGN_UUID)
    private String id;

    private String formId;

    private String version;

    private String name;

    private String description;

    private Integer sort;

    /** 默认折叠：0 展开、1 折叠 */
    private String collapsed;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
