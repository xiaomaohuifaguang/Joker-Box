package com.cat.simple.process.engine.approval;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.enums.TaskAssigneeScopeEnum;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 任务转办/委派/抄送/加签选人范围解析与强校验组件
 * <p>
 * 统一收口弹窗候选人懒加载（{@code candidate_pool / specified}）与提交期目标人校验，
 * 复用 {@link CandidateResolver}、{@link UserService} 与 {@link OrgService}（零重复实现、零跨表 SQL）。
 * </p>
 */
@Component
@RequiredArgsConstructor
public class TaskAssigneeScopeResolver {

    private final CandidateResolver candidateResolver;
    private final FlowableFacade flowableFacade;
    private final UserService userService;
    private final OrgService orgService;
    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;

    /**
     * 弹窗懒加载候选人列表（仅适用于 {@code candidate_pool / specified}；
     * 转办/委派/加签自动剔除当前办理人与同会签活跃/后续待审人，抄送仅剔除当前办理人自身）
     */
    public List<UserSelectorVO> listActionCandidates(Task task, ApprovalContext ctx, String action, String operatorUserId) {
        String normalizedAction = normalizeAction(action);
        assertActionEnabled(task, ctx, normalizedAction);
        if (!ProcessConstants.ACTION_BUTTON_COPY.equals(normalizedAction)
                && task != null
                && AddSignState.readFrom(taskServiceProvider.getIfAvailable(), task.getId()) != null) {
            throw new BaseBusinessException("当前任务处于加签办理中，不支持查询此候选人列表");
        }

        ApprovalContext.ActionScopeConfig scopeCfg = resolveScopeConfig(ctx, normalizedAction);
        TaskAssigneeScopeEnum scope = scopeCfg.resolvedScope();
        if (scope != TaskAssigneeScopeEnum.CANDIDATE_POOL && scope != TaskAssigneeScopeEnum.SPECIFIED) {
            throw new BaseBusinessException("当前范围配置不支持候选池列表查询，请使用人员选择器");
        }

        List<UserSelectorVO> pool = resolvePoolByScope(ctx, scopeCfg, scope);
        Set<String> excludedUserIds = ProcessConstants.ACTION_BUTTON_COPY.equals(normalizedAction)
                ? (StringUtils.hasText(operatorUserId) ? Set.of(operatorUserId) : Set.of())
                : collectExcludedUserIds(task, ctx, operatorUserId);
        return pool.stream()
                .filter(u -> u != null && u.getId() != null && !excludedUserIds.contains(String.valueOf(u.getId())))
                .toList();
    }

    /**
     * 发起阶段/草稿页弹窗懒加载手动抄送候选人列表（仅适用于 {@code startEvent.copyScope == specified}，自动剔除当前登录人）
     */
    public List<UserSelectorVO> listStartCopyCandidates(ApprovalContext.StartCopyConfig startCopyConfig,
                                                        String operatorUserId) {
        if (startCopyConfig == null || !startCopyConfig.allowCopy()) {
            throw new BaseBusinessException("当前流程未开启发起时抄送功能");
        }
        ApprovalContext.ActionScopeConfig scopeCfg = startCopyConfig.scopeConfig();
        if (scopeCfg.resolvedScope() != TaskAssigneeScopeEnum.SPECIFIED) {
            throw new BaseBusinessException("当前范围配置不支持候选池列表查询，请使用人员选择器");
        }
        List<UserSelectorVO> pool = candidateResolver.resolveCandidatePool(
                scopeCfg.users(), scopeCfg.roles(), scopeCfg.depts());
        return pool.stream()
                .filter(u -> u != null && u.getId() != null && !String.valueOf(u.getId()).equals(operatorUserId))
                .toList();
    }

    /**
     * 强校验任务办理页手动抄送目标人列表合法性并返回目标用户视图（含昵称供留痕）
     */
    public List<UserSelectorVO> validateAndResolveCopyTargets(Task task,
                                                              ApprovalContext ctx,
                                                              List<Integer> targetUserIds,
                                                              String operatorUserId) {
        assertActionEnabled(task, ctx, ProcessConstants.ACTION_BUTTON_COPY);
        return validateAndResolveMultiTargets(ctx, ctx.copyConfig(), targetUserIds, operatorUserId, "抄送");
    }

