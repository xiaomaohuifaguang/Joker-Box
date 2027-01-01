package com.cat.simple.process.engine.recorder;

import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.ProcessCcMapper;
import com.cat.simple.process.model.entity.ProcessCcDO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程抄送收件箱统一写入器（供自动抄送节点、发起手动抄送与任务办理手动抄送共用）
 */
@Component
@RequiredArgsConstructor
public class ProcessCcRecorder {

    private final ProcessCcMapper processCcMapper;

    /**
     * 批量 Upsert {@code cat_process_cc} 并返回写入 {@code cat_process_handle_info.extra} 的标准扩展字段映射
     */
    public Map<String, Object> upsertInboxAndBuildExtra(Integer instanceId,
                                                        String nodeId,
                                                        String nodeName,
                                                        String sourceType,
                                                        String fromUserId,
                                                        String remark,
                                                        List<UserSelectorVO> targets) {
        if (instanceId == null || CollectionUtils.isEmpty(targets)) {
            return Map.of();
        }
        Map<Integer, UserSelectorVO> dedup = new LinkedHashMap<>();
        for (UserSelectorVO target : targets) {
            if (target != null && target.getId() != null) {
                dedup.putIfAbsent(target.getId(), target);
            }
        }
        if (dedup.isEmpty()) {
            return Map.of();
        }

        LocalDateTime now = LocalDateTime.now();
        String normalizedRemark = StringUtils.hasText(remark) ? remark.trim() : null;
        if (normalizedRemark != null && normalizedRemark.length() > 500) {
            normalizedRemark = normalizedRemark.substring(0, 500);
        }
        List<ProcessCcDO> rows = new ArrayList<>(dedup.size());
        List<String> ccUserIds = new ArrayList<>(dedup.size());
        List<String> ccUserNames = new ArrayList<>(dedup.size());

        for (UserSelectorVO target : dedup.values()) {
            String userIdStr = String.valueOf(target.getId());
            String displayName = StringUtils.hasText(target.getNickname())
                    ? target.getNickname()
                    : (StringUtils.hasText(target.getUsername()) ? target.getUsername() : userIdStr);
            rows.add(new ProcessCcDO()
                    .setProcessInstanceId(instanceId)
                    .setCcUserId(userIdStr)
                    .setLastNodeId(nodeId)
                    .setLastNodeName(nodeName)
                    .setLastSourceType(sourceType)
                    .setLastFromUserId(fromUserId)
                    .setLastRemark(normalizedRemark)
                    .setCcCount(1)
                    .setReadStatus(ProcessConstants.CC_READ_UNREAD)
                    .setLastCcTime(now)
                    .setCreateTime(now)
                    .setUpdateTime(now));
            ccUserIds.add(userIdStr);
            ccUserNames.add(displayName);
        }

        processCcMapper.batchUpsert(rows);

        Map<String, Object> extra = new LinkedHashMap<>(3);
        extra.put("sourceType", sourceType);
        extra.put("ccUserIds", ccUserIds);
        extra.put("ccUserNames", ccUserNames);
        return extra;
    }

}
