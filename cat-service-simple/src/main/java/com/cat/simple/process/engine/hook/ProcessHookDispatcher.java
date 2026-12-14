package com.cat.simple.process.engine.hook;

import com.cat.simple.process.enums.HandleTypeEnum;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.Set;

/**
 * 流程生命周期钩子统一分发器（按 {@code @Order} 排序并按 {@link ProcessLifecycleHook#supports()} 精准过滤）
 */
@Component
@RequiredArgsConstructor
public class ProcessHookDispatcher {

    private final ObjectProvider<ProcessLifecycleHook> hooksProvider;

    public void before(ProcessHookContext context) {
        if (context == null) {
            return;
        }
        hooksProvider.orderedStream()
                .filter(hook -> matches(hook, context.handleType()))
                .forEach(hook -> hook.before(context));
    }

    public void after(ProcessHookContext context) {
        if (context == null) {
            return;
        }
        hooksProvider.orderedStream()
                .filter(hook -> matches(hook, context.handleType()))
                .forEach(hook -> hook.after(context));
    }

    private boolean matches(ProcessLifecycleHook hook, HandleTypeEnum handleType) {
        Set<HandleTypeEnum> supported = hook.supports();
        return CollectionUtils.isEmpty(supported) || (handleType != null && supported.contains(handleType));
    }

}
