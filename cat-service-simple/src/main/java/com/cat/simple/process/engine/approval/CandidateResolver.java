package com.cat.simple.process.engine.approval;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.vo.CandidatePoolPreviewVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    private final OrgService orgService;

    /**
     * 选人策略组求值中间结果（供运行时选人、发布校验与画布实时预览同源复用）
     */
    public record PoolEvaluation(
            List<Integer> userIds,
            List<Integer> groupCounts,
            int excludedCount,
            boolean rawUnionEmpty
    ) {
        public static final PoolEvaluation EMPTY = new PoolEvaluation(List.of(), List.of(), 0, true);
    }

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

        List<String> ids = resolvePoolIds(ctx.candidatePool()).stream()
                .map(String::valueOf)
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
     * 展开节点的全部候选用户明细（不含申请人动态规则，按策略组确定性顺序去重）
     */
    public List<UserSelectorVO> listCandidateUsersWithoutApplicant(ApprovalContext ctx) {
        if (ctx == null) {
            return List.of();
        }
        return resolvePoolUsers(ctx.candidatePool());
    }

    /**
     * 按统一选人策略组求值并返回最终命中活跃用户 ID 列表（仅走轻量 ID 映射查询，零多余用户详情/机构路径查询）
     */
    public List<Integer> resolvePoolIds(CandidatePoolRule rule) {
        return evaluatePool(rule).userIds();
    }

    /**
     * 按统一选人策略组求值并返回按最终顺位排好序的用户展示列表（用于下拉选择、抄送留痕等）
     */
    public List<UserSelectorVO> resolvePoolUsers(CandidatePoolRule rule) {
        return loadOrderedUserSelectors(resolvePoolIds(rule));
    }

    /**
     * 画布选人策略组实时预览：返回总人数、各组命中人数、实际排除人数与前 50 名人员明细
     */
    public CandidatePoolPreviewVO previewPool(CandidatePoolRule rule) {
        PoolEvaluation eval = evaluatePool(rule);
        int total = eval.userIds().size();
        boolean truncated = total > CandidatePoolRule.PREVIEW_LIMIT;
        List<Integer> displayIds = truncated
                ? eval.userIds().subList(0, CandidatePoolRule.PREVIEW_LIMIT)
                : eval.userIds();
        return new CandidatePoolPreviewVO(
                total,
                eval.groupCounts(),
                eval.excludedCount(),
                truncated,
                loadOrderedUserSelectors(displayIds));
    }

    /**
     * 统一选人策略组求值核心引擎：
     * <ol>
     *   <li>单次遍历收集全量涉及的用户/角色/部门（含子部门 0 SQL 缓存展开）；</li>
     *   <li>各非空维度最多发起 1 次轻量批量 ID 映射查询（零笛卡尔积、零按组循环 SQL）；</li>
     *   <li>内存按人级 {@code userId} 执行：组内交集（AND）→ 组间保序并集（OR）→ 顶层排除差集（MINUS）。</li>
     * </ol>
     */
    public PoolEvaluation evaluatePool(CandidatePoolRule rule) {
        if (rule == null || rule.isEmpty()) {
            return PoolEvaluation.EMPTY;
        }

        // 1. 单次扫描收集所有待查维度 ID，并一次性批量展开需要含子部门的机构树（单次缓存读取，0 SQL）
        Set<Integer> allUserIds = new LinkedHashSet<>();
        Set<Integer> allRoleIds = new LinkedHashSet<>();
        Set<Integer> allOrgIds = new LinkedHashSet<>();
        Set<Integer> subDeptRoots = new LinkedHashSet<>();

        for (CandidatePoolRule.RuleGroup group : rule.groups()) {
            if (group != null) {
                collectRuleIds(group.rules(), allUserIds, allRoleIds, allOrgIds, subDeptRoots);
            }
        }
        collectRuleIds(rule.excludes(), allUserIds, allRoleIds, allOrgIds, subDeptRoots);

        Map<Integer, List<Integer>> expandedDeptCache = (subDeptRoots.isEmpty() || orgService == null)
                ? Map.of()
                : orgService.mapSubTreeOrgIds(subDeptRoots);
        for (Integer rootDeptId : subDeptRoots) {
            allOrgIds.addAll(expandedDeptCache.getOrDefault(rootDeptId, List.of(rootDeptId)));
        }

        // 2. 各非空维度最多 1 次轻量批量查库（均已过滤已删除用户）
        Set<Integer> activeUserIds = allUserIds.isEmpty()
                ? Set.of()
                : userService.getDisplayNamesByIds(allUserIds).keySet();
        Map<Integer, List<Integer>> roleUserMap = allRoleIds.isEmpty()
                ? Map.of()
                : userService.mapActiveUserIdsByRoleIds(allRoleIds);
        Map<Integer, List<Integer>> orgUserMap = allOrgIds.isEmpty()
                ? Map.of()
                : userService.mapActiveUserIdsByOrgIds(allOrgIds);

        // 3. 组内交集 → 组间保序并集
        LinkedHashSet<Integer> included = new LinkedHashSet<>();
        List<Integer> groupCounts = new ArrayList<>(rule.groups().size());
        for (CandidatePoolRule.RuleGroup group : rule.groups()) {
            if (group == null || group.rules().isEmpty()) {
                groupCounts.add(0);
                continue;
            }
            List<CandidatePoolRule.RuleItem> rules = group.rules();
            int anchorIdx = 0;
            for (int i = 0; i < rules.size(); i++) {
                CandidatePoolRule.RuleItem item = rules.get(i);
                if (item != null && CandidatePoolRule.TYPE_USER.equals(item.type())) {
                    anchorIdx = i;
                    break;
                }
            }
            LinkedHashSet<Integer> groupSet = evalRuleItem(
                    rules.get(anchorIdx), activeUserIds, roleUserMap, orgUserMap, expandedDeptCache);
            for (int i = 0; i < rules.size() && !groupSet.isEmpty(); i++) {
                if (i == anchorIdx) {
                    continue;
                }
                groupSet.retainAll(evalRuleItem(
                        rules.get(i), activeUserIds, roleUserMap, orgUserMap, expandedDeptCache));
            }
            groupCounts.add(groupSet.size());
            included.addAll(groupSet);
        }

        // 4. 顶层排除做严格人级集合差集
        boolean rawUnionEmpty = included.isEmpty();
        int beforeExclude = included.size();
        if (!included.isEmpty() && !rule.excludes().isEmpty()) {
            Set<Integer> excludedIds = new HashSet<>();
            for (CandidatePoolRule.RuleItem ex : rule.excludes()) {
                excludedIds.addAll(evalRuleItem(ex, activeUserIds, roleUserMap, orgUserMap, expandedDeptCache));
            }
            included.removeAll(excludedIds);
        }
        int excludedCount = beforeExclude - included.size();
        return new PoolEvaluation(new ArrayList<>(included), groupCounts, excludedCount, rawUnionEmpty);
    }

    private void collectRuleIds(List<CandidatePoolRule.RuleItem> items,
                                Set<Integer> allUserIds,
                                Set<Integer> allRoleIds,
                                Set<Integer> allOrgIds,
                                Set<Integer> subDeptRoots) {
        for (CandidatePoolRule.RuleItem item : items) {
            if (item == null || item.type() == null || item.ids().isEmpty()) {
                continue;
            }
            switch (item.type()) {
                case CandidatePoolRule.TYPE_USER -> {
                    for (Integer id : item.ids()) {
                        if (id != null && id > 0) {
                            allUserIds.add(id);
                        }
                    }
                }
                case CandidatePoolRule.TYPE_ROLE -> {
                    for (Integer id : item.ids()) {
                        if (id != null && id > 0) {
                            allRoleIds.add(id);
                        }
                    }
                }
                case CandidatePoolRule.TYPE_DEPT -> {
                    boolean includeSub = item.isIncludeSubDept();
                    for (Integer deptId : item.ids()) {
                        if (deptId == null || deptId <= 0) {
                            continue;
                        }
                        if (includeSub) {
                            subDeptRoots.add(deptId);
                        } else {
                            allOrgIds.add(deptId);
                        }
                    }
                }
                default -> {
                }
            }
        }
    }

    private LinkedHashSet<Integer> evalRuleItem(CandidatePoolRule.RuleItem item,
                                                Set<Integer> activeUserIds,
                                                Map<Integer, List<Integer>> roleUserMap,
                                                Map<Integer, List<Integer>> orgUserMap,
                                                Map<Integer, List<Integer>> expandedDeptCache) {
        LinkedHashSet<Integer> matched = new LinkedHashSet<>();
        if (item == null || item.type() == null || item.ids().isEmpty()) {
            return matched;
        }
        switch (item.type()) {
            case CandidatePoolRule.TYPE_USER -> {
                for (Integer id : item.ids()) {
                    if (id != null && id > 0 && activeUserIds.contains(id)) {
                        matched.add(id);
                    }
                }
            }
            case CandidatePoolRule.TYPE_ROLE -> {
                for (Integer roleId : item.ids()) {
                    if (roleId != null && roleId > 0) {
                        matched.addAll(roleUserMap.getOrDefault(roleId, List.of()));
                    }
                }
            }
            case CandidatePoolRule.TYPE_DEPT -> {
                boolean includeSub = item.isIncludeSubDept();
                for (Integer deptId : item.ids()) {
                    if (deptId == null || deptId <= 0) {
                        continue;
                    }
                    if (includeSub) {
                        for (Integer orgId : expandedDeptCache.getOrDefault(deptId, List.of(deptId))) {
                            matched.addAll(orgUserMap.getOrDefault(orgId, List.of()));
                        }
                    } else {
                        matched.addAll(orgUserMap.getOrDefault(deptId, List.of()));
                    }
                }
            }
            default -> {
            }
        }
        return matched;
    }

    private List<UserSelectorVO> loadOrderedUserSelectors(List<Integer> orderedIds) {
        if (CollectionUtils.isEmpty(orderedIds)) {
            return List.of();
        }
        List<UserSelectorVO> loaded = userService.selectorInitByIds(orderedIds);
        if (CollectionUtils.isEmpty(loaded)) {
            return List.of();
        }
        Map<Integer, UserSelectorVO> byId = new HashMap<>(loaded.size());
        for (UserSelectorVO u : loaded) {
            if (u != null && u.getId() != null) {
                byId.putIfAbsent(u.getId(), u);
            }
        }
        List<UserSelectorVO> ordered = new ArrayList<>(orderedIds.size());
        for (Integer id : orderedIds) {
            UserSelectorVO matched = byId.get(id);
            if (matched != null) {
                ordered.add(matched);
            }
        }
        return ordered;
    }

    /**
     * 判断当前任务本次通过后是否将触发离开整个审批节点（供 {@code PassTaskHandler} 与详情页 {@code info} 同源复用）
     */
    public boolean willLeaveNodeOnThisPass(Task task, ApprovalContext ctx, Map<String, Object> processVariables) {
        if (task == null || ctx == null || !ctx.isMultiInstance() || ctx.isOrSign()) {
            return true;
        }
        RuntimeService runtimeService = runtimeServiceProvider == null ? null : runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null || !StringUtils.hasText(task.getExecutionId())) {
            return true;
        }
        int completed = toInt(runtimeService.getVariable(task.getExecutionId(), "nrOfCompletedInstances"));
        int total = toInt(runtimeService.getVariable(task.getExecutionId(), "nrOfInstances"));
        String preKey = ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + task.getTaskDefinitionKey();
        Object rawPre = processVariables != null
                ? processVariables.get(preKey)
                : runtimeService.getVariable(task.getProcessInstanceId(), preKey);
        int preApproved = toInt(rawPre);
        BigDecimal effectiveRate = ctx.supportsPassRate() ? ctx.passRate() : BigDecimal.ONE;
        return isPassRateMet(completed + 1, total, preApproved, effectiveRate);
    }

    /**
     * 解析流程变量中保存的整型用户 ID 列表（供 {@code chooseUnion_} 累选读取与校验共用）
     */
    public static List<Integer> extractChosenIntIds(Object variable) {
        if (!(variable instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        List<Integer> result = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof Number n) {
                result.add(n.intValue());
            } else if (item != null) {
                try {
                    result.add(Integer.valueOf(String.valueOf(item).trim()));
                } catch (NumberFormatException ignored) {
                    // 忽略非法历史数据
                }
            }
        }
        return result.stream().distinct().toList();
    }

    /**
     * 统一校验并构造发起阶段下一跳 {@code PREV_CHOOSE} 节点的流程变量（发起人为唯一决策者，恒触发离开）
     */
    public Map<String, Object> resolveAndValidateChooseVariables(List<UserTask> nextUserTasks,
                                                                 Map<String, List<Integer>> chosenByNode) {
        return resolveAndAccumulateChooseVariables(null, nextUserTasks, chosenByNode, true, false);
    }

    /**
     * 任务通过时按目标节点 {@code chooseMultiPolicy}（{@code last / union}）校验或累选 {@code PREV_CHOOSE} 审批人：
     * <ul>
     *   <li>{@code last}：仅 {@code willLeave == true} 时必填校验并写入 {@code choose_*}；非终签人直接跳过；</li>
     *   <li>{@code union}：非终签人可选提名并去重累存入 {@code chooseUnion_*}；终签人合并校验非空后写入 {@code choose_*} 并清理暂存。</li>
     * </ul>
     */
    public Map<String, Object> resolveAndAccumulateChooseVariables(Task task,
                                                                   List<UserTask> nextUserTasks,
                                                                   Map<String, List<Integer>> chosenByNode,
                                                                   boolean willLeave,
                                                                   boolean isCurrentMultiInstance) {
        Map<String, Object> variables = new HashMap<>();
        if (CollectionUtils.isEmpty(nextUserTasks) || (!willLeave && CollectionUtils.isEmpty(chosenByNode))) {
            return variables;
        }
        RuntimeService runtimeService = (task == null || runtimeServiceProvider == null)
                ? null
                : runtimeServiceProvider.getIfAvailable();
        String procInstId = task == null ? null : task.getProcessInstanceId();
        String currentNodeId = task == null ? null : task.getTaskDefinitionKey();

        for (UserTask nextTask : nextUserTasks) {
            ApprovalContext ctx = ApprovalContext.from(nextTask);
            if (ctx == null || !ctx.isChoose()) {
                continue;
            }
            String nodeLabel = StringUtils.hasText(nextTask.getName()) ? nextTask.getName() : nextTask.getId();
            List<Integer> validSelected = extractValidSelected(chosenByNode, nextTask.getId());

            if (ctx.isChooseMultiUnion()) {
                if (!willLeave && validSelected.isEmpty()) {
                    continue;
                }
                if (!validSelected.isEmpty()) {
                    validateSelectionCountAndPool(ctx, nodeLabel, validSelected);
                }
                String unionKey = ProcessConstants.VAR_CHOOSE_UNION_PREFIX + currentNodeId + "_" + nextTask.getId();
                List<Integer> existing = (runtimeService != null && StringUtils.hasText(procInstId))
                        ? extractChosenIntIds(runtimeService.getVariable(procInstId, unionKey))
                        : List.of();
                Set<Integer> mergedSet = new LinkedHashSet<>(existing);
                mergedSet.addAll(validSelected);
                List<Integer> merged = new ArrayList<>(mergedSet);

                if (willLeave) {
                    if (merged.isEmpty()) {
                        throw new BaseBusinessException("节点 [" + nodeLabel + "] 需要选择至少一名审批人");
                    }
                    variables.put(ProcessConstants.VAR_CHOOSE_PREFIX + nextTask.getId(), merged);
                    if (ctx.isMultiInstance()) {
                        variables.put(ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + nextTask.getId(), null);
                    }
                    if (runtimeService != null && StringUtils.hasText(procInstId) && !existing.isEmpty()) {
                        runtimeService.removeVariable(procInstId, unionKey);
                    }
                } else if (runtimeService != null && StringUtils.hasText(procInstId)) {
                    runtimeService.setVariable(procInstId, unionKey, merged);
                }
            } else {
                if (!willLeave) {
                    continue;
                }
                if (validSelected.isEmpty()) {
                    if (isCurrentMultiInstance && hasPreviousCompletion(runtimeService, task)) {
                        throw new BaseBusinessException(
                                "其他会签人已完成审批，您当前为本节点最终审批人，请刷新页面后选择下一节点审批人");
                    }
                    throw new BaseBusinessException("节点 [" + nodeLabel + "] 需要选择至少一名审批人");
                }
                validateSelectionCountAndPool(ctx, nodeLabel, validSelected);
                variables.put(ProcessConstants.VAR_CHOOSE_PREFIX + nextTask.getId(), new ArrayList<>(validSelected));
                if (ctx.isMultiInstance()) {
                    variables.put(ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + nextTask.getId(), null);
                }
            }
        }
        return variables;
    }

    private List<Integer> extractValidSelected(Map<String, List<Integer>> chosenByNode, String nodeId) {
        List<Integer> selected = chosenByNode == null ? null : chosenByNode.get(nodeId);
        return selected == null
                ? List.of()
                : selected.stream().filter(Objects::nonNull).distinct().toList();
    }

    private void validateSelectionCountAndPool(ApprovalContext ctx, String nodeLabel, List<Integer> validSelected) {
        if (!ctx.isChooseMultiple() && validSelected.size() != 1) {
            throw new BaseBusinessException("节点 [" + nodeLabel + "] 仅允许选择 1 名审批人");
        }
        Set<Integer> allowedIds = new HashSet<>(resolvePoolIds(ctx.candidatePool()));
        for (Integer userId : validSelected) {
            if (!allowedIds.contains(userId)) {
                throw new BaseBusinessException("节点 [" + nodeLabel + "] 所选审批人不在候选范围内");
            }
        }
    }

    private boolean hasPreviousCompletion(RuntimeService runtimeService, Task task) {
        if (runtimeService == null || task == null || !StringUtils.hasText(task.getExecutionId())) {
            return false;
        }
        return toInt(runtimeService.getVariable(task.getExecutionId(), "nrOfCompletedInstances")) > 0;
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

}
