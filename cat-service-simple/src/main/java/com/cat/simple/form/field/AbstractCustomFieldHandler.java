package com.cat.simple.form.field;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.model.CustomActionContext;
import com.cat.simple.form.field.model.FieldValueType;

import java.util.Map;

/**
 * 自定义组件字段（{@code type = CUSTOM}）抽象基类
 * <p>
 * 所有新增自定义业务组件处理器均继承此类，通过 {@link #customType()} 声明唯一二级类型编码，
 * 并可按需覆写 {@link #handleAction} 接入统一后端动作入口 {@code POST /dynamicForm/custom/action}。
 *
 * @param <P> 自定义组件扩展配置模型
 * @param <V> 自定义组件规范化存储值模型
 */
public abstract class AbstractCustomFieldHandler<P, V> extends AbstractFormFieldHandler<P, V> {

    @Override
    public final DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.CUSTOM;
    }

    @Override
    public abstract String customType();

    @Override
    public final String category() {
        return FieldOperatorConstants.CATEGORY_CUSTOM;
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.CUSTOM_ANY;
    }

    /**
     * 通用自定义组件后端动作 SPI（预留底座，供第三方接口包装查询、远程回调验真等按需覆写）
     *
     * @param action 动作标识
     * @param params 业务入参
     * @param ctx    上下文（所属表单、字段、当前表单值与登录态）
     * @return 动作执行结果
     */
    public Object handleAction(String action, Map<String, Object> params, CustomActionContext ctx) {
        throw new BaseBusinessException("自定义字段 [" + customType() + "] 不支持动作: " + action);
    }

}
