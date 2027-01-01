package com.cat.simple.process.constant;

import com.cat.common.cache.CacheKey;
import com.cat.common.model.SelectOption;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * 流程管理域通用常量与缓存 Key 定义
 */
public final class ProcessConstants {

    private ProcessConstants() {
    }

    /** 草稿版本标识 */
    public static final String VERSION_DRAFT = "DRAFT";

    /** 流程定义状态：草稿 */
    public static final String DEF_STATUS_DRAFT = "0";
    /** 流程定义状态：已发布 */
    public static final String DEF_STATUS_PUBLISHED = "1";
    /** 流程定义状态：已停用 */
    public static final String DEF_STATUS_STOPPED = "-1";

    /** 表单绑定类型：全局默认表单 */
    public static final String BIND_TYPE_GLOBAL = "GLOBAL";
    /** 表单绑定类型：节点专属表单 */
    public static final String BIND_TYPE_NODE = "NODE";

    /** 节点表单是否继承主表单字段：否 */
    public static final String INHERIT_MAIN_FORM_NO = "0";
    /** 节点表单是否继承主表单字段：是 */
    public static final String INHERIT_MAIN_FORM_YES = "1";

    /** 节点字段权限：可见可编辑 */
    public static final String PERM_VISIBLE = "VISIBLE";
    /** 节点字段权限：只读 */
    public static final String PERM_READONLY = "READONLY";
    /** 节点字段权限：隐藏 */
    public static final String PERM_HIDDEN = "HIDDEN";
    /** 节点字段权限：必填 */
    public static final String PERM_REQUIRED = "REQUIRED";
    /** 合法的字段权限集合 */
    public static final Set<String> VALID_FIELD_PERMISSIONS = Set.of(
            PERM_VISIBLE, PERM_READONLY, PERM_HIDDEN, PERM_REQUIRED
    );

    /** 支持的画布 BPMN 节点类型白名单 */
    public static final Set<String> SUPPORTED_NODE_TYPES = Set.of(
            "startEvent", "endEvent", "userTask", "serviceTask", "ccNode",
            "exclusiveGateway", "parallelGateway", "inclusiveGateway"
    );

    /** 用户任务合法操作按钮编码（画布可配置项） */
    public static final String ACTION_BUTTON_PASS = "pass";
    public static final String ACTION_BUTTON_BACK = "back";
    public static final String ACTION_BUTTON_REJECT = "reject";
    public static final String ACTION_BUTTON_TRANSFER = "transfer";
    public static final String ACTION_BUTTON_DELEGATE = "delegate";
    public static final String ACTION_BUTTON_COPY = "copy";
    public static final String ACTION_BUTTON_ADD_SIGN = "add_sign";
    /** 运行态受托人回复委派虚拟按钮（非画布配置项，PENDING 委派态自动下发） */
    public static final String ACTION_BUTTON_RESOLVE_DELEGATE = "resolve_delegate";
    public static final Set<String> VALID_ACTION_BUTTONS = Set.of(
            ACTION_BUTTON_PASS, ACTION_BUTTON_BACK, ACTION_BUTTON_REJECT,
            ACTION_BUTTON_TRANSFER, ACTION_BUTTON_DELEGATE, ACTION_BUTTON_COPY,
            ACTION_BUTTON_ADD_SIGN
    );

    /** 加签方式：前加签 / 后加签 / 并加签（同级加人） */
    public static final String ADD_SIGN_BEFORE = "before";
    public static final String ADD_SIGN_AFTER = "after";
    public static final String ADD_SIGN_PARALLEL = "parallel";

    /** 多前置审批人衔接 prev_choose 聚合策略：终签人决定 / 全员并集 */
    public static final String CHOOSE_MULTI_LAST = "last";
    public static final String CHOOSE_MULTI_UNION = "union";

    /** 自动抄送节点内部委托 Bean 名（不暴露给普通 ServiceTask 下拉白名单） */
    public static final String DELEGATE_PROCESS_CC = "processCcDelegate";

