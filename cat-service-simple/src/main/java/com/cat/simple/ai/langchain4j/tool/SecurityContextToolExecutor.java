package com.cat.simple.ai.langchain4j.tool;

import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.ai.constant.AiConstants;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.service.tool.AiServiceTool;
import dev.langchain4j.service.tool.ToolExecutionResult;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import dev.langchain4j.service.tool.ToolService;
import org.slf4j.MDC;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * LangChain4j {@link ToolExecutor} 安全上下文与链路追踪透传装饰器。
 * <p>
 * 在异步/独立线程执行工具前，从 {@link InvocationParameters} 提取 {@link LoginUser} 与 {@code traceId}，
 * 写入当前线程的 Spring Security {@code SecurityContextHolder} 与 SLF4J {@code MDC}，并在 {@code finally} 中严格恢复或清理，
 * 确保业务工具与下游 Service 可直接使用 {@link SecurityUtils} 获取当前登录用户且绝不串号。
 */
public final class SecurityContextToolExecutor implements ToolExecutor {

    private final ToolExecutor delegate;

    private SecurityContextToolExecutor(ToolExecutor delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate ToolExecutor 不能为空");
    }

    /**
     * 包装单个 {@link ToolExecutor}（幂等：已包装则原样返回）
     */
    public static ToolExecutor wrap(ToolExecutor delegate) {
        if (delegate == null || delegate instanceof SecurityContextToolExecutor) {
            return delegate;
        }
        return new SecurityContextToolExecutor(delegate);
    }

    /**
     * 扫描工具 Bean 上的 {@code @Tool} 方法并统一包装执行器
     */
    public static List<AiServiceTool> wrapBeanTools(Object toolBean) {
        if (toolBean == null) {
            return List.of();
        }
        return ToolService.findTools(toolBean).stream()
                .map(SecurityContextToolExecutor::wrapTool)
                .toList();
    }

    /**
     * 包装 {@link ToolProvider}，确保其动态返回的全部工具执行器均自动透传安全上下文与 {@code traceId}
     */
    public static ToolProvider wrapToolProvider(ToolProvider delegate) {
        if (delegate == null) {
            return null;
        }
        return new ToolProvider() {
            @Override
            public ToolProviderResult provideTools(ToolProviderRequest request) {
                ToolProviderResult result = delegate.provideTools(request);
                if (result == null) {
                    return null;
                }
                List<AiServiceTool> wrapped = result.aiServiceTools().stream()
                        .map(SecurityContextToolExecutor::wrapTool)
                        .toList();
                return ToolProviderResult.builder()
                        .addAll(wrapped)
                        .immediateReturnToolNames(result.immediateReturnToolNames())
                        .build();
            }

            @Override
            public boolean isDynamic() {
                return delegate.isDynamic();
            }
        };
    }

    private static AiServiceTool wrapTool(AiServiceTool tool) {
        return tool.toBuilder()
                .toolExecutor(wrap(tool.toolExecutor()))
                .build();
    }

    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        return delegate.execute(request, memoryId);
    }

    @Override
    public ToolExecutionResult executeWithContext(ToolExecutionRequest request, InvocationContext context) {
        return executeInContext(context, () -> delegate.executeWithContext(request, context));
    }

    @Override
    public CompletableFuture<ToolExecutionResult> executeAsync(ToolExecutionRequest request, InvocationContext context) {
        return executeInContext(context, () -> delegate.executeAsync(request, context));
    }

    private <T> T executeInContext(InvocationContext context, Supplier<T> action) {
        InvocationParameters params = context == null ? null : context.invocationParameters();
        LoginUser loginUser = (params != null && params.get(AiConstants.INVOCATION_PARAM_LOGIN_USER) instanceof LoginUser lu)
                ? lu
                : null;
        String traceId = (params != null && params.get(AiConstants.INVOCATION_PARAM_TRACE_ID) instanceof String tid
                && StringUtils.hasText(tid))
                ? tid
                : null;

        String previousTraceId = MDC.get(TraceIdFilter.MDC_KEY);
        if (traceId != null) {
            MDC.put(TraceIdFilter.MDC_KEY, traceId);
        }
        try {
            // 无条件绑定（含 null 清空态），防止未传 loginUser 时误继承线程池残留身份
            return SecurityUtils.runWithLoginUser(loginUser, action);
        } finally {
            if (traceId != null) {
                if (previousTraceId != null) {
                    MDC.put(TraceIdFilter.MDC_KEY, previousTraceId);
                } else {
                    MDC.remove(TraceIdFilter.MDC_KEY);
                }
            }
        }
    }

}