    /**
     * 强校验发起阶段手动抄送目标人列表合法性并返回目标用户视图（含昵称供留痕）
     */
    public List<UserSelectorVO> validateAndResolveStartCopyTargets(ApprovalContext.StartCopyConfig startCopyConfig,
                                                                   List<Integer> targetUserIds,
                                                                   String operatorUserId) {
        if (startCopyConfig == null || !startCopyConfig.allowCopy()) {
            throw new BaseBusinessException("当前流程未开启发起时抄送功能");
        }
        ApprovalContext.ActionScopeConfig scopeCfg = startCopyConfig.scopeConfig();
        if (scopeCfg.resolvedScope() == TaskAssigneeScopeEnum.CANDIDATE_POOL) {
            throw new BaseBusinessException("开始节点抄送范围配置不合法");
        }
        return validateAndResolveMultiTargets(null, scopeCfg, targetUserIds, operatorUserId, "抄送");
    }

    /**
     * 强校验任务办理页加签目标人列表合法性并返回目标用户视图（含昵称供留痕；剔除自身与同会签活跃/后续待审人）
     */
    public List<UserSelectorVO> validateAndResolveAddSignTargets(Task task,
                                                                 ApprovalContext ctx,
                                                                 List<Integer> targetUserIds,
                                                                 String operatorUserId) {
        assertActionEnabled(task, ctx, ProcessConstants.ACTION_BUTTON_ADD_SIGN);
        List<Integer> dedupIds = targetUserIds == null ? List.of() : targetUserIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (dedupIds.isEmpty()) {
            throw new BaseBusinessException("加签目标用户列表不能为空");
        }
        for (Integer uid : dedupIds) {
            if (String.valueOf(uid).equals(operatorUserId)) {
                throw new BaseBusinessException("不能加签给自己");
            }
        }
        Set<String> siblingExcluded = collectExcludedUserIds(task, ctx, null);
        for (Integer uid : dedupIds) {
            if (siblingExcluded.contains(String.valueOf(uid))) {
                throw new BaseBusinessException("目标用户已是当前会签节点的活跃或待审审批人，不能重复加签: " + uid);
            }
        }
        return validateAndResolveMultiTargets(ctx, ctx.addSignConfig(), dedupIds, operatorUserId, "加签");
    }

    /**
     * 强校验转办/委派目标人合法性并返回目标用户视图（含昵称供操作留痕）
     */
    public UserSelectorVO validateAndResolveTarget(Task task,
                                                   ApprovalContext ctx,
                                                   String action,
                                                   Integer targetUserId,
                                                   String operatorUserId) {
        String normalizedAction = normalizeAction(action);
        if (ProcessConstants.ACTION_BUTTON_COPY.equals(normalizedAction)
                || ProcessConstants.ACTION_BUTTON_ADD_SIGN.equals(normalizedAction)) {
            throw new BaseBusinessException(actionDisplayName(normalizedAction) + "操作请使用多目标校验入口");
        }
        String actionName = actionDisplayName(normalizedAction);
        assertActionEnabled(task, ctx, normalizedAction);

        if (targetUserId == null) {
            throw new BaseBusinessException(actionName + "目标用户 ID 不能为空");
        }
        String targetIdStr = String.valueOf(targetUserId);
        if (targetIdStr.equals(operatorUserId)) {
            throw new BaseBusinessException("不能" + actionName + "给自己");
        }
        if (collectExcludedUserIds(task, ctx, null).contains(targetIdStr)) {
            throw new BaseBusinessException("目标用户已是当前会签节点的活跃审批人，不能重复" + actionName);
        }
        return validateAndResolveMultiTargets(
                ctx, resolveScopeConfig(ctx, normalizedAction), List.of(targetUserId), operatorUserId, actionName).get(0);
    }

