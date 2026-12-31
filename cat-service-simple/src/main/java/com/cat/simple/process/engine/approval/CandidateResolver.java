package com.cat.simple.process.engine.approval;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.runtime.ProcessInstance;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 候选审批人解析器（Bean 名 {@code candidateResolver}，供 Flowable JUEL 表达式与流程命令共用）
 * <p>
 * 严格通过 {@link UserService} 跨域查询用户，严禁直连系统域 {@code UserMapper}。
 * </p>
 */
@Slf4j
@Component("candidateResolver")
@RequiredArgsConstructor
public class CandidateResolver {

    private final ObjectProvider<RepositoryService> repositoryServiceProvider;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final ProcessInstanceMapper processInstanceMapper;
    private final UserService userService;

    /**
     * 单实例节点办理人解析入口（{@code SINGLE} 办理模式）
     */
    public String resolveSingleAssignee(DelegateExecution execution) {
        ApprovalContext ctx = readContext(execution.getProcessDefinitionId(), execution.getCurrentActivityId());
        if (ctx == null) {
            throw new BaseBusinessException("节点缺少有效审批策略配置: " + execution.getCurrentActivityId());
        }
        List<String> pool = resolve(ctx, execution.getProcessInstanceId());
        if (ctx.isChoose()) {
            List<String> chosen = extractChosenUserIds(execution.getVariable(
                    ProcessConstants.VAR_CHOOSE_PREFIX + execution.getCurrentActivityId()));
            if (chosen.isEmpty()) {
                throw new BaseBusinessException("请先为节点 [" + execution.getCurrentActivityId() + "] 选择审批人");
            }
            String selected = chosen.get(0);
            if (!pool.contains(selected)) {
                throw new BaseBusinessException("所选审批人不在节点候选范围内");
            }
            return selected;
        }
        if (ctx.isRandom()) {
            return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        }
        return pool.get(0);
    }

    /**
     * 认领节点候选人列表解析入口（{@code CLAIM} 办理模式）
     */
    public List<String> resolveCandidateUsers(DelegateExecution execution) {
        ApprovalContext ctx = readContext(execution.getProcessDefinitionId(), execution.getCurrentActivityId());
        if (ctx == null) {
            throw new BaseBusinessException("节点缺少有效审批策略配置: " + execution.getCurrentActivityId());
        }
        return resolve(ctx, execution.getProcessInstanceId());
    }

    /**
     * 多实例节点审批人集合解析入口（{@code COUNTERSIGN / OR_SIGN} 办理模式）
     */
    @SuppressWarnings("unchecked")
    public List<String> resolveAssignees(DelegateExecution execution) {
        ApprovalContext ctx = readContext(execution.getProcessDefinitionId(), execution.getCurrentActivityId());
        if (ctx == null) {
            log.warn("节点 {} 缺少有效审批策略配置，返回空候选人集合", execution.getCurrentActivityId());
            return List.of();
        }
        String activityId = execution.getCurrentActivityId();
        String overrideKey = ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + activityId;
        Object override = execution.getVariable(overrideKey);
        if (override instanceof List<?> overrideList && !overrideList.isEmpty()) {
            // 顺序多实例每进入下一顺位均会重新求值集合表达式，故保留至 isCountersignCompleted 完成或下次退回再清理
            return overrideList.stream().map(String::valueOf).toList();
        }

        String cacheKey = ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + activityId;
        Object cached = execution.getVariable(cacheKey);
        if (cached instanceof List<?> list && !list.isEmpty()) {
            return list.stream().map(String::valueOf).toList();
        }

        List<String> pool = resolve(ctx, execution.getProcessInstanceId());
        List<String> result;
        if (ctx.isChoose()) {
            List<String> chosen = extractChosenUserIds(execution.getVariable(
                    ProcessConstants.VAR_CHOOSE_PREFIX + execution.getCurrentActivityId()));
            if (chosen.isEmpty()) {
                throw new BaseBusinessException("请先为节点 [" + execution.getCurrentActivityId() + "] 选择审批人");
            }
            for (String userId : chosen) {
                if (!pool.contains(userId)) {
                    throw new BaseBusinessException("所选审批人不在节点候选范围内: " + userId);
                }
            }
            result = chosen;
        } else {
            result = pool;
        }
        execution.setVariable(cacheKey, new ArrayList<>(result));
        return result;
    }

