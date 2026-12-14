package com.cat.simple.process.engine.action;

import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.model.dto.ProcessTaskActionDTO;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 任务办理类动作统一模板基类
 * <p>
 * 收口所有任务动作（认领 / 通过 / 拒绝 / 驳回 / 后续扩展转办、委派、加签等）的公共 5 步骨架：
 * 权限与实例上下文绑定 → 前置钩子 → 子类核心执行 → 操作记录落库 → 后置钩子。
 * </p>
 *
 * @param <P> 继承自 {@link ProcessTaskActionDTO} 的具体动作入参
 */
public abstract class AbstractTaskActionHandler<P extends ProcessTaskActionDTO>
        implements ProcessActionHandler<P, Void> {

    protected final ProcessGuard guard;
    protected final HandleInfoRecorder recorder;
    protected final ProcessHookDispatcher hookDispatcher;

    protected AbstractTaskActionHandler(ProcessGuard guard,
                                        HandleInfoRecorder recorder,
                                        ProcessHookDispatcher hookDispatcher) {
        this.guard = guard;
        this.recorder = recorder;
        this.hookDispatcher = hookDispatcher;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Void execute(P request, String operatorUserId) {
        TaskExecutionContext ctx = resolveContext(request, operatorUserId);
        ProcessHookContext hookCtx = new ProcessHookContext(
                handleType(), ctx.instance(), ctx.task().getId(), operatorUserId, request.getRemark(), request);

        hookDispatcher.before(hookCtx);
        Map<String, Object> extra = doExecute(ctx, request, operatorUserId);
        recorder.recordTaskHandle(
                ctx.instance(), ctx.task(), ctx.round(), operatorUserId, handleType(), request.getRemark(), extra);
        hookDispatcher.after(hookCtx);
        return null;
    }

    /**
     * 解析并校验当前任务的权限与所属实例上下文（默认校验当前用户为任务办理人；认领等特殊动作可覆写）
     */
    protected TaskExecutionContext resolveContext(P request, String operatorUserId) {
        return guard.resolveAssigneeTaskContext(request.getTaskId(), operatorUserId);
    }

    /**
     * 子类仅实现当前动作独有的核心流转逻辑，可选返回需序列化落入 {@code extra} 的扩展字段映射
     */
    protected abstract Map<String, Object> doExecute(TaskExecutionContext ctx, P request, String operatorUserId);

}