    private List<UserSelectorVO> validateAndResolveMultiTargets(ApprovalContext ctx,
                                                                ApprovalContext.ActionScopeConfig scopeCfg,
                                                                List<Integer> targetUserIds,
                                                                String operatorUserId,
                                                                String actionName) {
        List<Integer> dedupIds = targetUserIds == null ? List.of() : targetUserIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (dedupIds.isEmpty()) {
            throw new BaseBusinessException(actionName + "目标用户列表不能为空");
        }
        for (Integer uid : dedupIds) {
            if (String.valueOf(uid).equals(operatorUserId)) {
                throw new BaseBusinessException("不能" + actionName + "给自己");
            }
        }

        List<UserSelectorVO> loaded = userService.selectorInitByIds(dedupIds);
        Map<Integer, UserSelectorVO> byId = new HashMap<>();
        if (!CollectionUtils.isEmpty(loaded)) {
            for (UserSelectorVO u : loaded) {
                if (u != null && u.getId() != null) {
                    byId.putIfAbsent(u.getId(), u);
                }
            }
        }
        List<UserSelectorVO> resolved = new ArrayList<>(dedupIds.size());
        for (Integer uid : dedupIds) {
            UserSelectorVO target = byId.get(uid);
            if (target == null) {
                throw new BaseBusinessException("目标用户不存在或已被删除: " + uid);
            }
            resolved.add(target);
        }

        TaskAssigneeScopeEnum scope = scopeCfg.resolvedScope();
        switch (scope) {
            case ALL -> {
            }
            case SAME_ORG -> assertSameOrgWithSub(resolved, actionName);
            case CANDIDATE_POOL, SPECIFIED -> {
                Set<Integer> allowedIds = resolvePoolByScope(ctx, scopeCfg, scope).stream()
                        .filter(u -> u != null && u.getId() != null)
                        .map(UserSelectorVO::getId)
                        .collect(Collectors.toSet());
                for (Integer uid : dedupIds) {
                    if (!allowedIds.contains(uid)) {
                        throw new BaseBusinessException("目标用户不在允许的" + actionName + "范围内: " + uid);
                    }
                }
            }
        }
        return resolved;
    }

    private void assertSameOrgWithSub(List<UserSelectorVO> targets, String actionName) {
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        List<Integer> selfOrgs = loginUser == null || CollectionUtils.isEmpty(loginUser.getOrgIds())
                ? List.of()
                : loginUser.getOrgIds().stream()
                        .filter(id -> id != null && !OrgConstants.ROOT_PARENT_ID.equals(id))
                        .distinct()
                        .toList();
        if (selfOrgs.isEmpty()) {
            throw new BaseBusinessException("当前用户未归属任何部门，无法按同部门范围" + actionName);
        }
        Set<Integer> allowedOrgIds = new HashSet<>(orgService.listSubTreeOrgIds(selfOrgs));
        for (UserSelectorVO target : targets) {
            List<Integer> targetOrgIds = target.getOrgIds();
            boolean matched = !CollectionUtils.isEmpty(targetOrgIds)
                    && targetOrgIds.stream().anyMatch(allowedOrgIds::contains);
            if (!matched) {
                throw new BaseBusinessException("目标用户不在当前办理人所属部门及下级子部门范围内");
            }
        }
    }

    private void assertActionEnabled(Task task, ApprovalContext ctx, String normalizedAction) {
        String actionName = actionDisplayName(normalizedAction);
        if (!ProcessConstants.ACTION_BUTTON_COPY.equals(normalizedAction)
                && task != null
                && ProcessConstants.SPECIAL_NODE_APPLY.equals(task.getTaskDefinitionKey())) {
            throw new BaseBusinessException("申请人节点不允许执行" + actionName);
        }
        if (ctx == null || !ctx.actionButtons().contains(normalizedAction)) {
            throw new BaseBusinessException("当前节点未开启" + actionName + "功能");
        }
    }

    private List<UserSelectorVO> resolvePoolByScope(ApprovalContext ctx,
                                                    ApprovalContext.ActionScopeConfig scopeCfg,
                                                    TaskAssigneeScopeEnum scope) {
        if (scope == TaskAssigneeScopeEnum.CANDIDATE_POOL) {
            return candidateResolver.listCandidateUsersWithoutApplicant(ctx);
        }
        return candidateResolver.resolveCandidatePool(scopeCfg.users(), scopeCfg.roles(), scopeCfg.depts());
    }

