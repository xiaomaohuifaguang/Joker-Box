package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.mapper.AiModelMapper;
import com.cat.simple.ai.model.dto.AiModelCreateDTO;
import com.cat.simple.ai.model.dto.AiModelQueryDTO;
import com.cat.simple.ai.model.dto.AiModelUpdateDTO;
import com.cat.simple.ai.model.entity.AiModelDO;
import com.cat.simple.ai.model.entity.AiModelDetail;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.util.AiApiKeyCrypto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AiModelServiceImpl L1 纯单元测试：覆盖密钥加密存储/脱敏输出、默认模型绑定保护、缓存回源与提交后清理。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AiModelServiceImpl AI模型服务单元测试")
class AiModelServiceImplTest {

    @Mock
    private AiModelMapper aiModelMapper;
    @Mock
    private CacheService cacheService;

    private AiApiKeyCrypto crypto;
    private AiModelServiceImpl service;

    @BeforeEach
    void setUp() {
        crypto = new AiApiKeyCrypto(new AiProperties());
        service = new AiModelServiceImpl(aiModelMapper, crypto, cacheService);
    }

    @Test
    @DisplayName("新增与修改模型应校验类型、加密 API Key、留空保留原密钥并清理默认模型缓存")
    void addAndUpdateShouldValidateEncryptAndEvictCache() {
        AiModelCreateDTO badType = new AiModelCreateDTO();
        badType.setName("bad");
        badType.setModel("m");
        badType.setType("UNKNOWN");
        assertThatThrownBy(() -> service.add(badType))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("模型类型错误");

        AiModelCreateDTO create = new AiModelCreateDTO();
        create.setName("GPT-4o");
        create.setModel("gpt-4o");
        create.setType("CHAT");
        create.setApiKey("sk-secret-value-1234");
        when(aiModelMapper.insert(any(AiModelDO.class))).thenAnswer(inv -> {
            AiModelDO arg = inv.getArgument(0);
            arg.setId("m-1");
            return 1;
        });

        assertThat(service.add(create)).isEqualTo("m-1");
        ArgumentCaptor<AiModelDO> insertCaptor = ArgumentCaptor.forClass(AiModelDO.class);
        verify(aiModelMapper).insert(insertCaptor.capture());
        String savedCipher = insertCaptor.getValue().getApiKey();
        assertThat(savedCipher).isNotEqualTo("sk-secret-value-1234");
        assertThat(crypto.decrypt(savedCipher)).isEqualTo("sk-secret-value-1234");

        // 修改模型：apiKey 留空时必须保留原密文
        AiModelDO existing = new AiModelDO();
        existing.setId("m-1");
        existing.setApiKey(savedCipher);
        when(aiModelMapper.selectById("m-1")).thenReturn(existing);

        AiModelUpdateDTO update = new AiModelUpdateDTO();
        update.setId("m-1");
        update.setName("GPT-4o Mini");
        update.setModel("gpt-4o-mini");
        update.setType("CHAT");
        update.setApiKey("  ");

        service.update(update);
        assertThat(existing.getApiKey()).isEqualTo(savedCipher);
        verify(aiModelMapper).updateById(existing);
        verify(cacheService).delete(AiConstants.DEFAULT_MODEL, "CHAT");
        verify(cacheService).delete(AiConstants.DEFAULT_MODEL, "EMBEDDING");
    }

