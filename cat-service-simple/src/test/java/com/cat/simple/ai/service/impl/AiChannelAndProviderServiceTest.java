package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageQuery;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.mapper.AiChannelMapper;
import com.cat.simple.ai.mapper.AiModelMapper;
import com.cat.simple.ai.mapper.AiProviderMapper;
import com.cat.simple.ai.mapper.AiSystemPromptMapper;
import com.cat.simple.ai.model.dto.AiChannelCreateDTO;
import com.cat.simple.ai.model.dto.AiChannelModelItemDTO;
import com.cat.simple.ai.model.dto.AiChannelProbeDTO;
import com.cat.simple.ai.model.dto.AiChannelUpdateDTO;
import com.cat.simple.ai.model.dto.AiProviderCreateDTO;
import com.cat.simple.ai.model.dto.AiProviderUpdateDTO;
import com.cat.simple.ai.model.dto.AiSystemPromptCreateDTO;
import com.cat.simple.ai.model.dto.AiSystemPromptUpdateDTO;
import com.cat.simple.ai.model.entity.AiChannelDO;
import com.cat.simple.ai.model.entity.AiChannelDetail;
import com.cat.simple.ai.model.entity.AiModelDO;
import com.cat.simple.ai.model.entity.AiProviderDO;
import com.cat.simple.ai.model.entity.AiSystemPromptDO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.AiRemoteModelVO;
import com.cat.simple.ai.service.AiChannelService;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.util.AiApiKeyCrypto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AiProviderServiceImpl、AiChannelServiceImpl 与 AiSystemPromptServiceImpl L1 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AI 供应商、渠道与系统提示词服务单元测试")
class AiChannelAndProviderServiceTest {

    @Mock
    private AiProviderMapper aiProviderMapper;
    @Mock
    private AiChannelMapper aiChannelMapper;
    @Mock
    private AiModelMapper aiModelMapper;
    @Mock
    private AiSystemPromptMapper aiSystemPromptMapper;
    @Mock
    private AiModelService aiModelService;
    @Mock
    private AiChannelService mockChannelService;

    private AiApiKeyCrypto crypto;
    private AiProperties aiProperties;

    @BeforeEach
    void setUp() {
        aiProperties = new AiProperties();
        crypto = new AiApiKeyCrypto(aiProperties);
    }

    @Test
    @DisplayName("供应商增删改查应级联删除渠道并在更新时清理默认模型缓存")
    void providerServiceCrudShouldCascadeAndEvictCache() {
        AiProviderServiceImpl providerService = new AiProviderServiceImpl(
                aiProviderMapper, aiChannelMapper, mockChannelService, aiModelService);

        AiProviderCreateDTO create = new AiProviderCreateDTO();
        create.setName(" OpenAI ");
        create.setBaseUrl(" https://api.openai.com/v1 ");
        when(aiProviderMapper.insert(any(AiProviderDO.class))).thenAnswer(inv -> {
            AiProviderDO p = inv.getArgument(0);
            p.setId(10);
            return 1;
        });
        assertThat(providerService.add(create)).isEqualTo(10);

        AiProviderDO existing = new AiProviderDO();
        existing.setId(10);
        existing.setName("OpenAI");
        existing.setBaseUrl("https://api.openai.com/v1");
        when(aiProviderMapper.selectById(10)).thenReturn(existing);

        AiProviderUpdateDTO update = new AiProviderUpdateDTO();
        update.setId(10);
        update.setName("OpenAI Official");
        update.setBaseUrl("https://api.openai.com/v1");
        providerService.update(update);
        verify(aiModelService).evictDefaultModelCacheAfterCommit();

        assertThat(providerService.info(10).getName()).isEqualTo("OpenAI Official");

        Page<AiProviderDO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(existing));
        when(aiProviderMapper.selectProviderPage(any(), any())).thenReturn(page);
        assertThat(providerService.queryPage(new PageQuery()).getTotal()).isEqualTo(1L);

        AiChannelDO childChannel = new AiChannelDO();
        childChannel.setId(20);
        when(aiChannelMapper.selectList(any())).thenReturn(List.of(childChannel));
        providerService.delete(10);
        verify(mockChannelService).delete(20);
        verify(aiProviderMapper).deleteById(10);

