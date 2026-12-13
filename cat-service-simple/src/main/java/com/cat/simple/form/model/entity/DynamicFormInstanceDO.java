package com.cat.simple.form.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cat.simple.form.mapper.handler.FormDataMapTypeHandler;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 动态表单实例持久化对象（映射表 {@code cat_dynamic_form_instance}）
 */
@Data
@Accessors(chain = true)
@TableName(value = "cat_dynamic_form_instance", autoResultMap = true)
public class DynamicFormInstanceDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.ASSIGN_UUID)
    private String id;

    private String formId;

    private String version;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableField(typeHandler = FormDataMapTypeHandler.class)
    private Map<String, Object> formData;

    /**
     * 安全合并提交数据到当前实例 JSON Map
     */
    public void mergeFormData(Map<String, Object> incoming) {
        if (this.formData == null) {
            this.formData = new LinkedHashMap<>();
        }
        if (incoming != null) {
            this.formData.putAll(incoming);
        }
    }

}