    /**
     * 会签完成条件表达式入口：支持 {@code skip_approved} 场景按整轮总人数折算通过率
     * <p>
     * 判定公式：{@code (nrOfCompletedInstances + preApproved) >= (nrOfInstances + preApproved) * passRate}
     * </p>
     */
    public boolean isCountersignCompleted(DelegateExecution execution, double passRate) {
        if (execution == null) {
            return false;
        }
        int completed = toInt(execution.getVariable("nrOfCompletedInstances"));
        int total = toInt(execution.getVariable("nrOfInstances"));
        String preKey = ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + execution.getCurrentActivityId();
        int preApproved = Math.max(0, toInt(execution.getVariable(preKey)));
        boolean done = isPassRateMet(completed, total, preApproved, BigDecimal.valueOf(passRate));
        if (done) {
            if (preApproved > 0) {
                execution.removeVariable(preKey);
            }
            execution.removeVariable(ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + execution.getCurrentActivityId());
        }
        return done;
    }

    /**
     * 纯算法判定会签是否满足通过率（供 Flowable 完成条件与 {@code PassTaskHandler} 直返预判同源复用）
     */
    public static boolean isPassRateMet(int completed, int total, int preApproved, BigDecimal passRate) {
        int safePre = Math.max(0, preApproved);
        int effectiveTotal = Math.max(0, total) + safePre;
        if (effectiveTotal <= 0) {
            return true;
        }
        int effectiveCompleted = Math.max(0, completed) + safePre;
        BigDecimal rate = passRate == null ? BigDecimal.ONE : passRate;
        BigDecimal threshold = BigDecimal.valueOf(effectiveTotal).multiply(rate);
        return BigDecimal.valueOf(effectiveCompleted).compareTo(threshold) >= 0;
    }

