package com.cat.simple.process.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;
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
