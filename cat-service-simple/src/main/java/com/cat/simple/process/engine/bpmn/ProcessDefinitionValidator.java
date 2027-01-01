package com.cat.simple.process.engine.bpmn;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.gateway.GatewayConditionValidator;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.enums.BackAssigneePolicyEnum;
import com.cat.simple.process.enums.BackReturnStrategyEnum;
import com.cat.simple.process.enums.BackTypeEnum;
import com.cat.simple.process.enums.MultiInstanceBackPolicyEnum;
import com.cat.simple.process.enums.ParallelBackPolicyEnum;
import com.cat.simple.process.enums.ProcessCategoryEnum;
import com.cat.simple.process.enums.TaskAssigneeScopeEnum;
import com.cat.simple.process.model.designer.DesignerEdge;
import com.cat.simple.process.model.designer.DesignerNode;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.delegate.JavaDelegate;
import org.flowable.engine.impl.delegate.ActivityBehavior;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.cat.simple.process.enums.ExtensionElementEnum.*;

/**
 * 流程定义发布全量强校验器（{@code POST /processDefinition/validate} 与 {@code POST /processDefinition/deploy} 同源复用）
 */
@Component
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class ProcessDefinitionValidator {

    private static final Set<String> ALLOWED_DELEGATE_NAMES = ProcessConstants.DELEGATE_EXPRESSION_OPTIONS.stream()
            .map(opt -> String.valueOf(opt.getKey()))
            .collect(Collectors.toUnmodifiableSet());

    private final BpmnModelBuilder bpmnModelBuilder;
    private final BpmnValidator bpmnValidator;
    private final GatewayConditionValidator gatewayConditionValidator;
    private final CandidateResolver candidateResolver;
    private final DynamicFormService dynamicFormService;
    private final ApplicationContext applicationContext;

    /**
     * 校验结果与 BPMN 编译产物（供发布复用，避免重复编译）
     */
    public record ValidationOutcome(ProcessValidationResultVO result, BpmnBuildResult buildResult) {
    }

    /**
     * 全量校验流程定义是否满足发布条件（只读，不落库）
     */
    public ValidationOutcome validate(String processKey,
                                      String processName,
                                      String processCategory,
                                      String processDescription,
                                      RawData rawData,
                                      ProcessDefinitionFormDO globalForm) {
        List<ProcessValidationIssueVO> errors = new ArrayList<>();
        List<ProcessValidationIssueVO> warnings = new ArrayList<>();

        if (!StringUtils.hasText(processName)) {
            errors.add(ProcessValidationIssueVO.global("processName", "流程名称不能为空"));
        }
        if (ProcessCategoryEnum.of(processCategory) == null) {
            errors.add(ProcessValidationIssueVO.global("processCategory", "流程分类不合法: " + processCategory));
        }

        // 校验全局表单绑定并一次性加载有效字段键集合
        boolean hasGlobalForm = globalForm != null && StringUtils.hasText(globalForm.getFormId());
        boolean globalFormValid = false;
        Set<String> validFormFieldKeys = Collections.emptySet();
        if (hasGlobalForm) {
            String formId = globalForm.getFormId().trim();
            String formVersion = globalForm.getFormVersion();
            if (!StringUtils.hasText(formVersion)) {
                errors.add(ProcessValidationIssueVO.global("globalFormBinding", "绑定的动态表单版本不能为空"));
            } else if (ProcessConstants.VERSION_DRAFT.equals(formVersion)) {
                errors.add(ProcessValidationIssueVO.global("globalFormBinding", "禁止绑定草稿(DRAFT)版本的动态表单"));
            } else {
                try {
                    dynamicFormService.assertPublishedVersionExists(formId, formVersion);
                    validFormFieldKeys = dynamicFormService.listFieldsByVersion(formId, formVersion).stream()
                            .map(DynamicFormFieldVO::getFieldId)
                            .filter(StringUtils::hasText)
                            .collect(Collectors.toSet());
                    globalFormValid = true;
                } catch (BaseBusinessException e) {
                    errors.add(ProcessValidationIssueVO.global("globalFormBinding", e.getMessage()));
                }
            }
        }

        if (rawData == null || CollectionUtils.isEmpty(rawData.getNodes())) {
            errors.add(ProcessValidationIssueVO.global("topology", "流程画布节点不能为空"));
            return new ValidationOutcome(ProcessValidationResultVO.of(errors, warnings), null);
        }

        // 预扫描画布节点与连线：校验节点类型白名单，构建展示名映射、用户任务集与不可逆节点集
        Map<String, String> nodeNames = new HashMap<>();
        Map<String, String> edgeNames = new HashMap<>();
        Set<String> userTaskIds = new HashSet<>();
        Set<String> irreversibleNodeIds = new HashSet<>();

        for (DesignerNode node : rawData.getNodes()) {
            if (node == null) {
                errors.add(ProcessValidationIssueVO.global("topology", "画布包含空节点项"));
                continue;
            }
            String nodeLabel = resolveNodeLabel(node);
            if (StringUtils.hasText(node.getId())) {
                nodeNames.putIfAbsent(node.getId(), nodeLabel);
            }
            if (!StringUtils.hasText(node.getType()) || !ProcessConstants.SUPPORTED_NODE_TYPES.contains(node.getType())) {
                errors.add(ProcessValidationIssueVO.node(node.getId(), nodeLabel, "topology",
                        "节点 [" + nodeLabel + "] 类型不受支持: " + node.getType()));
            } else if ("userTask".equals(node.getType()) && StringUtils.hasText(node.getId())) {
                userTaskIds.add(node.getId());
                Map<String, Object> nodeData = node.getData() == null ? Collections.emptyMap() : node.getData();
                if (Boolean.FALSE.equals(ApprovalContext.parseFlexibleBoolean(nodeData.get(BACK_TARGET_ALLOWED.getCode())))) {
                    irreversibleNodeIds.add(node.getId());
                }
            }
        }

        if (!CollectionUtils.isEmpty(rawData.getEdges())) {
            for (DesignerEdge edge : rawData.getEdges()) {
                if (edge != null && StringUtils.hasText(edge.getId())) {
                    edgeNames.putIfAbsent(edge.getId(), resolveEdgeLabel(edge));
                }
            }
        }

        // 编译 BPMN 模型并执行拓扑 + Flowable 原生校验
        String effectiveKey = StringUtils.hasText(processKey) ? processKey : ProcessConstants.PROCESS_KEY_PREFIX + "preview";
        BpmnBuildResult buildResult = bpmnModelBuilder.build(
                effectiveKey, processName, processDescription, rawData, globalFormValid ? globalForm : null);
        errors.addAll(bpmnValidator.collectIssues(buildResult.bpmnModel()));

        // 逐节点校验业务配置
        BpmnModel compiledModel = buildResult.bpmnModel();
        for (DesignerNode node : rawData.getNodes()) {
            if (node == null || !StringUtils.hasText(node.getId()) || !StringUtils.hasText(node.getType())) {
                continue;
            }
            Map<String, Object> data = node.getData() == null ? Collections.emptyMap() : node.getData();
            String nodeName = nodeNames.getOrDefault(node.getId(), node.getId());
            switch (node.getType()) {
                case "startEvent" -> {
                    validateStartCopy(node.getId(), nodeName, data, errors);
                    validateNodeFormAndPermissions(
                            node.getId(), nodeName, data, hasGlobalForm, globalFormValid, validFormFieldKeys, errors);
                }
                case "userTask" -> {
                    validateUserTask(node.getId(), nodeName, data, nodeNames, userTaskIds,
                            irreversibleNodeIds, compiledModel, errors, warnings);
                    validateNodeFormAndPermissions(
                            node.getId(), nodeName, data, hasGlobalForm, globalFormValid, validFormFieldKeys, errors);
                }
                case "serviceTask" -> validateServiceTask(node.getId(), nodeName, data, errors);
                case "ccNode" -> validateCcNode(node.getId(), nodeName, data, errors, warnings);
                default -> {
                }
            }
        }

        // 全量校验分叉排他/包容网关条件（当全局表单本身已报无效错误时，避免对 FORM_FIELD 重复误报“未绑定”）
        String gatewayFormId = globalFormValid ? globalForm.getFormId().trim() : null;
        String gatewayFormVersion = globalFormValid ? globalForm.getFormVersion() : null;
        if (!hasGlobalForm || globalFormValid) {
            gatewayConditionValidator.collectIssues(
                    buildResult.gatewayConditions(), nodeNames, edgeNames, gatewayFormId, gatewayFormVersion,
                    errors, warnings);
        }

        return new ValidationOutcome(ProcessValidationResultVO.of(errors, warnings), buildResult);
    }

    private void validateUserTask(String nodeId,
                                  String nodeName,
                                  Map<String, Object> data,
                                  Map<String, String> nodeNames,
                                  Set<String> userTaskIds,
                                  Set<String> irreversibleNodeIds,
                                  BpmnModel bpmnModel,
                                  List<ProcessValidationIssueVO> errors,
                                  List<ProcessValidationIssueVO> warnings) {
        if (!StringUtils.hasText(asString(data.get("label")))) {
            warnings.add(ProcessValidationIssueVO.node(nodeId, nodeName, "label",
                    "用户任务 [" + nodeName + "] 未填写节点名称"));
        }

        // 1. 审批人分配策略、办理模式与合法正交组合校验
        String rawStrategy = asString(data.get(ASSIGNEE_STRATEGY.getCode()));
        AssigneeStrategyEnum strategy = AssigneeStrategyEnum.of(rawStrategy);
        if (strategy == null) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, ASSIGNEE_STRATEGY.getCode(),
                    "节点 [" + nodeName + "] 必须配置合法的审批人分配策略"));
        }
        String rawMode = asString(data.get(APPROVAL_MODE.getCode()));
        ApprovalModeEnum mode = ApprovalModeEnum.of(rawMode);
        if (mode == null) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, APPROVAL_MODE.getCode(),
                    "节点 [" + nodeName + "] 必须配置合法的审批办理模式"));
        } else if (strategy != null && !strategy.supports(mode)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, APPROVAL_MODE.getCode(),
                    "节点 [" + nodeName + "] 审批人分配策略 [" + strategy.getDescription()
                            + "] 不支持办理模式 [" + mode.getDescription() + "]"));
        }

        // 2. 候选池配置（预留 candidateGroups 未启用前明确报错，避免静默丢失）
        List<String> groups = splitCsv(asString(data.get(CANDIDATE_GROUPS.getCode())));
        if (!groups.isEmpty()) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, CANDIDATE_USERS.getCode(),
                    "节点 [" + nodeName + "] 暂未启用用户组功能，请改用候选用户、角色或部门"));
        }

        int candidatePoolSize = -1;
        if (strategy != null && strategy.requiresCandidatePool()) {
            List<String> users = splitCsv(asString(data.get(CANDIDATE_USERS.getCode())));
            List<String> roles = splitCsv(asString(data.get(CANDIDATE_ROLES.getCode())));
            List<String> depts = splitCsv(asString(data.get(CANDIDATE_DEPTS.getCode())));
            if (users.isEmpty() && roles.isEmpty() && depts.isEmpty()) {
                if (groups.isEmpty()) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, CANDIDATE_USERS.getCode(),
                            "节点 [" + nodeName + "] 未配置候选审批人、角色或部门"));
                }
            } else if (!allPositiveIntegers(users) || !allPositiveIntegers(roles) || !allPositiveIntegers(depts)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, CANDIDATE_USERS.getCode(),
                        "节点 [" + nodeName + "] 候选审批人/角色/部门 ID 必须为正整数"));
            } else {
                ApprovalContext ctx = new ApprovalContext(
                        strategy, mode, null, users, roles, List.of(), depts,
                        BigDecimal.ONE, BigDecimal.ONE, List.of(), null, null, null);
                candidatePoolSize = candidateResolver.listCandidateUsersWithoutApplicant(ctx).size();
                if (candidatePoolSize == 0) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, CANDIDATE_USERS.getCode(),
                            "节点 [" + nodeName + "] 候选配置解析后无有效审批人"));
                } else if (strategy == AssigneeStrategyEnum.SPECIFIED
                        && mode == ApprovalModeEnum.SINGLE
                        && candidatePoolSize > 1) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, CANDIDATE_USERS.getCode(),
                            "节点 [" + nodeName + "] 单人审批仅允许解析出 1 名办理人，当前候选范围解析出 "
                                    + candidatePoolSize + " 人，请调整候选范围或切换办理模式"));
                } else if (strategy == AssigneeStrategyEnum.SPECIFIED
                        && mode == ApprovalModeEnum.SEQUENTIAL_COUNTERSIGN
                        && (!roles.isEmpty() || !depts.isEmpty())) {
                    warnings.add(ProcessValidationIssueVO.node(nodeId, nodeName, CANDIDATE_USERS.getCode(),
                            "节点 [" + nodeName + "] 顺序会签配置了角色或部门，组内多人将按用户 ID 顺序依次审批；如需严格指定先后顺序，建议直接指定用户或改用上一节点指定"));
                }
            }
        }

        // 2.1 上一节点指定的多前置聚合策略 chooseMultiPolicy（仅 prev_choose 校验，single 禁止 union）
        if (strategy == AssigneeStrategyEnum.PREV_CHOOSE) {
            String rawChooseMultiPolicy = asString(data.get(CHOOSE_MULTI_POLICY.getCode()));
            if (StringUtils.hasText(rawChooseMultiPolicy)) {
                String trimmedPolicy = rawChooseMultiPolicy.trim();
                if (!ProcessConstants.CHOOSE_MULTI_LAST.equals(trimmedPolicy)
                        && !ProcessConstants.CHOOSE_MULTI_UNION.equals(trimmedPolicy)) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, CHOOSE_MULTI_POLICY.getCode(),
                            "节点 [" + nodeName + "] 多前置指定聚合策略不合法: " + rawChooseMultiPolicy));
                } else if (ProcessConstants.CHOOSE_MULTI_UNION.equals(trimmedPolicy)
                        && mode == ApprovalModeEnum.SINGLE) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, CHOOSE_MULTI_POLICY.getCode(),
                            "节点 [" + nodeName + "] 单人审批不支持多前置汇总取并集，请改用终签人决定(last)"));
                }
            }
        }

        // 3. 会签通过率 passRate（仅并行会签支持，留空默认 1.00，填写则须 0 < passRate <= 1）
        if (mode != null && mode.supportsPassRate()) {
            String rawPassRate = asString(data.get(PASS_RATE.getCode()));
            if (StringUtils.hasText(rawPassRate)) {
                try {
                    BigDecimal rate = new BigDecimal(rawPassRate.trim());
                    if (rate.compareTo(BigDecimal.ZERO) <= 0 || rate.compareTo(BigDecimal.ONE) > 0) {
                        errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "passRate",
                                "节点 [" + nodeName + "] 会签通过率必须在 (0, 1] 范围内"));
                    }
                } catch (NumberFormatException e) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "passRate",
                            "节点 [" + nodeName + "] 会签通过率格式不合法: " + rawPassRate));
                }
            }
        }

        // 4. 随机人数 randomCount（仅 random + 多人模式）
        if (strategy == AssigneeStrategyEnum.RANDOM && mode != null && mode.isMultiInstance()) {
            String rawRandomCount = asString(data.get(RANDOM_COUNT.getCode()));
            Integer count = parsePositiveInt(rawRandomCount);
            if (count == null) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "randomCount",
                        "节点 [" + nodeName + "] 随机人数必须为大于 0 的整数"));
            } else if (candidatePoolSize > 0 && count > candidatePoolSize) {
                warnings.add(ProcessValidationIssueVO.node(nodeId, nodeName, "randomCount",
                        "节点 [" + nodeName + "] 随机人数(" + count + ")大于当前候选池实际人数("
                                + candidatePoolSize + ")，运行时将按 " + candidatePoolSize + " 人执行"));
            }
        }

        // 5. 自审自动通过 autoApproveIfSelf（applyNode 禁止开启）
        Object rawAuto = data.get(AUTO_APPROVE_IF_SELF.getCode());
        if (rawAuto != null && !(rawAuto instanceof Boolean)) {
            String autoStr = String.valueOf(rawAuto).trim();
            if (!autoStr.isEmpty() && !"0".equals(autoStr) && !"1".equals(autoStr)
                    && !"true".equalsIgnoreCase(autoStr) && !"false".equalsIgnoreCase(autoStr)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "autoApproveIfSelf",
                        "节点 [" + nodeName + "] 自审自动通过配置不合法: " + autoStr));
            }
        }
        if (ProcessConstants.SPECIAL_NODE_APPLY.equals(nodeId)
                && Boolean.TRUE.equals(ApprovalContext.parseFlexibleBoolean(rawAuto))) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "autoApproveIfSelf",
                    "申请人节点 [" + nodeName + "] 仅在发起时自动通过，禁止开启自审自动通过"));
        }

        // 6. 操作按钮 actionButtons（必填且须含 pass，仅允许 pass / back / reject / transfer / delegate / copy / add_sign）
        List<String> buttons = splitCsv(asString(data.get(ACTION_BUTTONS.getCode())));
        List<String> invalidButtons = buttons.stream()
                .filter(b -> !ProcessConstants.VALID_ACTION_BUTTONS.contains(b))
                .toList();
        if (!invalidButtons.isEmpty()) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "actionButtons",
                    "节点 [" + nodeName + "] 存在不支持的操作按钮: " + String.join(", ", invalidButtons)));
        }
        if (!buttons.contains(ProcessConstants.ACTION_BUTTON_PASS)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "actionButtons",
                    "节点 [" + nodeName + "] 操作按钮必须包含通过(pass)"));
        }
        if (ProcessConstants.SPECIAL_NODE_APPLY.equals(nodeId)
                && (buttons.contains(ProcessConstants.ACTION_BUTTON_TRANSFER)
                || buttons.contains(ProcessConstants.ACTION_BUTTON_DELEGATE)
                || buttons.contains(ProcessConstants.ACTION_BUTTON_ADD_SIGN))) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "actionButtons",
                    "申请人节点 [" + nodeName + "] 禁止配置转办、委派或加签按钮"));
        }

        // 6.1 转办 / 委派 / 抄送 / 加签选人范围与独立候选池校验（仅开启对应按钮时校验）
        if (buttons.contains(ProcessConstants.ACTION_BUTTON_TRANSFER)) {
            validateActionScope(nodeId, nodeName, strategy, data, "转办",
                    TRANSFER_SCOPE.getCode(), TRANSFER_USERS.getCode(), TRANSFER_ROLES.getCode(),
                    TRANSFER_GROUPS.getCode(), TRANSFER_DEPTS.getCode(), errors);
        }
        if (buttons.contains(ProcessConstants.ACTION_BUTTON_DELEGATE)) {
            validateActionScope(nodeId, nodeName, strategy, data, "委派",
                    DELEGATE_SCOPE.getCode(), DELEGATE_USERS.getCode(), DELEGATE_ROLES.getCode(),
                    DELEGATE_GROUPS.getCode(), DELEGATE_DEPTS.getCode(), errors);
        }
        if (buttons.contains(ProcessConstants.ACTION_BUTTON_COPY)) {
            validateActionScope(nodeId, nodeName, strategy, data, "抄送",
                    COPY_SCOPE.getCode(), COPY_USERS.getCode(), COPY_ROLES.getCode(),
                    COPY_GROUPS.getCode(), COPY_DEPTS.getCode(), errors);
        }
        if (buttons.contains(ProcessConstants.ACTION_BUTTON_ADD_SIGN)) {
            validateActionScope(nodeId, nodeName, strategy, data, "加签",
                    ADD_SIGN_SCOPE.getCode(), ADD_SIGN_USERS.getCode(), ADD_SIGN_ROLES.getCode(),
                    ADD_SIGN_GROUPS.getCode(), ADD_SIGN_DEPTS.getCode(), errors);
        }

        // 7. 驳回与增强配置校验
        validateFlexibleBooleanField(nodeId, nodeName, BACK_TARGET_ALLOWED.getCode(),
                "允许作为退回目标", data.get(BACK_TARGET_ALLOWED.getCode()), errors);
        validateFlexibleBooleanField(nodeId, nodeName, BACK_GATEWAY_GUARD.getCode(),
                "直返网关防绕过开关", data.get(BACK_GATEWAY_GUARD.getCode()), errors);

        if (mode != null && mode.isCountersign()) {
            String rawMiBackPolicy = asString(data.get(BACK_MULTI_INSTANCE_POLICY.getCode()));
            if (StringUtils.hasText(rawMiBackPolicy) && MultiInstanceBackPolicyEnum.of(rawMiBackPolicy.trim()) == null) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, BACK_MULTI_INSTANCE_POLICY.getCode(),
                        "节点 [" + nodeName + "] 会签退回重审粒度配置不合法: " + rawMiBackPolicy));
            }
        }

        String rawBackPolicy = asString(data.get(BACK_ASSIGNEE_POLICY.getCode()));
        if (StringUtils.hasText(rawBackPolicy) && BackAssigneePolicyEnum.of(rawBackPolicy.trim()) == null) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "backAssigneePolicy",
                    "节点 [" + nodeName + "] 回退后任务分配策略不合法: " + rawBackPolicy));
        }
        String rawReturnStrategy = asString(data.get(BACK_RETURN_STRATEGY.getCode()));
        if (StringUtils.hasText(rawReturnStrategy) && BackReturnStrategyEnum.of(rawReturnStrategy.trim()) == null) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, BACK_RETURN_STRATEGY.getCode(),
                    "节点 [" + nodeName + "] 重提后流转策略不合法: " + rawReturnStrategy));
        }
        String rawParallelPolicy = asString(data.get(BACK_PARALLEL_POLICY.getCode()));
        ParallelBackPolicyEnum parallelPolicy = ParallelBackPolicyEnum.COLLAPSE_ALL;
        if (StringUtils.hasText(rawParallelPolicy)) {
            ParallelBackPolicyEnum parsedParallel = ParallelBackPolicyEnum.of(rawParallelPolicy.trim());
            if (parsedParallel == null) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, BACK_PARALLEL_POLICY.getCode(),
                        "节点 [" + nodeName + "] 并行分支退回粒度不合法: " + rawParallelPolicy));
            } else {
                parallelPolicy = parsedParallel;
            }
        }

        String rawBackType = asString(data.get(BACK_TYPE.getCode()));
        boolean hasBackButton = buttons.contains(ProcessConstants.ACTION_BUTTON_BACK);
        if (hasBackButton && !StringUtils.hasText(rawBackType)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "backType",
                    "节点 [" + nodeName + "] 已开启驳回按钮，必须配置驳回方式"));
        }

        Set<String> strictUpstreamAll = Set.of();
        Set<String> strictUpstreamWithoutIrreversible = Set.of();
        BpmnModelGetter.ParallelBranchScope currentBranchScope = null;
        boolean currentBranchOnly = false;
        if (hasBackButton || StringUtils.hasText(rawBackType)) {
            strictUpstreamAll = BpmnModelGetter.resolveStrictUpstreamNodeIds(bpmnModel, nodeId);
            strictUpstreamWithoutIrreversible = BpmnModelGetter.collectStrictUpstreamUserTasksWithoutIrreversible(bpmnModel, nodeId);
            currentBranchScope = BpmnModelGetter.resolveParallelBranchScope(bpmnModel, nodeId);
            currentBranchOnly = parallelPolicy == ParallelBackPolicyEnum.CURRENT_BRANCH_ONLY && currentBranchScope != null;

            if (hasBackButton) {
                Set<String> parallelSafeTargets = new HashSet<>();
                for (String t : strictUpstreamWithoutIrreversible) {
                    if (BpmnModelGetter.checkParallelTargetSafe(bpmnModel, nodeId, t)) {
                        parallelSafeTargets.add(t);
                    }
                }
                if (parallelSafeTargets.isEmpty()) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "actionButtons",
                            "节点 [" + nodeName + "] 上游不存在合法的可退回用户任务（可能为首节点、未从开始节点连通、受不可逆节点截断或受并行块边界限制），不能开启驳回按钮"));
                } else if (currentBranchOnly) {
                    Set<String> branchNodes = currentBranchScope.branchNodeIds();
                    boolean hasInBranchTarget = parallelSafeTargets.stream().anyMatch(branchNodes::contains);
                    if (!hasInBranchTarget) {
                        errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, BACK_PARALLEL_POLICY.getCode(),
                                "节点 [" + nodeName + "] 配置了仅限同分支退回，但当前并行分支内不存在可退回的前置用户任务"));
                    }
                }
            }
        }

        if (StringUtils.hasText(rawBackType)) {
            BackTypeEnum backType = BackTypeEnum.of(rawBackType.trim());
            if (backType == null) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "backType",
                        "节点 [" + nodeName + "] 驳回方式不合法: " + rawBackType));
            } else if (backType == BackTypeEnum.SPECIFIC) {
                String backNodeId = asString(data.get(BACK_NODE_ID.getCode()));
                if (!StringUtils.hasText(backNodeId)) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "backNodeId",
                            "节点 [" + nodeName + "] 驳回方式为指定节点时，必须选择目标节点"));
                } else {
                    validateBackTargetCandidate(nodeId, nodeName, backNodeId.trim(), "backNodeId", "固定驳回目标",
                            nodeNames, userTaskIds, irreversibleNodeIds, bpmnModel,
                            strictUpstreamAll, strictUpstreamWithoutIrreversible, currentBranchScope, currentBranchOnly, errors);
                }
            } else if (backType == BackTypeEnum.CHOOSE) {
                List<String> candidateIds = parseIdList(data.get(BACK_CANDIDATE_NODE_IDS.getCode()));
                for (String candId : candidateIds) {
                    validateBackTargetCandidate(nodeId, nodeName, candId, BACK_CANDIDATE_NODE_IDS.getCode(), "自选退回白名单节点",
                            nodeNames, userTaskIds, irreversibleNodeIds, bpmnModel,
                            strictUpstreamAll, strictUpstreamWithoutIrreversible, currentBranchScope, currentBranchOnly, errors);
                }
            }
        }
    }

    private void validateStartCopy(String nodeId,
                                   String nodeName,
                                   Map<String, Object> data,
                                   List<ProcessValidationIssueVO> errors) {
        Object rawAllowCopy = data.get(ALLOW_COPY.getCode());
        validateFlexibleBooleanField(nodeId, nodeName, ALLOW_COPY.getCode(), "发起抄送开关", rawAllowCopy, errors);
        if (!Boolean.TRUE.equals(ApprovalContext.parseFlexibleBoolean(rawAllowCopy))) {
            return;
        }
        validateActionScope(nodeId, nodeName, null, data, "抄送",
                COPY_SCOPE.getCode(), COPY_USERS.getCode(), COPY_ROLES.getCode(),
                COPY_GROUPS.getCode(), COPY_DEPTS.getCode(), errors);
    }

    private void validateCcNode(String nodeId,
                                String nodeName,
                                Map<String, Object> data,
                                List<ProcessValidationIssueVO> errors,
                                List<ProcessValidationIssueVO> warnings) {
        if (!StringUtils.hasText(asString(data.get("label")))) {
            warnings.add(ProcessValidationIssueVO.node(nodeId, nodeName, "label",
                    "抄送节点 [" + nodeName + "] 未填写节点名称"));
        }
        validateSpecifiedUserPool(nodeId, nodeName, data, "抄送节点",
                CC_USERS.getCode(), CC_ROLES.getCode(), CC_GROUPS.getCode(), CC_DEPTS.getCode(), errors);
    }

    private void validateActionScope(String nodeId,
                                     String nodeName,
                                     AssigneeStrategyEnum strategy,
                                     Map<String, Object> data,
                                     String actionLabel,
                                     String scopeField,
                                     String usersField,
                                     String rolesField,
                                     String groupsField,
                                     String deptsField,
                                     List<ProcessValidationIssueVO> errors) {
        String rawScope = asString(data.get(scopeField));
        TaskAssigneeScopeEnum scope = TaskAssigneeScopeEnum.ALL;
        if (StringUtils.hasText(rawScope)) {
            TaskAssigneeScopeEnum parsed = TaskAssigneeScopeEnum.of(rawScope);
            if (parsed == null) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, scopeField,
                        "节点 [" + nodeName + "] " + actionLabel + "选人范围不合法: " + rawScope));
                return;
            }
            scope = parsed;
        }
        if (scope == TaskAssigneeScopeEnum.CANDIDATE_POOL) {
            if (strategy == null) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, scopeField,
                        "开始节点 [" + nodeName + "] " + actionLabel + "范围不能选择当前节点候选范围"));
                return;
            }
            if (strategy == AssigneeStrategyEnum.APPLICANT_SELF) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, scopeField,
                        "节点 [" + nodeName + "] 分配策略为申请人本人时，" + actionLabel + "范围不能选择当前节点候选范围"));
                return;
            }
        }
        if (scope != TaskAssigneeScopeEnum.SPECIFIED) {
            return;
        }
        validateSpecifiedUserPool(nodeId, nodeName, data, actionLabel + "指定范围",
                usersField, rolesField, groupsField, deptsField, errors);
    }

    private void validateSpecifiedUserPool(String nodeId,
                                           String nodeName,
                                           Map<String, Object> data,
                                           String poolDesc,
                                           String usersField,
                                           String rolesField,
                                           String groupsField,
                                           String deptsField,
                                           List<ProcessValidationIssueVO> errors) {
        List<String> groups = parseIdList(data.get(groupsField));
        if (!groups.isEmpty()) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, usersField,
                    "节点 [" + nodeName + "] " + poolDesc + "暂未启用用户组功能，请改用指定用户、角色或部门"));
        }
        List<String> users = parseIdList(data.get(usersField));
        List<String> roles = parseIdList(data.get(rolesField));
        List<String> depts = parseIdList(data.get(deptsField));
        if (users.isEmpty() && roles.isEmpty() && depts.isEmpty()) {
            if (groups.isEmpty()) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, usersField,
                        "节点 [" + nodeName + "] " + poolDesc + "必须配置用户、角色或部门"));
            }
        } else if (!allPositiveIntegers(users) || !allPositiveIntegers(roles) || !allPositiveIntegers(depts)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, usersField,
                    "节点 [" + nodeName + "] " + poolDesc + "用户/角色/部门 ID 必须为正整数"));
        } else if (candidateResolver.resolveCandidatePool(users, roles, depts).isEmpty()) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, usersField,
                    "节点 [" + nodeName + "] " + poolDesc + "解析后无有效用户"));
        }
    }

    private void validateBackTargetCandidate(String nodeId,
                                             String nodeName,
                                             String targetId,
                                             String field,
                                             String targetDesc,
                                             Map<String, String> nodeNames,
                                             Set<String> userTaskIds,
                                             Set<String> irreversibleNodeIds,
                                             BpmnModel bpmnModel,
                                             Set<String> strictUpstreamAll,
                                             Set<String> strictUpstreamWithoutIrreversible,
                                             BpmnModelGetter.ParallelBranchScope currentBranchScope,
                                             boolean currentBranchOnly,
                                             List<ProcessValidationIssueVO> errors) {
        String targetLabel = nodeNames.getOrDefault(targetId, targetId);
        if (targetId.equals(nodeId)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                    "节点 [" + nodeName + "] " + targetDesc + "不能指向自身"));
        } else if (!userTaskIds.contains(targetId)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                    "节点 [" + nodeName + "] " + targetDesc + " [" + targetId + "] 不存在或非用户任务"));
        } else if (irreversibleNodeIds.contains(targetId)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                    "节点 [" + nodeName + "] " + targetDesc + " [" + targetLabel + "] 已设为不可逆节点，禁止退回"));
        } else if (!strictUpstreamWithoutIrreversible.contains(targetId)) {
            if (strictUpstreamAll.contains(targetId)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                        "节点 [" + nodeName + "] " + targetDesc + " [" + targetLabel + "] 的上游路径必经不可逆节点，无法退回"));
            } else {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                        "节点 [" + nodeName + "] " + targetDesc + " [" + targetLabel + "] 不在当前节点的严格前置上游路径中"));
            }
        } else if (!BpmnModelGetter.checkParallelTargetSafe(bpmnModel, nodeId, targetId)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                    "节点 [" + nodeName + "] " + targetDesc + " [" + targetLabel + "] 位于并行/包容分支内部，禁止从并行汇合后或跨分支退回"));
        } else if (currentBranchOnly && !currentBranchScope.branchNodeIds().contains(targetId)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                    "节点 [" + nodeName + "] 配置了仅限同分支退回，" + targetDesc + " [" + targetLabel + "] 不能跨过并行分叉网关"));
        }
    }

    private void validateServiceTask(String nodeId,
                                     String nodeName,
                                     Map<String, Object> data,
                                     List<ProcessValidationIssueVO> errors) {
        String rawExpr = asString(data.get(ProcessConstants.SERVICE_TASK_DELEGATE_EXPRESSION));
        if (!StringUtils.hasText(rawExpr)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "delegateExpression",
                    "服务任务 [" + nodeName + "] 必须配置委托表达式"));
        } else {
            String beanName = extractDelegateBeanName(rawExpr);
            if (!ALLOWED_DELEGATE_NAMES.contains(beanName)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "delegateExpression",
                        "服务任务 [" + nodeName + "] 委托表达式不在允许白名单内: " + rawExpr));
            } else if (applicationContext != null) {
                if (!applicationContext.containsBean(beanName)) {
                    errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "delegateExpression",
                            "服务任务 [" + nodeName + "] 委托 Bean 未注册: " + beanName));
                } else {
                    Object bean = applicationContext.getBean(beanName);
                    if (!(bean instanceof JavaDelegate) && !(bean instanceof ActivityBehavior)) {
                        errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "delegateExpression",
                                "服务任务 [" + nodeName + "] 委托 Bean 未实现 JavaDelegate: " + beanName));
                    }
                }
            }
        }

        Object rawAsync = data.get(ProcessConstants.SERVICE_TASK_ASYNC);
        if (rawAsync != null && !(rawAsync instanceof Boolean)) {
            String s = String.valueOf(rawAsync).trim();
            if (!"true".equalsIgnoreCase(s) && !"false".equalsIgnoreCase(s)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "async",
                        "服务任务 [" + nodeName + "] async 必须为布尔值"));
            }
        }
    }

    private void validateNodeFormAndPermissions(String nodeId,
                                                String nodeName,
                                                Map<String, Object> data,
                                                boolean hasGlobalForm,
                                                boolean globalFormValid,
                                                Set<String> validFormFieldKeys,
                                                List<ProcessValidationIssueVO> errors) {
        boolean inheritMainForm = Boolean.TRUE.equals(parseBoolean(data.get("inheritMainForm")));
        if (!inheritMainForm) {
            return;
        }
        if (!hasGlobalForm) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "inheritMainForm",
                    "节点 [" + nodeName + "] 开启了继承主表单，但流程未绑定全局表单"));
            return;
        }
        Object rawPermissions = data.get("fieldPermissions");
        if (rawPermissions == null) {
            return;
        }
        if (!(rawPermissions instanceof List<?> list)) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "fieldPermissions",
                    "节点 [" + nodeName + "] 字段权限配置格式必须为数组"));
            return;
        }
        Set<String> seenKeys = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "fieldPermissions",
                        "节点 [" + nodeName + "] 字段权限项格式非法"));
                continue;
            }
            String fieldKey = asString(map.get("fieldKey"));
            String permission = asString(map.get("permission"));
            if (!StringUtils.hasText(fieldKey)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "fieldPermissions",
                        "节点 [" + nodeName + "] 存在缺少 fieldKey 的字段权限配置"));
                continue;
            }
            String trimmedKey = fieldKey.trim();
            if (!seenKeys.add(trimmedKey)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "fieldPermissions",
                        "节点 [" + nodeName + "] 字段权限重复配置了字段: " + trimmedKey));
            }
            if (!StringUtils.hasText(permission) || !ProcessConstants.VALID_FIELD_PERMISSIONS.contains(permission.trim())) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "fieldPermissions",
                        "节点 [" + nodeName + "] 字段 [" + trimmedKey + "] 的权限值不合法: " + permission));
            }
            if (globalFormValid && !validFormFieldKeys.contains(trimmedKey)) {
                errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, "fieldPermissions",
                        "节点 [" + nodeName + "] 字段权限引用的字段 [" + trimmedKey + "] 不存在于绑定的表单中"));
            }
        }
    }

    private void validateFlexibleBooleanField(String nodeId,
                                              String nodeName,
                                              String field,
                                              String fieldLabel,
                                              Object raw,
                                              List<ProcessValidationIssueVO> errors) {
        if (raw == null || raw instanceof Boolean) {
            return;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
            return;
        }
        if (ApprovalContext.parseFlexibleBoolean(text) == null) {
            errors.add(ProcessValidationIssueVO.node(nodeId, nodeName, field,
                    "节点 [" + nodeName + "] " + fieldLabel + "配置不合法: " + text));
        }
    }

    private List<String> parseIdList(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (raw instanceof Collection<?> collection) {
            List<String> result = new ArrayList<>();
            for (Object item : collection) {
                if (item != null) {
                    String trimmed = String.valueOf(item).trim();
                    if (!trimmed.isEmpty()) {
                        result.add(trimmed);
                    }
                }
            }
            return result;
        }
        return splitCsv(String.valueOf(raw));
    }

    private String extractDelegateBeanName(String rawExpr) {
        String s = rawExpr.trim();
        if (s.startsWith("${") && s.endsWith("}")) {
            return s.substring(2, s.length() - 1).trim();
        }
        return s;
    }

    private String resolveNodeLabel(DesignerNode node) {
        String label = node.getData() == null ? null : asString(node.getData().get("label"));
        return StringUtils.hasText(label) ? label.trim() : node.getId();
    }

    private String resolveEdgeLabel(DesignerEdge edge) {
        String dataLabel = edge.getData() == null ? null : asString(edge.getData().get("label"));
        if (StringUtils.hasText(dataLabel)) {
            return dataLabel.trim();
        }
        return StringUtils.hasText(edge.getLabel()) ? edge.getLabel().trim() : edge.getId();
    }

    private List<String> splitCsv(String csv) {
        if (!StringUtils.hasText(csv) || "null".equals(csv.trim())) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private boolean allPositiveIntegers(List<String> items) {
        for (String item : items) {
            if (parsePositiveInt(item) == null) {
                return false;
            }
        }
        return true;
    }

    private Integer parsePositiveInt(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            BigDecimal bd = new BigDecimal(text.trim());
            if (bd.stripTrailingZeros().scale() > 0) {
                return null;
            }
            int val = bd.intValueExact();
            return val > 0 ? val : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Boolean parseBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof String s && !s.isBlank()) {
            return Boolean.parseBoolean(s.trim());
        }
        return null;
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

}
