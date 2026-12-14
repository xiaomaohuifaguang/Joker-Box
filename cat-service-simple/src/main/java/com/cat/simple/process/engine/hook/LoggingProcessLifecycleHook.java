package com.cat.simple.process.engine.hook;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * {@link ProcessLifecycleHook} 示例实现（全局生命周期调试日志钩子）
 * <p>
 * 扩展指引：
 * <ul>
 *   <li>全局监听：如本类不覆写 {@link #supports()}，自动监听当前及未来所有流程动作；</li>
 *   <li>按动作监听：覆写 {@code supports()} 返回如 {@code Set.of(HandleTypeEnum.PASS, HandleTypeEnum.REJECT)} 即可；</li>
 *   <li>多钩子排序：通过 {@link Order} 数值控制先后顺序（数值越小越先执行）；</li>
 *   <li>外部副作用：发邮件、发 MQ、外部 HTTP 调用请放在 {@code after()} 的 {@code TransactionUtils.afterCommit(...)} 中。</li>
 * </ul>
 * </p>
 */
@Slf4j
@Component
@Order(100)
public class LoggingProcessLifecycleHook implements ProcessLifecycleHook {

    @Override
    public void before(ProcessHookContext ctx) {
        log.debug("[ProcessHook] before {}: bizInstanceId={}, taskId={}, operator={}, remark={}",
                ctx.handleType(),
                ctx.instance() == null ? null : ctx.instance().getId(),
                ctx.taskId(),
                ctx.operatorUserId(),
                ctx.remark());
    }

    @Override
    public void after(ProcessHookContext ctx) {
        log.debug("[ProcessHook] after {}: bizInstanceId={}, code={}, taskId={}, operator={}",
                ctx.handleType(),
                ctx.instance() == null ? null : ctx.instance().getId(),
                ctx.instance() == null ? null : ctx.instance().getCode(),
                ctx.taskId(),
                ctx.operatorUserId());
    }

}