    private Set<String> collectExcludedUserIds(Task task, ApprovalContext ctx, String operatorUserId) {
        Set<String> excluded = new HashSet<>();
        if (StringUtils.hasText(operatorUserId)) {
            excluded.add(operatorUserId);
        }
        TaskService taskService = taskServiceProvider.getIfAvailable();
        boolean multiInstance = task != null && ((ctx != null && ctx.isMultiInstance()) || flowableFacade.isMultiInstance(task));
        if (multiInstance && taskService != null) {
            List<Task> siblingTasks = taskService.createTaskQuery()
                    .processInstanceId(task.getProcessInstanceId())
                    .taskDefinitionKey(task.getTaskDefinitionKey())
                    .list();
            for (Task sibling : siblingTasks) {
                if (StringUtils.hasText(sibling.getAssignee())) {
                    excluded.add(sibling.getAssignee());
                }
                if (sibling.getDelegationState() == DelegationState.PENDING && StringUtils.hasText(sibling.getOwner())) {
                    excluded.add(sibling.getOwner());
                }
            }
        }
        // 顺序会签：同步剔除队列中当前顺位之后尚未审批的人员，防重复加签/转办
        if (task != null && ctx != null && ctx.isSequential() && runtimeServiceProvider != null) {
            RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
            if (runtimeService != null && StringUtils.hasText(task.getExecutionId())) {
                int loopCounter = CandidateResolver.toInt(runtimeService.getVariable(task.getExecutionId(), "loopCounter"));
                String nodeId = task.getTaskDefinitionKey();
                Object rawList = runtimeService.getVariable(
                        task.getProcessInstanceId(), ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + nodeId);
                if (!(rawList instanceof List<?> list) || list.isEmpty()) {
                    rawList = runtimeService.getVariable(
                            task.getProcessInstanceId(), ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + nodeId);
                }
                if (rawList instanceof List<?> list) {
                    for (int i = loopCounter + 1; i < list.size(); i++) {
                        Object item = list.get(i);
                        if (item != null && StringUtils.hasText(String.valueOf(item))) {
                            excluded.add(String.valueOf(item));
                        }
                    }
                }
            }
        }
        return excluded;
    }

    private ApprovalContext.ActionScopeConfig resolveScopeConfig(ApprovalContext ctx, String normalizedAction) {
        return switch (normalizedAction) {
            case ProcessConstants.ACTION_BUTTON_TRANSFER -> ctx.transferConfig();
            case ProcessConstants.ACTION_BUTTON_DELEGATE -> ctx.delegateConfig();
            case ProcessConstants.ACTION_BUTTON_COPY -> ctx.copyConfig();
            case ProcessConstants.ACTION_BUTTON_ADD_SIGN -> ctx.addSignConfig();
            default -> throw new BaseBusinessException("不支持的操作类型: " + normalizedAction);
        };
    }

    private String normalizeAction(String action) {
        if (!StringUtils.hasText(action)) {
            throw new BaseBusinessException("操作类型不能为空");
        }
        String trimmed = action.trim();
        if (!ProcessConstants.ACTION_BUTTON_TRANSFER.equals(trimmed)
                && !ProcessConstants.ACTION_BUTTON_DELEGATE.equals(trimmed)
                && !ProcessConstants.ACTION_BUTTON_COPY.equals(trimmed)
                && !ProcessConstants.ACTION_BUTTON_ADD_SIGN.equals(trimmed)) {
            throw new BaseBusinessException("不支持的操作类型: " + action);
        }
        return trimmed;
    }

    private String actionDisplayName(String normalizedAction) {
        return switch (normalizedAction) {
            case ProcessConstants.ACTION_BUTTON_TRANSFER -> "转办";
            case ProcessConstants.ACTION_BUTTON_DELEGATE -> "委派";
            case ProcessConstants.ACTION_BUTTON_COPY -> "抄送";
            case ProcessConstants.ACTION_BUTTON_ADD_SIGN -> "加签";
            default -> normalizedAction;
        };
    }

}
