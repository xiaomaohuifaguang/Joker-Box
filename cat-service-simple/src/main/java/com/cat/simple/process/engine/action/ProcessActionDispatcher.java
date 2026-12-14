package com.cat.simple.process.engine.action;

import com.cat.common.exception.BaseBusinessException;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程动作统一路由分发器（启动期按 DTO 类型自动注册所有 {@link ProcessActionHandler} Bean）
 * <p>
 * 新增流程动作时仅需新增独立 DTO 子类与对应的 Handler Bean，本类无需任何修改。
 * </p>
 */
@Component
public class ProcessActionDispatcher {

    private final Map<Class<?>, ProcessActionHandler<?, ?>> handlerRegistry;

    public ProcessActionDispatcher(List<ProcessActionHandler<?, ?>> handlers) {
        Map<Class<?>, ProcessActionHandler<?, ?>> map = new HashMap<>();
        if (handlers != null) {
            for (ProcessActionHandler<?, ?> handler : handlers) {
                ProcessActionHandler<?, ?> existing = map.put(handler.requestType(), handler);
                if (existing != null) {
                    throw new IllegalStateException(
                            "重复注册流程动作处理器: requestType=" + handler.requestType().getName());
                }
            }
        }
        this.handlerRegistry = Map.copyOf(map);
    }

    /**
     * 按请求 DTO 类型精准路由并执行对应处理器
     */
    @SuppressWarnings("unchecked")
    public <P, R> R dispatch(P request, String operatorUserId) {
        if (request == null) {
            throw new BaseBusinessException("流程操作请求不能为空");
        }
        ProcessActionHandler<P, R> handler = (ProcessActionHandler<P, R>) handlerRegistry.get(request.getClass());
        if (handler == null) {
            throw new BaseBusinessException("未找到对应的流程动作处理器: " + request.getClass().getSimpleName());
        }
        return handler.execute(request, operatorUserId);
    }

}
