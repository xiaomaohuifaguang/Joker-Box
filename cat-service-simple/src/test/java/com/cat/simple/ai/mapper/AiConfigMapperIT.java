package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.model.page.PageQuery;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.dto.AiModelQueryDTO;
import com.cat.simple.ai.model.entity.AiChannelDO;
import com.cat.simple.ai.model.entity.AiChannelDetail;
import com.cat.simple.ai.model.entity.AiModelDO;
import com.cat.simple.ai.model.entity.AiModelDetail;
import com.cat.simple.ai.model.entity.AiProviderDO;
import com.cat.simple.ai.model.entity.AiSystemPromptDO;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 阶段一全部 4 个 Mapper XML L2 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("AI 配置 Mapper XML 联调测试")
class AiConfigMapperIT {

    @Autowired
    private AiProviderMapper aiProviderMapper;
    @Autowired
    private AiChannelMapper aiChannelMapper;
    @Autowired
    private AiModelMapper aiModelMapper;
    @Autowired
    private AiSystemPromptMapper aiSystemPromptMapper;

    @Test
    @DisplayName("供应商、渠道、模型、默认模型与系统提示词 XML 查询应与真实表结构完全兼容")
    void aiConfigXmlQueriesShouldExecuteCleanly() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        AiProviderDO provider = new AiProviderDO();
        provider.setName("IT供应商_" + suffix);
        provider.setBaseUrl("https://it.example.com/v1");
        aiProviderMapper.insert(provider);

        PageQuery providerQuery = new PageQuery();
        providerQuery.setSearch("IT供应商_" + suffix);
        assertThat(aiProviderMapper.selectProviderPage(new Page<>(1, 5), providerQuery).getTotal()).isEqualTo(1L);

        AiChannelDO channel = new AiChannelDO();
        channel.setName("IT渠道_" + suffix);
        channel.setProviderId(provider.getId());
        channel.setBaseUrl("https://channel.example.com/v1");
        aiChannelMapper.insert(channel);

        AiChannelDetail channelDetail = aiChannelMapper.selectChannelDetailById(channel.getId());
        assertThat(channelDetail).isNotNull();
        assertThat(channelDetail.getProviderName()).isEqualTo(provider.getName());
        assertThat(channelDetail.getIsCustom()).isFalse();

        AiModelDO model = new AiModelDO();
        model.setName("IT模型_" + suffix);
        model.setModel("bge-m3-" + suffix);
        model.setChannelId(channel.getId());
        model.setType(ModelType.EMBEDDING.getCode());
        model.setDimension(1024);
        model.setCreateTime(LocalDateTime.now());
        aiModelMapper.insert(model);

        AiModelQueryDTO modelQuery = new AiModelQueryDTO();
        modelQuery.setType(ModelType.EMBEDDING.getCode());
        modelQuery.setSearch(suffix);
        IPage<AiModelDetail> modelPage = aiModelMapper.selectModelPage(new Page<>(1, 5), modelQuery);
        assertThat(modelPage.getTotal()).isEqualTo(1L);
        assertThat(modelPage.getRecords().getFirst().getChannelName()).isEqualTo(channel.getName());

        AiModelDetail modelDetail = aiModelMapper.selectModelDetailById(model.getId());
        assertThat(modelDetail).isNotNull();
        assertThat(modelDetail.getProviderBaseUrl()).isEqualTo(provider.getBaseUrl());

        assertThat(aiModelMapper.selectDefaultCountByModelId(model.getId())).isZero();

        AiSystemPromptDO prompt = new AiSystemPromptDO();
        prompt.setDescription("IT提示词_" + suffix);
        prompt.setPrompt("系统指令_" + suffix);
        prompt.setCreateBy("1");
        aiSystemPromptMapper.insert(prompt);

        PageQuery promptQuery = new PageQuery();
        promptQuery.setSearch(suffix);
        assertThat(aiSystemPromptMapper.selectPromptPage(new Page<>(1, 5), promptQuery).getTotal()).isEqualTo(1L);
    }

}
