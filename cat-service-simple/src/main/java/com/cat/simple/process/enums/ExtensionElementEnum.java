package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * BPMN {@code <flowable:*>} 自定义扩展元素名称枚举
 */
@Getter
@AllArgsConstructor
public enum ExtensionElementEnum {

    ASSIGNEE_STRATEGY("assigneeStrategy", "审批人分配策略"),
    APPROVAL_MODE("approvalMode", "审批办理模式"),
    AUTO_APPROVE_IF_SELF("autoApproveIfSelf", "是否开启自审批自动通过"),
    CANDIDATE_POOL("candidatePool", "候选人策略组"),
    PASS_RATE("passRate", "通过率"),
    RANDOM_COUNT("randomCount", "随机人数"),
    ACTION_BUTTONS("actionButtons", "处理按钮"),
    BACK_TYPE("backType", "驳回方式"),
    BACK_NODE_ID("backNodeId", "驳回节点"),
    BACK_ASSIGNEE_POLICY("backAssigneePolicy", "回退后任务分配策略"),
    BACK_RETURN_STRATEGY("backReturnStrategy", "重提后流转策略"),
    BACK_GATEWAY_GUARD("backGatewayGuard", "直返网关防绕过开关"),
    BACK_TARGET_ALLOWED("backTargetAllowed", "是否允许作为退回目标"),
    BACK_CANDIDATE_NODE_IDS("backCandidateNodeIds", "自选驳回目标白名单"),
    BACK_MULTI_INSTANCE_POLICY("backMultiInstancePolicy", "会签退回重审粒度"),
    BACK_PARALLEL_POLICY("backParallelPolicy", "并行分支退回粒度"),
    TRANSFER_SCOPE("transferScope", "转办选人范围"),
    TRANSFER_POOL("transferPool", "转办指定选人策略组"),
    DELEGATE_SCOPE("delegateScope", "委派选人范围"),
    DELEGATE_POOL("delegatePool", "委派指定选人策略组"),
    CC_POOL("ccPool", "自动抄送选人策略组"),
    ALLOW_COPY("allowCopy", "是否允许发起时手动抄送"),
    COPY_SCOPE("copyScope", "抄送选人范围"),
    COPY_POOL("copyPool", "手动抄送指定选人策略组"),
    ADD_SIGN_SCOPE("addSignScope", "加签选人范围"),
    ADD_SIGN_POOL("addSignPool", "加签指定选人策略组"),
    CHOOSE_MULTI_POLICY("chooseMultiPolicy", "多前置审批人指定聚合策略");

    private final String code;
    private final String description;

}
