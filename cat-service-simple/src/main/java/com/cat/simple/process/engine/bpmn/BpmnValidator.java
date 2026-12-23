package com.cat.simple.process.engine.bpmn;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.common.engine.api.io.InputStreamProvider;
import org.flowable.validation.ProcessValidator;
import org.flowable.validation.ProcessValidatorFactory;
import org.flowable.validation.ValidationError;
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
 * 支持全量收集结构化校验错误（{@link #collectIssues(BpmnModel)}），并复用 Flowable 原生
 * {@link ProcessValidator} 执行内存模型校验；同时保留 {@link #validate(BpmnModel)} / {@link #validateXml(String)} 兼容入口。
 * </p>
 */
@Component
public class BpmnValidator {

    private static final ProcessValidator FLOWABLE_VALIDATOR =
            new ProcessValidatorFactory().createDefaultProcessValidator();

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
        List<ProcessValidationIssueVO> issues = collectIssues(model);
        if (!issues.isEmpty()) {
            throw new BaseBusinessException(issues.get(0).getMessage());
        }
    }

    /**
     * 全量收集 {@link BpmnModel} 的拓扑、连通性与 Flowable 引擎级结构错误
     */
    public List<ProcessValidationIssueVO> collectIssues(BpmnModel model) {
        List<ProcessValidationIssueVO> issues = new ArrayList<>();
        if (model == null || model.getMainProcess() == null) {
            issues.add(ProcessValidationIssueVO.global("topology", "BPMN 流程定义不能为空"));
            return issues;
        }
        Process process = model.getMainProcess();
        if (!StringUtils.hasText(process.getId())) {
            issues.add(ProcessValidationIssueVO.global("topology", "流程定义 ID 不能为空"));
        }

        List<FlowElement> flowElements = new ArrayList<>(process.getFlowElements());
        List<StartEvent> startEvents = new ArrayList<>();
        List<EndEvent> endEvents = new ArrayList<>();
        Map<String, FlowElement> elementMap = new HashMap<>();

        for (FlowElement element : flowElements) {
            if (!StringUtils.hasText(element.getId())) {
                issues.add(ProcessValidationIssueVO.global("topology", "存在缺少 ID 的流程元素"));
                continue;
            }
            if (elementMap.put(element.getId(), element) != null) {
                issues.add(element instanceof SequenceFlow
                        ? ProcessValidationIssueVO.edge(element.getId(), element.getName(), "topology", "连线 ID 重复: " + element.getId())
                        : ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology", "节点 ID 重复: " + element.getId()));
            }
            if (element instanceof StartEvent se) {
                startEvents.add(se);
            } else if (element instanceof EndEvent ee) {
                endEvents.add(ee);
            }
        }

        if (startEvents.isEmpty()) {
            issues.add(ProcessValidationIssueVO.global("topology", "流程必须包含一个开始事件"));
        } else if (startEvents.size() > 1) {
            issues.add(ProcessValidationIssueVO.global("topology", "流程仅允许包含一个开始事件"));
        }
        if (endEvents.isEmpty()) {
            issues.add(ProcessValidationIssueVO.global("topology", "流程必须包含至少一个结束事件"));
        }

        Map<String, List<SequenceFlow>> outgoingMap = new HashMap<>();
        Map<String, List<SequenceFlow>> incomingMap = new HashMap<>();
        for (FlowElement element : flowElements) {
            if (!(element instanceof SequenceFlow sf)) {
                continue;
            }
            boolean sourceValid = StringUtils.hasText(sf.getSourceRef()) && elementMap.containsKey(sf.getSourceRef());
            boolean targetValid = StringUtils.hasText(sf.getTargetRef()) && elementMap.containsKey(sf.getTargetRef());
            if (!sourceValid) {
                issues.add(ProcessValidationIssueVO.edge(sf.getId(), sf.getName(), "topology",
                        "连线 [" + edgeLabel(sf) + "] 的源节点 [" + sf.getSourceRef() + "] 不存在"));
            }
            if (!targetValid) {
                issues.add(ProcessValidationIssueVO.edge(sf.getId(), sf.getName(), "topology",
                        "连线 [" + edgeLabel(sf) + "] 的目标节点 [" + sf.getTargetRef() + "] 不存在"));
            }
            if (sourceValid && targetValid && sf.getSourceRef().equals(sf.getTargetRef())) {
                issues.add(ProcessValidationIssueVO.edge(sf.getId(), sf.getName(), "topology",
                        "连线 [" + edgeLabel(sf) + "] 不能指向自身节点"));
            }
            if (sourceValid && targetValid) {
                outgoingMap.computeIfAbsent(sf.getSourceRef(), k -> new ArrayList<>()).add(sf);
                incomingMap.computeIfAbsent(sf.getTargetRef(), k -> new ArrayList<>()).add(sf);
            }
        }

        // 节点出入线完整性校验
        for (FlowElement element : flowElements) {
            if (!(element instanceof FlowNode) || !StringUtils.hasText(element.getId())) {
                continue;
            }
            List<SequenceFlow> inFlows = incomingMap.get(element.getId());
            List<SequenceFlow> outFlows = outgoingMap.get(element.getId());
            if (element instanceof StartEvent) {
                if (!CollectionUtils.isEmpty(inFlows)) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "开始事件 [" + nodeLabel(element) + "] 不允许存在入口连线"));
                }
                if (CollectionUtils.isEmpty(outFlows)) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "开始事件 [" + nodeLabel(element) + "] 必须有出口连线"));
                }
            } else if (element instanceof EndEvent) {
                if (CollectionUtils.isEmpty(inFlows)) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "结束事件 [" + nodeLabel(element) + "] 必须有入口连线"));
                }
                if (!CollectionUtils.isEmpty(outFlows)) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "结束事件 [" + nodeLabel(element) + "] 不允许存在出口连线"));
                }
            } else {
                if (CollectionUtils.isEmpty(inFlows)) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "节点 [" + nodeLabel(element) + "] 缺少入口连线"));
                }
                if (CollectionUtils.isEmpty(outFlows)) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "节点 [" + nodeLabel(element) + "] 缺少出口连线"));
                }
            }
        }

        // 正向 BFS：所有节点必须可从开始事件到达
        if (!startEvents.isEmpty()) {
            Set<String> reachableFromStart = bfsReachable(
                    startEvents.stream().map(FlowElement::getId).filter(StringUtils::hasText).toList(),
                    outgoingMap, true, elementMap);
            for (FlowElement element : flowElements) {
                if (element instanceof FlowNode && StringUtils.hasText(element.getId())
                        && !reachableFromStart.contains(element.getId())) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "节点 [" + nodeLabel(element) + "] 不可达（无法从开始事件到达）"));
                }
            }
        }

        // 反向 BFS：所有节点必须可到达至少一个结束事件
        if (!endEvents.isEmpty()) {
            Set<String> reachableToEnd = bfsReachable(
                    endEvents.stream().map(FlowElement::getId).filter(StringUtils::hasText).toList(),
                    incomingMap, false, elementMap);
            for (FlowElement element : flowElements) {
                if (element instanceof FlowNode && StringUtils.hasText(element.getId())
                        && !reachableToEnd.contains(element.getId())) {
                    issues.add(ProcessValidationIssueVO.node(element.getId(), element.getName(), "topology",
                            "节点 [" + nodeLabel(element) + "] 无法到达任何结束事件（存在死胡同或死循环）"));
                }
            }
        }

        // 自定义拓扑通过后，复用 Flowable 原生 ProcessValidator 做纯内存引擎级校验
        if (issues.isEmpty()) {
            List<ValidationError> engineErrors = FLOWABLE_VALIDATOR.validate(model);
            for (ValidationError err : engineErrors) {
                if (err.isWarning()) {
                    continue;
                }
                String msg = StringUtils.hasText(err.getDefaultDescription())
                        ? err.getDefaultDescription()
                        : err.getProblem();
                String actId = err.getActivityId();
                FlowElement el = StringUtils.hasText(actId) ? elementMap.get(actId) : null;
                if (el instanceof SequenceFlow sf) {
                    issues.add(ProcessValidationIssueVO.edge(sf.getId(), sf.getName(), "topology", "BPMN 模型校验失败: " + msg));
                } else if (el != null) {
                    issues.add(ProcessValidationIssueVO.node(el.getId(), el.getName(), "topology", "BPMN 模型校验失败: " + msg));
                } else {
                    issues.add(ProcessValidationIssueVO.global("topology", "BPMN 模型校验失败: " + msg));
                }
            }
        }
        return issues;
    }

    private Set<String> bfsReachable(List<String> seeds,
                                     Map<String, List<SequenceFlow>> adjMap,
                                     boolean forward,
                                     Map<String, FlowElement> elementMap) {
        Set<String> visited = new HashSet<>();
        Queue<String> queue = new LinkedList<>();
        for (String seed : seeds) {
            if (visited.add(seed)) {
                queue.offer(seed);
            }
        }
        while (!queue.isEmpty()) {
            String currentId = queue.poll();
            List<SequenceFlow> flows = adjMap.get(currentId);
            if (flows == null) {
                continue;
            }
            for (SequenceFlow sf : flows) {
                String nextId = forward ? sf.getTargetRef() : sf.getSourceRef();
                if (elementMap.get(nextId) instanceof FlowNode && visited.add(nextId)) {
                    queue.offer(nextId);
                }
            }
        }
        return visited;
    }

    private String nodeLabel(FlowElement element) {
        String name = StringUtils.hasText(element.getName()) ? element.getName() : element.getClass().getSimpleName();
        return name + "(" + element.getId() + ")";
    }

    private String edgeLabel(SequenceFlow sf) {
        return StringUtils.hasText(sf.getName()) ? sf.getName() + "(" + sf.getId() + ")" : sf.getId();
    }

}
