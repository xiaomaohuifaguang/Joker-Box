package com.cat.simple.process.engine.recorder;

import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.handler.ProcessJsonCodec;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Map;

/**
 * 流程处理记录统一落库器（所有节点操作共用单一写入入口，JSON 扩展字段使用 Jackson 序列化）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HandleInfoRecorder {

    private final ProcessHandleInfoMapper processHandleInfoMapper;
    private final ProcessDefinitionMapper processDefinitionMapper;
    private final FlowableFacade flowableFacade;

    /**
     * 记录流程发起申请动作
     */
    public void recordApply(ProcessInstanceDO instance, String userId) {
        ProcessDefinitionDO definition = processDefinitionMapper.selectById(instance.getProcessDefinitionId());
        String startNodeId = null;
        String startNodeName = HandleTypeEnum.APPLY.getName();
        if (definition != null) {
            StartEvent startEvent = flowableFacade.getStartEvent(
                    definition.getProcessKey(), instance.getProcessDefinitionVersion());
            startNodeId = startEvent.getId();
            if (StringUtils.hasText(startEvent.getName())) {
                startNodeName = startEvent.getName();
            }
        }
        insert(new ProcessHandleInfoDO()
                .setProcessInstanceId(instance.getId())
                .setHandleUser(userId)
                .setHandleType(HandleTypeEnum.APPLY.getCode())
                .setRemark(HandleTypeEnum.APPLY.getName())
                .setTaskName(startNodeName)
                .setTaskDefinitionKey(startNodeId)
                .setRound(1)
                .setHandleTime(LocalDateTime.now()));
    }

    /**
     * 统一记录任务级操作（认领 / 通过 / 自动通过 / 拒绝 / 驳回等）
     */
    public void recordTaskHandle(ProcessInstanceDO instance,
                                 Task task,
                                 Integer round,
                                 String operatorUserId,
                                 HandleTypeEnum handleType,
                                 String remark,
                                 Map<String, Object> extraMap) {
        Integer resolvedRound = resolveRound(instance.getId(), task, round);
        String finalRemark = StringUtils.hasText(remark) ? remark : handleType.getName();
        String extraJson = serializeExtra(extraMap);
        insert(new ProcessHandleInfoDO()
                .setProcessInstanceId(instance.getId())
                .setTaskId(task.getId())
                .setTaskName(task.getName())
                .setTaskDefinitionKey(task.getTaskDefinitionKey())
                .setHandleUser(operatorUserId)
                .setHandleType(handleType.getCode())
                .setRemark(finalRemark)
                .setRound(resolvedRound)
                .setExtra(extraJson)
                .setHandleTime(LocalDateTime.now()));
    }

    /**
     * 记录非任务节点的抄送操作（自动抄送节点 {@code ccNode} 或发起阶段 {@code startEvent} 手动抄送）
     */
    public void recordNodeCopy(Integer processInstanceId,
                               String nodeId,
                               String nodeName,
                               Integer round,
                               String operatorUserId,
                               String remark,
                               Map<String, Object> extraMap) {
        String finalRemark = StringUtils.hasText(remark) ? remark.trim() : HandleTypeEnum.COPY.getName();
        insert(new ProcessHandleInfoDO()
                .setProcessInstanceId(processInstanceId)
                .setTaskName(nodeName)
                .setTaskDefinitionKey(nodeId)
                .setHandleUser(operatorUserId)
                .setHandleType(HandleTypeEnum.COPY.getCode())
                .setRemark(finalRemark)
                .setRound(round)
                .setExtra(serializeExtra(extraMap))
                .setHandleTime(LocalDateTime.now()));
    }

    /**
     * 计算任务归属轮次：优先采用引擎轮次变量，否则基于历史最大轮次与任务创建时间推算
     */
    public Integer resolveRound(Integer processInstanceId, Task task, Integer engineRound) {
        if (engineRound != null && engineRound > 0) {
            return engineRound;
        }
        String taskDefKey = task.getTaskDefinitionKey();
        Integer max = processHandleInfoMapper.selectMaxRound(processInstanceId, taskDefKey);
        if (max == null) {
            return 1;
        }
        LocalDateTime latest = processHandleInfoMapper.selectLatestHandleTime(processInstanceId, taskDefKey, max);
        Date createTime = task.getCreateTime();
        if (latest == null || createTime == null) {
            return max;
        }
        LocalDateTime taskCreate = createTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        return taskCreate.isAfter(latest) ? max + 1 : max;
    }

    private String serializeExtra(Map<String, Object> extraMap) {
        if (extraMap == null || extraMap.isEmpty()) {
            return null;
        }
        try {
            return ProcessJsonCodec.MAPPER.writeValueAsString(extraMap);
        } catch (Exception e) {
            log.warn("序列化处理记录 extra 失败", e);
            return null;
        }
    }

    private void insert(ProcessHandleInfoDO record) {
        if (record.getHandleTime() == null) {
            record.setHandleTime(LocalDateTime.now());
        }
        if (record.getRound() == null || record.getRound() < 1) {
            record.setRound(1);
        }
        processHandleInfoMapper.insert(record);
    }

}
