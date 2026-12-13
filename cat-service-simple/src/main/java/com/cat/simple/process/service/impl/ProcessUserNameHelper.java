package com.cat.simple.process.service.impl;

import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程域批量用户昵称解析辅助组件（经由 {@link UserService} 批量回填，零跨表 JOIN、零 N+1）
 */
@Component
@RequiredArgsConstructor
class ProcessUserNameHelper {

    private final UserService userService;

    /**
     * 将字符串形式的用户 ID 集合批量解析为 {@code userId -> nickname} 映射（不存在的用户不入映射，调用方自行兜底）
     */
    Map<String, String> resolveUserNames(Collection<String> rawUserIds) {
        if (CollectionUtils.isEmpty(rawUserIds)) {
            return Collections.emptyMap();
        }
        Set<Integer> intIds = new LinkedHashSet<>();
        for (String raw : rawUserIds) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            try {
                intIds.add(Integer.valueOf(raw.trim()));
            } catch (NumberFormatException ignored) {
                // 非数字系统账号直接跳过，调用方按原值兜底
            }
        }
        if (intIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UserSelectorVO> users = userService.selectorInitByIds(new ArrayList<>(intIds));
        if (CollectionUtils.isEmpty(users)) {
            return Collections.emptyMap();
        }
        Map<String, String> map = new HashMap<>(users.size());
        for (UserSelectorVO user : users) {
            if (user != null && user.getId() != null) {
                String displayName = StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
                map.put(String.valueOf(user.getId()), displayName);
            }
        }
        return map;
    }

}
