package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.ai.mapper.AiSystemPromptMapper;
import com.cat.simple.ai.model.convert.AiConvert;
import com.cat.simple.ai.model.dto.AiSystemPromptCreateDTO;
import com.cat.simple.ai.model.dto.AiSystemPromptUpdateDTO;
import com.cat.simple.ai.model.entity.AiSystemPromptDO;
import com.cat.simple.ai.model.vo.AiSystemPromptVO;
import com.cat.simple.ai.service.AiSystemPromptService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * AI 系统级提示词服务实现
 */
@Service
@RequiredArgsConstructor
public class AiSystemPromptServiceImpl implements AiSystemPromptService {

    private final AiSystemPromptMapper aiSystemPromptMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(AiSystemPromptCreateDTO dto) {
        LocalDateTime now = LocalDateTime.now();
        AiSystemPromptDO entity = AiConvert.INSTANCE.toSystemPromptDO(dto);
        Integer userId = SecurityUtils.getUserIdOrNull();
        entity.setCreateBy(userId == null ? null : String.valueOf(userId));
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        aiSystemPromptMapper.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        requirePrompt(id);
        aiSystemPromptMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(AiSystemPromptUpdateDTO dto) {
        AiSystemPromptDO existing = requirePrompt(dto.getId());
        existing.setDescription(dto.getDescription());
        existing.setPrompt(dto.getPrompt());
        existing.setUpdateTime(LocalDateTime.now());
        aiSystemPromptMapper.updateById(existing);
    }

    @Override
    public AiSystemPromptVO info(Integer id) {
        return AiConvert.INSTANCE.toSystemPromptVO(requirePrompt(id));
    }

    @Override
    public String findPromptTextOrNull(Integer id) {
        if (id == null) {
            return null;
        }
        AiSystemPromptDO existing = aiSystemPromptMapper.selectById(id);
        return existing == null ? null : existing.getPrompt();
    }

    @Override
    public PageResult<AiSystemPromptVO> queryPage(PageQuery query) {
        IPage<AiSystemPromptDO> page = aiSystemPromptMapper.selectPromptPage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, AiConvert.INSTANCE::toSystemPromptVO);
    }

    private AiSystemPromptDO requirePrompt(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("提示词 ID 不能为空");
        }
        AiSystemPromptDO existing = aiSystemPromptMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("系统提示词不存在");
        }
        return existing;
    }

}
