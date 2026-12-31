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
import org.flowable.engine.TaskService;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 任务转办/委派选人范围解析与强校验组件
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

    /**
     * 弹窗懒加载候选人列表（仅适用于 {@code candidate_pool / specified}，自动剔除当前办理人与同会签已有活跃待办人）
     */
    public List<UserSelectorVO> listActionCandidates(Task task, ApprovalContext ctx, String action, String operatorUserId) {
        String normalizedAction = normalizeAction(action);
        assertActionEnabled(task, ctx, normalizedAction);

        ApprovalContext.ActionScopeConfig scopeCfg = resolveScopeConfig(ctx, normalizedAction);
        TaskAssigneeScopeEnum scope = scopeCfg.resolvedScope();
        if (scope != TaskAssigneeScopeEnum.CANDIDATE_POOL && scope != TaskAssigneeScopeEnum.SPECIFIED) {
            throw new BaseBusinessException("当前范围配置不支持候选池列表查询，请使用人员选择器");
        }

        List<UserSelectorVO> pool = resolvePoolByScope(ctx, scopeCfg, scope);
        Set<String> excludedUserIds = collectExcludedUserIds(task, operatorUserId);
        return pool.stream()
                .filter(u -> u != null && u.getId() != null && !excludedUserIds.contains(String.valueOf(u.getId())))
                .toList();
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
        String actionName = actionDisplayName(normalizedAction);
        assertActionEnabled(task, ctx, normalizedAction);

        if (targetUserId == null) {
            throw new BaseBusinessException(actionName + "目标用户 ID 不能为空");
        }
        String targetIdStr = String.valueOf(targetUserId);
        if (targetIdStr.equals(operatorUserId)) {
            throw new BaseBusinessException("不能" + actionName + "给自己");
        }
        if (isActiveSiblingAssignee(task, targetIdStr)) {
            throw new BaseBusinessException("目标用户已是当前会签节点的活跃审批人，不能重复" + actionName);
        }

        List<UserSelectorVO> found = userService.selectorInitByIds(List.of(targetUserId));
        UserSelectorVO target = CollectionUtils.isEmpty(found) ? null : found.stream()
                .filter(u -> u != null && Objects.equals(targetUserId, u.getId()))
                .findFirst()
                .orElse(null);
        if (target == null) {
            throw new BaseBusinessException("目标用户不存在或已被删除: " + targetUserId);
        }

        ApprovalContext.ActionScopeConfig scopeCfg = resolveScopeConfig(ctx, normalizedAction);
        TaskAssigneeScopeEnum scope = scopeCfg.resolvedScope();
        switch (scope) {
            case ALL -> {
            }
            case SAME_ORG -> assertSameOrgWithSub(target, actionName);
            case CANDIDATE_POOL, SPECIFIED -> {
                List<UserSelectorVO> pool = resolvePoolByScope(ctx, scopeCfg, scope);
                boolean inPool = pool.stream().anyMatch(u -> u != null && Objects.equals(targetUserId, u.getId()));
                if (!inPool) {
                    throw new BaseBusinessException("目标用户不在允许的" + actionName + "范围内");
                }
            }
        }
        return target;
    }

    private void assertSameOrgWithSub(UserSelectorVO target, String actionName) {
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
        List<Integer> targetOrgIds = target.getOrgIds();
        boolean matched = !CollectionUtils.isEmpty(targetOrgIds)
                && targetOrgIds.stream().anyMatch(allowedOrgIds::contains);
        if (!matched) {
            throw new BaseBusinessException("目标用户不在当前办理人所属部门及下级子部门范围内");
        }
    }

    private void assertActionEnabled(Task task, ApprovalContext ctx, String normalizedAction) {
        String actionName = actionDisplayName(normalizedAction);
        if (task != null && ProcessConstants.SPECIAL_NODE_APPLY.equals(task.getTaskDefinitionKey())) {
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

    private Set<String> collectExcludedUserIds(Task task, String operatorUserId) {
        Set<String> excluded = new HashSet<>();
        if (StringUtils.hasText(operatorUserId)) {
            excluded.add(operatorUserId);
        }
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (task != null && taskService != null && flowableFacade.isMultiInstance(task)) {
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
        return excluded;
    }

    private boolean isActiveSiblingAssignee(Task task, String targetUserIdStr) {
        return collectExcludedUserIds(task, null).contains(targetUserIdStr);
    }

    private ApprovalContext.ActionScopeConfig resolveScopeConfig(ApprovalContext ctx, String normalizedAction) {
        return ProcessConstants.ACTION_BUTTON_TRANSFER.equals(normalizedAction)
                ? ctx.transferConfig()
                : ctx.delegateConfig();
    }

    private String normalizeAction(String action) {
        if (!StringUtils.hasText(action)) {
            throw new BaseBusinessException("操作类型不能为空");
        }
        String trimmed = action.trim();
        if (!ProcessConstants.ACTION_BUTTON_TRANSFER.equals(trimmed)
                && !ProcessConstants.ACTION_BUTTON_DELEGATE.equals(trimmed)) {
            throw new BaseBusinessException("不支持的操作类型: " + action);
        }
        return trimmed;
    }

    private String actionDisplayName(String normalizedAction) {
        return ProcessConstants.ACTION_BUTTON_TRANSFER.equals(normalizedAction) ? "转办" : "委派";
    }

}