        when(aiProviderMapper.selectById(999)).thenReturn(null);
        assertThatThrownBy(() -> providerService.info(999))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("供应商不存在");
    }

    @Test
    @DisplayName("渠道增删改查应加密密钥、增量同步模型、支持虚拟自定义分组与远端模型视觉识别")
    void channelServiceShouldSyncModelsMaskKeysAndProbeRemoteModels() {
        String mockRemoteJson = """
                {
                  "data": [
                    {"id": "deepseek-vl", "display_name": "DeepSeek VL", "input_modalities": ["text", "image"]},
                    {"id": "kimi-v1", "name": "Kimi V1", "modalities": {"input": ["text", "image"]}},
                    {"id": "text-only"}
                  ]
                }
                """;
        AiChannelServiceImpl channelService = new AiChannelServiceImpl(
                aiChannelMapper, aiProviderMapper, aiModelMapper, aiModelService, crypto, aiProperties, new ObjectMapper()) {
            @Override
            String executeModelsHttpGet(String modelsUrl, String apiKey) {
                if (modelsUrl.contains("fail.local")) {
                    return "{\"error\":{\"message\":\"invalid key\"}}";
                }
                return mockRemoteJson;
            }
        };

        // 1. 新增渠道并随带模型
        AiChannelCreateDTO create = new AiChannelCreateDTO();
        create.setName("主渠道");
        create.setApiKey("sk-channel-key-12345");
        AiChannelModelItemDTO item = new AiChannelModelItemDTO();
        item.setModel("gpt-4o");
        item.setName("GPT-4o");
        item.setVision(true);
        create.setModels(List.of(item));

        when(aiChannelMapper.insert(any(AiChannelDO.class))).thenAnswer(inv -> {
            AiChannelDO c = inv.getArgument(0);
            c.setId(1);
            return 1;
        });
        assertThat(channelService.add(create)).isEqualTo(1);
        verify(aiModelMapper).insert(any(AiModelDO.class));

        // 2. 更新渠道：同步增删改模型并清理默认模型缓存
        AiChannelDO dbChannel = new AiChannelDO();
        dbChannel.setId(1);
        dbChannel.setApiKey(crypto.encrypt("sk-old-key-9999"));
        when(aiChannelMapper.selectById(1)).thenReturn(dbChannel);

        AiModelDO keepModel = new AiModelDO();
        keepModel.setId("m-keep");
        keepModel.setModel("gpt-4o");
        keepModel.setName("旧名");
        keepModel.setVision(false);
        AiModelDO removedModel = new AiModelDO();
        removedModel.setId("m-remove");
        removedModel.setModel("old-model");
        when(aiModelMapper.selectList(any())).thenReturn(List.of(keepModel, removedModel));

        AiChannelModelItemDTO updatedItem = new AiChannelModelItemDTO();
        updatedItem.setModel("gpt-4o");
        updatedItem.setName("新名");
        updatedItem.setVision(true);
        AiChannelModelItemDTO addedItem = new AiChannelModelItemDTO();
        addedItem.setModel("o3-mini");

        AiChannelUpdateDTO update = new AiChannelUpdateDTO();
        update.setId(1);
        update.setName("主渠道-新");
        update.setApiKey("  "); // 保留旧密钥
        update.setModels(List.of(updatedItem, addedItem));

        channelService.update(update);
        verify(aiModelService).delete("m-remove");
        verify(aiModelMapper).updateById(keepModel);
        verify(aiModelService).evictDefaultModelCacheAfterCommit();

        // 3. 渠道详情与分页脱敏
        AiChannelDetail detail = new AiChannelDetail();
        detail.setId(1);
        detail.setName("主渠道-新");
        detail.setApiKey(dbChannel.getApiKey());
        when(aiChannelMapper.selectChannelDetailById(1)).thenReturn(detail);
        AiChannelVO info = channelService.info(1);
        assertThat(info.getHasApiKey()).isTrue();
        assertThat(info.getApiKeyMasked()).contains("*");
        assertThat(info.getModels()).hasSize(2);

        Page<AiChannelDetail> detailPage = new Page<>(1, 10, 1);
        detailPage.setRecords(List.of(detail));
        when(aiChannelMapper.selectChannelPage(any(), any())).thenReturn(detailPage);
        assertThat(channelService.queryPage(new PageQuery()).getRecords().get(0).getApiKeyMasked()).contains("*");

        // 4. 远端连通性测试与模型拉取（含视觉识别与失败返回 false）
        AiChannelProbeDTO okProbe = new AiChannelProbeDTO();
        okProbe.setChannelId(1);
        okProbe.setBaseUrl("https://ok.local/v1/");
        assertThat(channelService.test(okProbe)).isTrue();
        List<AiRemoteModelVO> remoteModels = channelService.fetchRemoteModels(okProbe);
        assertThat(remoteModels).hasSize(3);
        assertThat(remoteModels.get(0).getVision()).isTrue();
        assertThat(remoteModels.get(1).getVision()).isTrue();
        assertThat(remoteModels.get(2).getName()).isEqualTo("text-only");

        AiChannelProbeDTO failProbe = new AiChannelProbeDTO();
        failProbe.setBaseUrl("https://fail.local/v1");
        assertThat(channelService.test(failProbe)).isFalse();

        // 5. listByType 挂载渠道模型 + 独立自定义虚拟渠道(-1)
        when(aiChannelMapper.selectList(any())).thenReturn(List.of(dbChannel));
        AiModelVO channelModelVo = new AiModelVO();
        channelModelVo.setId("m1");
        channelModelVo.setChannelId(1);
        AiModelVO customModelVo = new AiModelVO();
        customModelVo.setId("m2");
        customModelVo.setChannelId(null);
        when(aiModelService.listByType(ModelType.CHAT)).thenReturn(List.of(channelModelVo, customModelVo));

        List<AiChannelVO> grouped = channelService.listByType(ModelType.CHAT);
        assertThat(grouped).hasSize(2);
        assertThat(grouped.get(1).getId()).isEqualTo(AiConstants.VIRTUAL_CUSTOM_CHANNEL_ID);
        assertThat(grouped.get(1).getModels()).extracting(AiModelVO::getId).containsExactly("m2");

        // 6. 删除渠道级联删除下属模型
        channelService.delete(1);
        verify(aiChannelMapper).deleteById(1);
    }

    @Test
    @DisplayName("系统提示词增删改查应校验存在性并更新描述与正文")
    void systemPromptServiceCrudShouldWork() {
        AiSystemPromptServiceImpl promptService = new AiSystemPromptServiceImpl(aiSystemPromptMapper);

        AiSystemPromptCreateDTO create = new AiSystemPromptCreateDTO();
        create.setDescription("默认助手");
        create.setPrompt("你是一个严谨的助手");
        when(aiSystemPromptMapper.insert(any(AiSystemPromptDO.class))).thenAnswer(inv -> {
            AiSystemPromptDO entity = inv.getArgument(0);
            entity.setId(5);
            return 1;
        });
        assertThat(promptService.add(create)).isEqualTo(5);

        AiSystemPromptDO existing = new AiSystemPromptDO();
        existing.setId(5);
        existing.setDescription("旧描述");
        existing.setPrompt("旧正文");
        when(aiSystemPromptMapper.selectById(5)).thenReturn(existing);

        AiSystemPromptUpdateDTO update = new AiSystemPromptUpdateDTO();
        update.setId(5);
        update.setDescription("新描述");
        update.setPrompt("新正文");
        promptService.update(update);
        assertThat(existing.getDescription()).isEqualTo("新描述");
        assertThat(existing.getPrompt()).isEqualTo("新正文");

        assertThat(promptService.info(5).getPrompt()).isEqualTo("新正文");

        Page<AiSystemPromptDO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(existing));
        when(aiSystemPromptMapper.selectPromptPage(any(), any())).thenReturn(page);
        assertThat(promptService.queryPage(new PageQuery()).getTotal()).isEqualTo(1L);

        promptService.delete(5);
        verify(aiSystemPromptMapper).deleteById(5);

        when(aiSystemPromptMapper.selectById(404)).thenReturn(null);
        assertThatThrownBy(() -> promptService.info(404))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("系统提示词不存在");
    }

}
