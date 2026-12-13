package com.cat.simple.form.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 动态表单实例分页只读投影（联表 {@code cat_dynamic_form} 带出表单名称，非持久化表实体）
 */
@Data
@Accessors(chain = true)
public class DynamicFormInstanceDetail implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String id;

    private String formId;

    private String formName;

    private String version;

    private String createBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private Map<String, Object> formData;

}
