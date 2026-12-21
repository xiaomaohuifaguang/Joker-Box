package com.cat.simple.form.exception;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;

import java.io.Serial;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 动态表单提交数据字段级结构化校验异常
 * <p>
 * 继承 {@link BaseBusinessException} 以兼容既有调用与单测，
 * 并携带按表单字段顺序排列的 {@code fieldId -> 错误信息} 映射，供前端精确标红对应字段。
 */
public class FormValidationException extends BaseBusinessException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Map<String, String> fieldErrors;

    public FormValidationException(Map<String, String> fieldErrors) {
        super(HttpResultStatus.BAD_REQUEST.code(), buildSummaryMessage(fieldErrors));
        this.fieldErrors = fieldErrors == null || fieldErrors.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
    }

    /**
     * 获取按字段定义顺序排列的字段级错误映射（{@code fieldId -> 错误文案}）
     */
    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }

    private static String buildSummaryMessage(Map<String, String> errors) {
        if (errors == null || errors.isEmpty()) {
            return HttpResultStatus.BAD_REQUEST.msg();
        }
        String first = errors.values().iterator().next();
        if (errors.size() == 1) {
            return first;
        }
        return first + "（共 " + errors.size() + " 处校验未通过）";
    }

}
