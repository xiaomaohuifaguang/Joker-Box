package com.cat.simple.process.engine.back;

import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.handler.ProcessJsonCodec;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RuntimeService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 退回直返栈（LIFO）管理器：统一读写 Flowable 流程实例变量 {@code backReturnStack}（JSON 字符串）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BackReturnStackManager {

    private static final TypeReference<List<BackReturnFrame>> STACK_TYPE = new TypeReference<>() {
    };

    private final ObjectProvider<RuntimeService> runtimeServiceProvider;

    /**
     * 读取当前流程实例的直返栈（末尾为栈顶；无记录或不可解析时返回空列表）
     */
    public List<BackReturnFrame> load(String flowableInstanceId) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null || !StringUtils.hasText(flowableInstanceId)) {
            return new ArrayList<>();
        }
        return parseStack(runtimeService.getVariable(flowableInstanceId, ProcessConstants.VAR_BACK_RETURN_STACK),
                flowableInstanceId);
    }

    /**
     * 压入一条直返帧：若已存在同 {@code targetNodeId} + 同 {@code branchScopeId} 的未消费帧则先替换，防重复堆积
     */
    public void push(String flowableInstanceId, BackReturnFrame frame, boolean collapseOtherBranches) {
        List<BackReturnFrame> stack = load(flowableInstanceId);
        if (collapseOtherBranches) {
            // 全分支收敛退回时，清理曾属于并行单分支作用域的过期帧
            stack.removeIf(item -> StringUtils.hasText(item.branchScopeId()));
        }
        stack.removeIf(item -> Objects.equals(item.targetNodeId(), frame.targetNodeId())
                && Objects.equals(item.branchScopeId(), frame.branchScopeId()));
        stack.add(frame);
        save(flowableInstanceId, stack);
    }

    /**
     * 从栈顶向下匹配当前节点与分支作用域对应的最近一帧（只读，不弹出）
     */
    public BackReturnFrame peekMatching(String flowableInstanceId, String currentNodeId, String branchScopeId) {
        if (!StringUtils.hasText(currentNodeId)) {
            return null;
        }
        return matchFrame(load(flowableInstanceId), currentNodeId, branchScopeId);
    }

    /**
     * 基于已批量读取的流程变量匹配直返栈顶帧（0 SQL）
     */
    public BackReturnFrame peekMatching(Map<String, Object> processVariables,
                                        String currentNodeId,
                                        String branchScopeId) {
        if (processVariables == null || !StringUtils.hasText(currentNodeId)) {
            return null;
        }
        Object raw = processVariables.get(ProcessConstants.VAR_BACK_RETURN_STACK);
        if (raw == null) {
            return null;
        }
        return matchFrame(parseStack(raw, null), currentNodeId, branchScopeId);
    }

    /**
     * 弹出并移除指定匹配帧；若栈已清空则直接删除流程变量
     */
    public void popMatching(String flowableInstanceId, BackReturnFrame target) {
        if (target == null) {
            return;
        }
        List<BackReturnFrame> stack = load(flowableInstanceId);
        for (int i = stack.size() - 1; i >= 0; i--) {
            BackReturnFrame item = stack.get(i);
            if (Objects.equals(item.targetNodeId(), target.targetNodeId())
                    && Objects.equals(item.returnToNodeId(), target.returnToNodeId())
                    && Objects.equals(item.branchScopeId(), target.branchScopeId())) {
                stack.remove(i);
                break;
            }
        }
        save(flowableInstanceId, stack);
    }

    /**
     * 清理全部直返栈（适用于全分支收敛的 {@code normal} 退回或非并行降级重走）
     */
    public void clearAll(String flowableInstanceId) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService != null && StringUtils.hasText(flowableInstanceId)) {
            runtimeService.removeVariable(flowableInstanceId, ProcessConstants.VAR_BACK_RETURN_STACK);
        }
    }

    /**
     * 仅清理指定分支作用域内的栈帧（{@code current_branch_only} 下不影响兄弟分支）
     */
    public void clearBranch(String flowableInstanceId, String branchScopeId) {
        if (!StringUtils.hasText(branchScopeId)) {
            clearAll(flowableInstanceId);
            return;
        }
        List<BackReturnFrame> stack = load(flowableInstanceId);
        if (stack.isEmpty()) {
            return;
        }
        stack.removeIf(item -> branchScopeId.equals(item.branchScopeId()));
        save(flowableInstanceId, stack);
    }

    private void save(String flowableInstanceId, List<BackReturnFrame> stack) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null || !StringUtils.hasText(flowableInstanceId)) {
            return;
        }
        if (stack == null || stack.isEmpty()) {
            runtimeService.removeVariable(flowableInstanceId, ProcessConstants.VAR_BACK_RETURN_STACK);
            return;
        }
        try {
            String json = ProcessJsonCodec.MAPPER.writeValueAsString(stack);
            runtimeService.setVariable(flowableInstanceId, ProcessConstants.VAR_BACK_RETURN_STACK, json);
        } catch (JsonProcessingException e) {
            log.error("序列化流程直返栈失败: procInstId={}", flowableInstanceId, e);
        }
    }

    private List<BackReturnFrame> parseStack(Object raw, String flowableInstanceId) {
        if (raw == null) {
            return new ArrayList<>();
        }
        String json = String.valueOf(raw);
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<BackReturnFrame> list = ProcessJsonCodec.MAPPER.readValue(json, STACK_TYPE);
            return list == null ? new ArrayList<>() : new ArrayList<>(list);
        } catch (JsonProcessingException e) {
            log.warn("解析流程直返栈变量失败，已忽略: procInstId={}, err={}", flowableInstanceId, e.getMessage());
            return new ArrayList<>();
        }
    }

    private BackReturnFrame matchFrame(List<BackReturnFrame> stack, String currentNodeId, String branchScopeId) {
        for (int i = stack.size() - 1; i >= 0; i--) {
            BackReturnFrame frame = stack.get(i);
            if (!currentNodeId.equals(frame.targetNodeId())) {
                continue;
            }
            if (isBranchMatch(frame.branchScopeId(), branchScopeId)) {
                return frame;
            }
        }
        return null;
    }

    private boolean isBranchMatch(String frameBranch, String currentBranch) {
        if (!StringUtils.hasText(frameBranch)) {
            return true;
        }
        return frameBranch.equals(currentBranch);
    }

}
