package com.cat.simple.process.engine.gateway;

import com.cat.simple.process.enums.NodeFieldCategoryEnum;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 网关条件取值解析器：按 {@link NodeFieldCategoryEnum} 分发到不同变量源
 * <p>
 * 后续扩展办理人部门、角色、上节点办理人等流程变量时，在此补充解析分支即可，零侵入条件树与运算符。
 * </p>
 */
@Component
public class ConditionValueResolver {

    public Object resolve(NodeFieldCategoryEnum category, String fieldKey, ConditionValueContext context) {
        if (category == null || !StringUtils.hasText(fieldKey) || context == null) {
            return null;
        }
        return switch (category) {
            case FORM_FIELD -> resolveFormFieldValue(fieldKey, context);
            case PROCESS_VARIABLE -> context.processVariables().get(fieldKey);
        };
    }

    /**
     * 解析表单字段值：兼容直接键 {@code fieldId} 与复合字段子维度路径 {@code fieldId.subKey}
     */
    private Object resolveFormFieldValue(String fieldKey, ConditionValueContext context) {
        if (context.globalFormValues().containsKey(fieldKey)) {
            return context.globalFormValues().get(fieldKey);
        }
        int dotIdx = fieldKey.indexOf('.');
        if (dotIdx > 0) {
            String rootFieldId = fieldKey.substring(0, dotIdx);
            return context.globalFormValues().get(rootFieldId);
        }
        return null;
    }

}
