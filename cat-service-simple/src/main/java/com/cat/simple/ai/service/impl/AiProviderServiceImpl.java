package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.simple.ai.mapper.AiChannelMapper;
import com.cat.simple.ai.mapper.AiProviderMapper;
import com.cat.simple.ai.model.convert.AiConvert;
import com.cat.simple.ai.model.dto.AiProviderCreateDTO;
import com.cat.simple.ai.model.dto.AiProviderUpdateDTO;
import com.cat.simple.ai.model.entity.AiChannelDO;
import com.cat.simple.ai.model.entity.AiProviderDO;
import com.cat.simple.ai.model.vo.AiProviderVO;
import com.cat.simple.ai.service.AiChannelService;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.service.AiProviderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * AI 供应商服务实现
 */
@Service
@RequiredArgsConstructor
public class AiProviderServiceImpl implements AiProviderService {

    private final AiProviderMapper aiProviderMapper;
    private final AiChannelMapper aiChannelMapper;
    private final AiChannelService aiChannelService;
    private final AiModelService aiModelService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(AiProviderCreateDTO dto) {
        AiProviderDO entity = AiConvert.INSTANCE.toProviderDO(dto);
        entity.setName(dto.getName().trim());
        entity.setBaseUrl(dto.getBaseUrl().trim());
        aiProviderMapper.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        requireProvider(id);
        List<AiChannelDO> channels = aiChannelMapper.selectList(
                new LambdaQueryWrapper<AiChannelDO>().eq(AiChannelDO::getProviderId, id));
        for (AiChannelDO channel : channels) {
            aiChannelService.delete(channel.getId());
        }
        aiProviderMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(AiProviderUpdateDTO dto) {
        AiProviderDO existing = requireProvider(dto.getId());
        existing.setName(dto.getName().trim());
        existing.setBaseUrl(dto.getBaseUrl().trim());
        aiProviderMapper.updateById(existing);
        aiModelService.evictDefaultModelCacheAfterCommit();
    }

    @Override
    public AiProviderVO info(Integer id) {
        return AiConvert.INSTANCE.toProviderVO(requireProvider(id));
    }

    @Override
    public PageResult<AiProviderVO> queryPage(PageQuery query) {
        IPage<AiProviderDO> page = aiProviderMapper.selectProviderPage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, AiConvert.INSTANCE::toProviderVO);
    }

    private AiProviderDO requireProvider(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("供应商 ID 不能为空");
        }
        AiProviderDO entity = aiProviderMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("供应商不存在");
        }
        return entity;
    }

}
