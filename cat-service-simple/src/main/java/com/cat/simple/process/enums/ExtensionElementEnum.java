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
    CANDIDATE_USERS("candidateUsers", "候选用户"),
    CANDIDATE_ROLES("candidateRoles", "候选角色"),
    CANDIDATE_GROUPS("candidateGroups", "候选组"),
    CANDIDATE_DEPTS("candidateDepts", "候选部门"),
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
    TRANSFER_USERS("transferUsers", "转办指定用户"),
    TRANSFER_ROLES("transferRoles", "转办指定角色"),
    TRANSFER_GROUPS("transferGroups", "转办指定用户组"),
    TRANSFER_DEPTS("transferDepts", "转办指定部门"),
    DELEGATE_SCOPE("delegateScope", "委派选人范围"),
    DELEGATE_USERS("delegateUsers", "委派指定用户"),
    DELEGATE_ROLES("delegateRoles", "委派指定角色"),
    DELEGATE_GROUPS("delegateGroups", "委派指定用户组"),
    DELEGATE_DEPTS("delegateDepts", "委派指定部门"),
    CC_USERS("ccUsers", "自动抄送指定用户"),
    CC_ROLES("ccRoles", "自动抄送指定角色"),
    CC_GROUPS("ccGroups", "自动抄送指定用户组"),
    CC_DEPTS("ccDepts", "自动抄送指定部门"),
    ALLOW_COPY("allowCopy", "是否允许发起时手动抄送"),
    COPY_SCOPE("copyScope", "抄送选人范围"),
    COPY_USERS("copyUsers", "抄送指定用户"),
    COPY_ROLES("copyRoles", "抄送指定角色"),
    COPY_GROUPS("copyGroups", "抄送指定用户组"),
    COPY_DEPTS("copyDepts", "抄送指定部门"),
    ADD_SIGN_SCOPE("addSignScope", "加签选人范围"),
    ADD_SIGN_USERS("addSignUsers", "加签指定用户"),
    ADD_SIGN_ROLES("addSignRoles", "加签指定角色"),
    ADD_SIGN_GROUPS("addSignGroups", "加签指定用户组"),
    ADD_SIGN_DEPTS("addSignDepts", "加签指定部门"),
    CHOOSE_MULTI_POLICY("chooseMultiPolicy", "多前置审批人指定聚合策略");

    private final String code;
    private final String description;

}
