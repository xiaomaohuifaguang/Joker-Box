package com.cat.simple.process.delegate;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * 示例服务任务委托 Bean（流程设计器 ServiceTask 委托表达式 {@code ${delegateDemoService}}）
 */
@Slf4j
@Component("delegateDemoService")
public class DemoServiceTask implements JavaDelegate {

    @Override
    public void execute(DelegateExecution execution) {
        log.info("执行示例服务任务: processInstanceId={}, activityId={}",
                execution.getProcessInstanceId(), execution.getCurrentActivityId());
    }

}