    /** 抄送来源：自动抄送节点 */
    public static final String CC_SOURCE_AUTO = "AUTO";
    /** 抄送来源：手动抄送（发起阶段或任务办理页） */
    public static final String CC_SOURCE_MANUAL = "MANUAL";
    /** 抄送阅读状态：未读 */
    public static final String CC_READ_UNREAD = "0";
    /** 抄送阅读状态：已读 */
    public static final String CC_READ_READ = "1";

    /** 校验问题归属层级 */
    public static final String VALIDATION_SCOPE_GLOBAL = "GLOBAL";
    public static final String VALIDATION_SCOPE_NODE = "NODE";
    public static final String VALIDATION_SCOPE_EDGE = "EDGE";

    /** 允许配置的 ServiceTask 委托表达式白名单（接口下拉与发布校验单一来源） */
    public static final List<SelectOption> DELEGATE_EXPRESSION_OPTIONS = List.of(
            new SelectOption("delegateDemoService", "演示服务")
    );

    /** 网关条件类型：原生 JUEL 表达式 */
    public static final String CONDITION_TYPE_NATIVE = "NATIVE";
    /** 网关条件类型：自定义规则树 */
    public static final String CONDITION_TYPE_CUSTOM = "CUSTOM";

    /** 网关条件规则树节点类型：逻辑与 */
    public static final String RULE_NODE_AND = "AND";
    /** 网关条件规则树节点类型：逻辑或 */
    public static final String RULE_NODE_OR = "OR";
    /** 网关条件规则树节点类型：叶子条件 */
    public static final String RULE_NODE_CONDITION = "CONDITION";

    /** 特殊发起人申请节点 Key（发起时自动通过，驳回至此节点时归入申请中心待办） */
    public static final String SPECIAL_NODE_APPLY = "applyNode";
    /** 特殊开始事件节点 Key */
    public static final String SPECIAL_NODE_START = "start";

    /** 流程变量前缀：上一节点自选候选人 */
    public static final String VAR_CHOOSE_PREFIX = "choose_";
    /** 流程变量前缀：多实例候选人列表缓存 */
    public static final String VAR_CACHE_ASSIGNEES_PREFIX = "cachedAssignees_";
    /** 流程变量前缀：节点审批轮次 */
    public static final String VAR_ROUND_PREFIX = "ROUND_";
    /** 流程变量键：退回重提直返栈（JSON 字符串） */
    public static final String VAR_BACK_RETURN_STACK = "backReturnStack";
    /** 流程变量前缀：会签退回已通过免重审人数（供 passRate 整轮折算） */
    public static final String VAR_MI_PRE_APPROVED_PREFIX = "miPreApproved_";
    /** 流程变量前缀：会签退回 skip_approved 一次性待重审人员覆写集合 */
    public static final String VAR_MI_OVERRIDE_ASSIGNEES_PREFIX = "miOverrideAssignees_";
    /** 任务本地变量键：前/后加签依次审批链状态（JSON） */
    public static final String VAR_TASK_ADD_SIGN_STATE = "addSignState";
    /** 流程变量前缀：prev_choose 并集模式累选暂存（chooseUnion_{currentNodeId}_{nextNodeId}） */
    public static final String VAR_CHOOSE_UNION_PREFIX = "chooseUnion_";

    /** ServiceTask 画布属性键：委托表达式 */
    public static final String SERVICE_TASK_DELEGATE_EXPRESSION = "delegateExpression";
    /** ServiceTask 画布属性键：是否异步 */
    public static final String SERVICE_TASK_ASYNC = "async";

    /** Flowable BPMN 扩展命名空间 */
    public static final String FLOWABLE_NAMESPACE = "http://flowable.org/bpmn";
    /** Flowable BPMN 扩展前缀 */
    public static final String FLOWABLE_PREFIX = "flowable";

    /** 默认流程定义键前缀 */
    public static final String PROCESS_KEY_PREFIX = "process_";

    /** 流程实例单号按日自增序号缓存（String，key = process:code:seq:{yyyyMMdd}，TTL 48 小时） */
    public static final CacheKey PROCESS_CODE_SEQ = CacheKey.of("process:code:seq", Duration.ofHours(48));

}
