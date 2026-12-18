package com.cat.simple.form.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.mapper.handler.DynamicValueTypeHandler;
import com.cat.simple.form.mapper.handler.FormOptionListTypeHandler;
import com.cat.simple.form.mapper.handler.FormOptionSourceTypeHandler;
import com.cat.simple.form.mapper.handler.FormTableColumnListTypeHandler;
import com.cat.simple.form.mapper.handler.JsonValueTypeHandler;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 动态表单字段定义持久化对象（映射表 {@code cat_dynamic_form_field}）
 */
@Data
@Accessors(chain = true)
@TableName(value = "cat_dynamic_form_field", autoResultMap = true)
public class DynamicFormFieldDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.ASSIGN_UUID)
    private String id;

    private String fieldId;

    private String formId;

    private String groupId;

    private String version;

    private String title;

    private DynamicFormFieldType type;

    /** 自定义字段二级类型编码（仅 type=CUSTOM 时有效） */
    private String customType;

    /** 必填标识：1 必填、0 选填 */
    private String required;

    @TableField(typeHandler = DynamicValueTypeHandler.class)
    private Object defaultValue;

    private String placeholder;

    @TableField(typeHandler = FormOptionListTypeHandler.class)
    private List<DynamicFormOption> options = new ArrayList<>();

    @TableField(typeHandler = FormOptionSourceTypeHandler.class)
    private DynamicFormOptionSource optionSource;

    private Integer minLength;

    private Integer maxLength;

    private Integer min;

    private Integer max;

    private String pattern;

    private String patternTips;

    private Integer span = 24;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    private Integer sort;

    @TableField(typeHandler = FormTableColumnListTypeHandler.class)
    private List<DynamicFormTableColumn> columns;

    @TableField(typeHandler = JsonValueTypeHandler.class)
    private Object props;

    private Boolean visible;

}
