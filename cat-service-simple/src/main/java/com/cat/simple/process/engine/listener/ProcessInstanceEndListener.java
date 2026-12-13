package com.cat.simple.process.engine.listener;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 流程实例结束/取消监听器：同步回写业务表 {@code cat_process_instance.process_status}
 * <p>
 * 统一由 {@code FlowableEngineConfigurer} 注册，开启 {@code isFailOnException = true} 以保障引擎与业务表事务强一致。
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProcessInstanceEndListener implements FlowableEventListener {

    private final ProcessInstanceMapper processInstanceMapper;
    private final ProcessGuard guard;

    @Override
    public void onEvent(FlowableEvent event) {
        if (!(event instanceof FlowableEngineEvent engineEvent)) {
            return;
        }
        if (!(engineEvent.getType() instanceof FlowableEngineEventType type)) {
            return;
        }
        ProcessStatusEnum targetStatus = switch (type) {
            case PROCESS_COMPLETED, PROCESS_COMPLETED_WITH_TERMINATE_END_EVENT -> ProcessStatusEnum.COMPLETED;
            case PROCESS_CANCELLED -> ProcessStatusEnum.TERMINATED;
            default -> null;
        };
        if (targetStatus == null) {
            return;
        }
        String flowableInstId = engineEvent.getProcessInstanceId();
        ProcessInstanceDO instance = guard.selectByFlowableId(flowableInstId);
        if (instance == null) {
            return;
        }
        processInstanceMapper.update(Wrappers.<ProcessInstanceDO>lambdaUpdate()
                .eq(ProcessInstanceDO::getId, instance.getId())
                .set(ProcessInstanceDO::getProcessStatus, targetStatus.getStatus())
                .set(ProcessInstanceDO::getUpdateTime, LocalDateTime.now()));
        log.info("流程实例 {} 结束, event={}, status={}", flowableInstId, type, targetStatus);
    }

    @Override
    public boolean isFailOnException() {
        return true;
    }

    @Override
    public boolean isFireOnTransactionLifecycleEvent() {
        return false;
    }

    @Override
    public String getOnTransaction() {
        return null;
    }

}
