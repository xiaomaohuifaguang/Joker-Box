package com.cat.simple.process.engine.approval;

import com.cat.simple.process.enums.ApprovalTypeEnum;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.UserTask;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.cat.simple.process.enums.ExtensionElementEnum.*;

/**
 * 审批上下文，封装从 {@link UserTask} 扩展元素 {@code <flowable:*>} 解析出的只读配置
 */
public record ApprovalContext(
        ApprovalTypeEnum type,
        String autoApproveIfSelf,
        List<String> candidateUsers,
        List<String> candidateRoles,
        List<String> candidateGroups,
        List<String> candidateDepts,
        BigDecimal passRate,
        BigDecimal randomCount,
        List<String> actionButtons,
        String backType,
        String backNodeId,
        String backAssigneePolicy
) {

    /**
     * 从 {@link UserTask} 的扩展元素中解析审批上下文；非审批节点返回 {@code null}
     */
    public static ApprovalContext from(UserTask userTask) {
        if (userTask == null) {
            return null;
        }
        Map<String, List<ExtensionElement>> map = userTask.getExtensionElements();
        if (map == null || map.isEmpty()) {
            return null;
        }
        ApprovalTypeEnum type = ApprovalTypeEnum.of(readText(map, APPROVAL_TYPE.getCode()));
        if (type == null) {
            return null;
        }
        return new ApprovalContext(
                type,
                readText(map, AUTO_APPROVE_IF_SELF.getCode()),
                splitCsv(readText(map, CANDIDATE_USERS.getCode())),
                splitCsv(readText(map, CANDIDATE_ROLES.getCode())),
                splitCsv(readText(map, CANDIDATE_GROUPS.getCode())),
                splitCsv(readText(map, CANDIDATE_DEPTS.getCode())),
                parseDecimalOrDefault(readText(map, PASS_RATE.getCode()), BigDecimal.ONE),
                parseDecimalOrDefault(readText(map, RANDOM_COUNT.getCode()), BigDecimal.ONE),
                splitCsv(readText(map, ACTION_BUTTONS.getCode())),
                readText(map, BACK_TYPE.getCode()),
                readText(map, BACK_NODE_ID.getCode()),
                readText(map, BACK_ASSIGNEE_POLICY.getCode())
        );
    }

    /**
     * 是否开启申请人自审自动通过
     */
    public boolean isAutoApproveIfSelfEnabled() {
        return "1".equals(autoApproveIfSelf);
    }

    private static String readText(Map<String, List<ExtensionElement>> map, String name) {
        List<ExtensionElement> list = map.get(name);
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(0).getElementText();
    }

    private static List<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank() || "null".equals(csv)) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static BigDecimal parseDecimalOrDefault(String text, BigDecimal defaultValue) {
        if (text == null || text.isBlank()) {
            return defaultValue;
        }
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

}