    @Test
    @DisplayName("已绑定默认模型的记录禁止删除，未绑定记录可正常删除")
    void deleteShouldBlockBoundDefaultModel() {
        AiModelDO existing = new AiModelDO();
        existing.setId("m-1");
        when(aiModelMapper.selectById("m-1")).thenReturn(existing);
        when(aiModelMapper.selectDefaultCountByModelId("m-1")).thenReturn(1, 0);

        assertThatThrownBy(() -> service.delete("m-1"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("绑定默认模型请取消绑定后删除");

        service.delete("m-1");
        verify(aiModelMapper).deleteById("m-1");
    }

    @Test
    @DisplayName("详情、分页与默认模型配置接口应仅返回脱敏 apiKeyMasked，服务端内部解析应返回解密后真实密钥")
    @SuppressWarnings("unchecked")
    void queryShouldMaskApiKeyWhileInternalResolveDecrypts() {
        String encryptedChannelKey = crypto.encrypt("sk-channel-9876543210");
        AiModelDetail detail = new AiModelDetail();
        detail.setId("m-embed");
        detail.setName("BGE-M3");
        detail.setModel("bge-m3");
        detail.setType("EMBEDDING");
        detail.setDimension(1024);
        detail.setProviderBaseUrl("https://provider.example/v1");
        detail.setChannelBaseUrl("https://channel.example/v1");
        detail.setChannelApiKey(encryptedChannelKey);
        detail.setApiKey(crypto.encrypt("sk-model-11223344"));

        when(aiModelMapper.selectModelDetailById("m-embed")).thenReturn(detail);
        AiModelVO infoVo = service.info("m-embed");
        assertThat(infoVo.getHasApiKey()).isTrue();
        assertThat(infoVo.getApiKeyMasked()).startsWith("sk").endsWith("44").contains("*");

        Page<AiModelDetail> mockPage = new Page<>(1, 10, 1);
        mockPage.setRecords(List.of(detail));
        when(aiModelMapper.selectModelPage(any(), any())).thenReturn(mockPage);
        PageResult<AiModelVO> pageResult = service.queryPage(new AiModelQueryDTO());
        assertThat(pageResult.getTotal()).isEqualTo(1L);
        assertThat(pageResult.getRecords().get(0).getApiKeyMasked()).contains("*");

        // 默认模型缓存回源 & 内存解密解析
        when(cacheService.getOrLoad(any(String.class), eq(AiModelDetail.class), any(Duration.class), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<AiModelDetail>) inv.getArgument(3)).get());
        when(aiModelMapper.selectDefaultByType("CHAT")).thenReturn(null);
        when(aiModelMapper.selectDefaultByType("EMBEDDING")).thenReturn(detail);

        Map<String, AiModelVO> settings = service.defaultModelSettings();
        assertThat(settings).containsOnlyKeys("EMBEDDING");
        assertThat(settings.get("EMBEDDING").getApiKeyMasked()).contains("*");

        AiResolvedModel resolved = service.resolveDefaultModel(ModelType.EMBEDDING);
        assertThat(resolved.getBaseUrl()).isEqualTo("https://channel.example/v1");
        assertThat(resolved.getApiKey()).isEqualTo("sk-model-11223344");

        // 模型级 apiKey 为空时回退渠道 apiKey
        detail.setApiKey(null);
        AiResolvedModel fallbackResolved = service.resolveModelById("m-embed");
        assertThat(fallbackResolved.getApiKey()).isEqualTo("sk-channel-9876543210");

        assertThatThrownBy(() -> service.resolveDefaultModel(ModelType.CHAT))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("未配置默认对话模型");
    }

    @Test
    @DisplayName("绑定与解绑默认模型应校验模型存在性并在提交后清理缓存")
    void setAndClearDefaultModelShouldValidateAndEvict() {
        when(aiModelMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.setDefaultModel("CHAT", "missing"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("模型不存在或类型不匹配");

        AiModelDO chatModel = new AiModelDO();
        chatModel.setId("m-chat");
        chatModel.setType("CHAT");
        when(aiModelMapper.selectOne(any())).thenReturn(chatModel);

        service.setDefaultModel("CHAT", "m-chat");
        verify(aiModelMapper).insertOrUpdateDefault("CHAT", "m-chat");

        service.clearDefaultModel("CHAT");
        verify(aiModelMapper).deleteDefaultByType("CHAT");

        when(aiModelMapper.selectList(any())).thenReturn(List.of(chatModel));
        assertThat(service.listByType(ModelType.CHAT)).hasSize(1);
        assertThat(service.listByType(null)).isEmpty();
    }

}