    public static int toInt(Object val) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    /**
     * 根据审批上下文展开并去重候选人 ID 列表（随机多人模式会在此抽样）
     */
    public List<String> resolve(ApprovalContext ctx, String flowableProcessInstanceId) {
        if (ctx == null) {
            throw new BaseBusinessException("审批上下文不能为空");
        }
        if (ctx.isApplicantSelf() && StringUtils.hasText(flowableProcessInstanceId)) {
            String applicant = findApplicant(flowableProcessInstanceId);
            if (!StringUtils.hasText(applicant)) {
                throw new BaseBusinessException("无法解析流程申请人: " + flowableProcessInstanceId);
            }
            return List.of(applicant);
        }

        List<UserSelectorVO> users = listCandidateUsersWithoutApplicant(ctx);
        List<String> ids = users.stream()
                .map(UserSelectorVO::getId)
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            throw new BaseBusinessException("候选人解析结果为空，请检查流程节点审批人配置");
        }
        if (ctx.isRandom() && ctx.isMultiInstance()) {
            return sampleRandomly(ids, ctx.randomCount());
        }
        return ids;
    }

    /**
     * 展开节点的全部候选用户（不含申请人动态规则），固定按「指定用户(保序) → 指定角色(保序/组内ID升序) → 指定部门(保序/组内ID升序)」去重
     */
    public List<UserSelectorVO> listCandidateUsersWithoutApplicant(ApprovalContext ctx) {
        if (ctx == null) {
            return List.of();
        }
        return resolveCandidatePool(ctx.candidateUsers(), ctx.candidateRoles(), ctx.candidateDepts());
    }

    /**
     * 统一候选池展开管道（供审批人解析、转办/委派独立候选池共用；后续用户组直接追加于此即可全链路生效）
     */
    public List<UserSelectorVO> resolveCandidatePool(List<String> rawUsers,
                                                     List<String> rawRoles,
                                                     List<String> rawDepts) {
        Map<Integer, UserSelectorVO> merged = new LinkedHashMap<>();
        List<Integer> userIds = parseIntegerIds(rawUsers);
        if (!userIds.isEmpty()) {
            Map<Integer, UserSelectorVO> byId = new HashMap<>();
            for (UserSelectorVO u : userService.selectorInitByIds(userIds)) {
                if (u != null && u.getId() != null) {
                    byId.putIfAbsent(u.getId(), u);
                }
            }
            for (Integer userId : userIds) {
                UserSelectorVO matched = byId.get(userId);
                if (matched != null) {
                    merged.putIfAbsent(userId, matched);
                }
            }
        }
        List<Integer> roleIds = parseIntegerIds(rawRoles).stream().distinct().toList();
        if (!roleIds.isEmpty()) {
            for (UserSelectorVO u : userService.listUsersByRoleIds(roleIds)) {
                if (u != null && u.getId() != null) {
                    merged.putIfAbsent(u.getId(), u);
                }
            }
        }
        List<Integer> deptIds = parseIntegerIds(rawDepts).stream().distinct().toList();
        if (!deptIds.isEmpty()) {
            for (UserSelectorVO u : userService.listUsersByOrgIds(deptIds)) {
                if (u != null && u.getId() != null) {
                    merged.putIfAbsent(u.getId(), u);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 统一校验并构造下一跳 {@code PREV_CHOOSE} 节点的流程变量
     * （收口 StartProcessHandler 与 PassTaskHandler 的公共逻辑）
     */
    public Map<String, Object> resolveAndValidateChooseVariables(List<UserTask> nextUserTasks,
                                                                 Map<String, List<Integer>> chosenByNode) {
        Map<String, Object> variables = new HashMap<>();
        if (CollectionUtils.isEmpty(nextUserTasks)) {
            return variables;
        }
        for (UserTask userTask : nextUserTasks) {
            ApprovalContext ctx = ApprovalContext.from(userTask);
            if (ctx == null || !ctx.isChoose()) {
                continue;
            }
            String nodeLabel = StringUtils.hasText(userTask.getName()) ? userTask.getName() : userTask.getId();
            List<Integer> selected = chosenByNode == null ? null : chosenByNode.get(userTask.getId());
            List<Integer> validSelected = selected == null
                    ? List.of()
                    : selected.stream().filter(Objects::nonNull).distinct().toList();
            if (validSelected.isEmpty()) {
                throw new BaseBusinessException("节点 [" + nodeLabel + "] 需要选择至少一名审批人");
            }
            if (!ctx.isChooseMultiple() && validSelected.size() != 1) {
                throw new BaseBusinessException("节点 [" + nodeLabel + "] 仅允许选择 1 名审批人");
            }
            List<Integer> allowedIds = listCandidateUsersWithoutApplicant(ctx).stream()
                    .map(UserSelectorVO::getId)
                    .filter(Objects::nonNull)
                    .toList();
            for (Integer userId : validSelected) {
                if (!allowedIds.contains(userId)) {
                    throw new BaseBusinessException("节点 [" + nodeLabel + "] 所选审批人不在候选范围内");
                }
            }
            variables.put(ProcessConstants.VAR_CHOOSE_PREFIX + userTask.getId(), new ArrayList<>(validSelected));
            if (ctx.isMultiInstance()) {
                variables.put(ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + userTask.getId(), null);
            }
        }
        return variables;
    }

    /**
     * 解析流程申请人：Flowable 实例 → businessKey → 业务实例 {@code createBy}
     */
    public String findApplicant(String flowableProcessInstanceId) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null || !StringUtils.hasText(flowableProcessInstanceId)) {
            return null;
        }
        ProcessInstance processInstance = runtimeService.createProcessInstanceQuery()
                .processInstanceId(flowableProcessInstanceId)
                .singleResult();
        if (processInstance == null || !StringUtils.hasText(processInstance.getBusinessKey())) {
            return null;
        }
        try {
            ProcessInstanceDO bizInstance = processInstanceMapper.selectById(Integer.valueOf(processInstance.getBusinessKey()));
            return bizInstance == null ? null : bizInstance.getCreateBy();
        } catch (NumberFormatException e) {
            log.warn("非法流程 businessKey={}", processInstance.getBusinessKey());
            return null;
        }
    }

    private ApprovalContext readContext(String processDefinitionId, String activityId) {
        RepositoryService repositoryService = repositoryServiceProvider.getIfAvailable();
        if (repositoryService == null) {
            return null;
        }
        BpmnModel model = repositoryService.getBpmnModel(processDefinitionId);
        if (model == null) {
            return null;
        }
        if (!(model.getFlowElement(activityId) instanceof UserTask userTask)) {
            return null;
        }
        return ApprovalContext.from(userTask);
    }

    private List<String> sampleRandomly(List<String> pool, BigDecimal randomCount) {
        int size = pool.size();
        int count = randomCount == null ? 1 : randomCount.intValue();
        count = Math.max(1, Math.min(count, size));
        List<String> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled, ThreadLocalRandom.current());
        return new ArrayList<>(shuffled.subList(0, count));
    }

    private List<String> extractChosenUserIds(Object variable) {
        if (!(variable instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        return list.stream()
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
    }

    private List<Integer> parseIntegerIds(List<String> rawIds) {
        if (CollectionUtils.isEmpty(rawIds)) {
            return List.of();
        }
        List<Integer> ids = new ArrayList<>(rawIds.size());
        for (String raw : rawIds) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            try {
                ids.add(Integer.valueOf(raw.trim()));
            } catch (NumberFormatException ignored) {
                log.warn("忽略非法候选 ID: {}", raw);
            }
        }
        return ids;
    }

}
