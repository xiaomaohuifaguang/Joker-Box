package com.cat.simple.systemprompt.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.UserService;
import com.cat.simple.systemprompt.mapper.SystemPromptMapper;
import com.cat.simple.systemprompt.model.convert.SystemPromptConvert;
import com.cat.simple.systemprompt.model.dto.SystemPromptCreateDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptQueryDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptUpdateDTO;
import com.cat.simple.systemprompt.model.entity.SystemPromptDO;
import com.cat.simple.systemprompt.model.vo.SystemPromptVO;
import com.cat.simple.systemprompt.service.SystemPromptService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 系统提示管理服务实现
 */
@Service
@RequiredArgsConstructor
public class SystemPromptServiceImpl implements SystemPromptService {

    private final SystemPromptMapper systemPromptMapper;
    private final UserService userService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(SystemPromptCreateDTO dto) {
        SystemPromptDO entity = SystemPromptConvert.INSTANCE.toDO(dto);
        entity.setPrompt(dto.getPrompt().trim())
                .setCreateBy(String.valueOf(SecurityUtils.getUserId()))
                .setCreateTime(LocalDateTime.now())
                .setDeleted("0");
        systemPromptMapper.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(SystemPromptUpdateDTO dto) {
        SystemPromptDO existing = systemPromptMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BaseBusinessException("系统提示不存在: " + dto.getId());
        }
        existing.setPrompt(dto.getPrompt().trim())
                .setDeadTime(dto.getDeadTime());
        systemPromptMapper.updateById(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Integer id) {
        if (systemPromptMapper.deleteById(id) == 0) {
            throw new BaseBusinessException("系统提示不存在: " + id);
        }
    }

    @Override
    public SystemPromptVO info(Integer id) {
        SystemPromptDO entity = systemPromptMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("系统提示不存在: " + id);
        }
        SystemPromptVO vo = SystemPromptConvert.INSTANCE.toVO(entity);
        fillCreateByNames(List.of(vo));
        return vo;
    }

    @Override
    public PageResult<SystemPromptVO> queryPage(SystemPromptQueryDTO query) {
        SystemPromptQueryDTO param = query == null ? new SystemPromptQueryDTO() : query;
        IPage<SystemPromptDO> mpPage = systemPromptMapper.selectSystemPromptPage(
                PageUtils.toPage(param), param, LocalDateTime.now());
        List<SystemPromptVO> records = SystemPromptConvert.INSTANCE.toVOList(mpPage.getRecords());
        fillCreateByNames(records);
        return PageResult.of(records, mpPage.getTotal(), mpPage.getCurrent(), mpPage.getSize());
    }

    @Override
    public List<SystemPromptVO> listActive() {
        List<SystemPromptDO> list = systemPromptMapper.selectList(
                Wrappers.<SystemPromptDO>lambdaQuery()
                        .select(SystemPromptDO::getId, SystemPromptDO::getPrompt,
                                SystemPromptDO::getCreateTime, SystemPromptDO::getDeadTime)
                        .gt(SystemPromptDO::getDeadTime, LocalDateTime.now())
                        .orderByDesc(SystemPromptDO::getCreateTime, SystemPromptDO::getId));
        return SystemPromptConvert.INSTANCE.toVOList(list);
    }

    private void fillCreateByNames(List<SystemPromptVO> list) {
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        Set<Integer> userIds = new LinkedHashSet<>();
        for (SystemPromptVO vo : list) {
            if (!StringUtils.hasText(vo.getCreateBy())) {
                continue;
            }
            try {
                userIds.add(Integer.valueOf(vo.getCreateBy().trim()));
            } catch (NumberFormatException ignored) {
                // 非数字系统账号按原值兜底
            }
        }
        Map<String, String> nameMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            List<UserSelectorVO> users = userService.selectorInitByIds(new ArrayList<>(userIds));
            if (!CollectionUtils.isEmpty(users)) {
                for (UserSelectorVO user : users) {
                    if (user != null && user.getId() != null) {
                        String displayName = StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
                        nameMap.put(String.valueOf(user.getId()), displayName);
                    }
                }
            }
        }
        for (SystemPromptVO vo : list) {
            if (StringUtils.hasText(vo.getCreateBy())) {
                vo.setCreateByName(nameMap.getOrDefault(vo.getCreateBy().trim(), vo.getCreateBy()));
            }
        }
    }

}
