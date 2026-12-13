package com.cat.simple.process.engine.bpmn;

import com.cat.common.exception.BaseBusinessException;
import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.common.engine.api.io.InputStreamProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * BPMN 2.0 拓扑与结构合法性校验器
 * <p>
 * 支持直接校验内存中的 {@link BpmnModel}（避免部署期多余的 XML 往返解析）或校验 XML 字符串。
 * </p>
 */
@Component
public class BpmnValidator {

    /**
     * 解析并校验 BPMN 2.0 XML 字符串，不合规抛出 {@link BaseBusinessException}
     */
    public BpmnModel validateXml(String bpmnXml) {
        if (!StringUtils.hasText(bpmnXml)) {
            throw new BaseBusinessException("BPMN XML 内容不能为空");
        }
        BpmnModel bpmnModel;
        try {
            InputStreamProvider provider = () -> new ByteArrayInputStream(bpmnXml.getBytes(StandardCharsets.UTF_8));
            bpmnModel = new BpmnXMLConverter().convertToBpmnModel(provider, true, true);
        } catch (Exception e) {
            throw new BaseBusinessException("BPMN XML 格式错误: " + e.getMessage());
        }
        validate(bpmnModel);
        return bpmnModel;
    }

    /**
     * 直接校验 {@link BpmnModel} 拓扑合规性，不合规抛出 {@link BaseBusinessException}
     */
    public void validate(BpmnModel model) {
        if (model == null || model.getMainProcess() == null) {
            throw new BaseBusinessException("BPMN 流程定义不能为空");
        }
        Process process = model.getMainProcess();
        if (!StringUtils.hasText(process.getId())) {
            throw new BaseBusinessException("流程定义 ID 不能为空");
        }

        List<FlowElement> flowElements = new ArrayList<>(process.getFlowElements());
        List<StartEvent> startEvents = flowElements.stream()
                .filter(StartEvent.class::isInstance)
                .map(StartEvent.class::cast)
                .toList();
        List<EndEvent> endEvents = flowElements.stream()
                .filter(EndEvent.class::isInstance)
                .map(EndEvent.class::cast)
                .toList();

        if (startEvents.isEmpty()) {
            throw new BaseBusinessException("流程必须包含至少一个开始事件");
        }
        if (endEvents.isEmpty()) {
            throw new BaseBusinessException("流程必须包含至少一个结束事件");
        }

        // 1. 建立元素索引（检测重复节点 ID）及入出线邻接关系（直接由 BpmnModel 构建，不依赖 XML 解析器自动补全 incoming/outgoing）
        Map<String, FlowElement> elementMap = new HashMap<>();
        for (FlowElement element : flowElements) {
            if (!StringUtils.hasText(element.getId())) {
                throw new BaseBusinessException("流程元素缺少 ID");
            }
            if (elementMap.put(element.getId(), element) != null) {
                throw new BaseBusinessException("流程元素 ID 重复: " + element.getId());
            }
        }

        Map<String, List<SequenceFlow>> outgoingMap = new HashMap<>();
        Map<String, List<SequenceFlow>> incomingMap = new HashMap<>();
        for (FlowElement element : flowElements) {
            if (element instanceof SequenceFlow sf) {
                if (!elementMap.containsKey(sf.getSourceRef())) {
                    throw new BaseBusinessException("连线 [" + sf.getId() + "] 的源节点 [" + sf.getSourceRef() + "] 不存在");
                }
                if (!elementMap.containsKey(sf.getTargetRef())) {
                    throw new BaseBusinessException("连线 [" + sf.getId() + "] 的目标节点 [" + sf.getTargetRef() + "] 不存在");
                }
                outgoingMap.computeIfAbsent(sf.getSourceRef(), k -> new ArrayList<>()).add(sf);
                incomingMap.computeIfAbsent(sf.getTargetRef(), k -> new ArrayList<>()).add(sf);
            }
        }

        // 2. 节点出入线完整性校验
        for (FlowElement element : flowElements) {
            if (!(element instanceof FlowNode)) {
                continue;
            }
            List<SequenceFlow> inFlows = incomingMap.get(element.getId());
            List<SequenceFlow> outFlows = outgoingMap.get(element.getId());
            if (element instanceof StartEvent) {
                if (CollectionUtils.isEmpty(outFlows)) {
                    throw new BaseBusinessException("开始事件 [" + nodeLabel(element) + "] 必须有出口连线");
                }
            } else if (element instanceof EndEvent) {
                if (CollectionUtils.isEmpty(inFlows)) {
                    throw new BaseBusinessException("结束事件 [" + nodeLabel(element) + "] 必须有入口连线");
                }
            } else {
                if (CollectionUtils.isEmpty(inFlows)) {
                    throw new BaseBusinessException("节点 [" + nodeLabel(element) + "] 缺少入口连线");
                }
                if (CollectionUtils.isEmpty(outFlows)) {
                    throw new BaseBusinessException("节点 [" + nodeLabel(element) + "] 缺少出口连线");
                }
            }
        }

        // 3. BFS 连通性校验：所有非连线节点必须可从开始事件到达
        Set<String> reachableIds = new HashSet<>();
        Queue<String> queue = new LinkedList<>();
        for (StartEvent startEvent : startEvents) {
            if (reachableIds.add(startEvent.getId())) {
                queue.offer(startEvent.getId());
            }
        }
        while (!queue.isEmpty()) {
            String currentId = queue.poll();
            List<SequenceFlow> outFlows = outgoingMap.get(currentId);
            if (outFlows == null) {
                continue;
            }
            for (SequenceFlow sf : outFlows) {
                String targetId = sf.getTargetRef();
                if (elementMap.get(targetId) instanceof FlowNode && reachableIds.add(targetId)) {
                    queue.offer(targetId);
                }
            }
        }

        List<String> unreachableNodes = flowElements.stream()
                .filter(e -> !(e instanceof SequenceFlow))
                .map(FlowElement::getId)
                .filter(id -> !reachableIds.contains(id))
                .toList();
        if (!unreachableNodes.isEmpty()) {
            throw new BaseBusinessException("存在不可达的孤立节点: " + String.join(", ", unreachableNodes));
        }
    }

    private String nodeLabel(FlowElement element) {
        String name = StringUtils.hasText(element.getName()) ? element.getName() : element.getClass().getSimpleName();
        return name + "(" + element.getId() + ")";
    }

}
