package com.cat.simple.process.engine.approval;

import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.handler.ProcessJsonCodec;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.TaskService;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 任务本地变量 {@code addSignState} 状态值对象（承载前加签 / 后加签依次审批链，零额外表、随任务生命周期自动清理）
 *
 * @param mode           加签方式（{@code before} / {@code after}）
 * @param fromUserId     加签发起人用户 ID（前加签链完结后自动归还此人）
 * @param pendingUserIds 当前办理人之后尚未审批的剩余加签人 ID 队列（有序）
 */
@Slf4j
public record AddSignState(String mode, String fromUserId, List<String> pendingUserIds) {

    public AddSignState {
        pendingUserIds = pendingUserIds == null ? List.of() : List.copyOf(pendingUserIds);
    }

    public boolean isBefore() {
        return ProcessConstants.ADD_SIGN_BEFORE.equals(mode);
    }

    public boolean isAfter() {
        return ProcessConstants.ADD_SIGN_AFTER.equals(mode);
    }

    public boolean hasPending() {
        return !pendingUserIds.isEmpty();
    }

    public int pendingCount() {
        return pendingUserIds.size();
    }

    public String nextAssignee() {
        return pendingUserIds.isEmpty() ? null : pendingUserIds.get(0);
    }

    /**
     * 推进到链上第一位待审人并返回剩余状态；若本轮已是最后一人则返回 {@code null}
     */
    public AddSignState advance() {
        if (pendingUserIds.isEmpty()) {
            return null;
        }
        List<String> rest = pendingUserIds.size() > 1
                ? pendingUserIds.subList(1, pendingUserIds.size())
                : List.of();
        return new AddSignState(mode, fromUserId, rest);
    }

    public String toJson() {
        try {
            return ProcessJsonCodec.MAPPER.writeValueAsString(this);
        } catch (Exception e) {
            throw new IllegalStateException("序列化加签状态失败", e);
        }
    }

    public static AddSignState fromJson(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            AddSignState parsed = ProcessJsonCodec.MAPPER.readValue(json, AddSignState.class);
            if (parsed == null || !StringUtils.hasText(parsed.mode()) || !StringUtils.hasText(parsed.fromUserId())) {
                return null;
            }
            return parsed;
        } catch (Exception e) {
            log.warn("反序列化任务加签状态失败，已忽略: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 从 Flowable 任务本地变量安全读取加签链状态（无加签状态或服务未启用返回 {@code null}）
     */
    public static AddSignState readFrom(TaskService taskService, String taskId) {
        if (taskService == null || !StringUtils.hasText(taskId)) {
            return null;
        }
        Object raw = taskService.getVariableLocal(taskId, ProcessConstants.VAR_TASK_ADD_SIGN_STATE);
        return raw instanceof String json ? fromJson(json) : null;
    }

}
