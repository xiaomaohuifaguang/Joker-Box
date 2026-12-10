package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.mapper.AiModelMapper;
import com.cat.simple.ai.model.convert.AiConvert;
import com.cat.simple.ai.model.dto.AiModelCreateDTO;
import com.cat.simple.ai.model.dto.AiModelQueryDTO;
import com.cat.simple.ai.model.dto.AiModelUpdateDTO;
import com.cat.simple.ai.model.entity.AiModelDO;
import com.cat.simple.ai.model.entity.AiModelDetail;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.util.AiApiKeyCrypto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 模型配置与默认模型路由服务实现
 */
@Service
@RequiredArgsConstructor
public class AiModelServiceImpl implements AiModelService {

    private final AiModelMapper aiModelMapper;
    private final AiApiKeyCrypto apiKeyCrypto;
    private final CacheService cacheService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(AiModelCreateDTO dto) {
        ModelType modelType = requireValidModelType(dto.getType());
        AiModelDO entity = AiConvert.INSTANCE.toModelDO(dto);
        entity.setName(dto.getName().trim());
        entity.setModel(dto.getModel().trim());
        entity.setType(modelType.getCode());
        if (StringUtils.hasText(dto.getApiKey())) {
            entity.setApiKey(apiKeyCrypto.encrypt(dto.getApiKey()));
        }
        entity.setUserId(currentUserIdOrNull());
        entity.setCreateTime(LocalDateTime.now());
        aiModelMapper.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String id) {
        if (!StringUtils.hasText(id)) {
            throw new BaseBusinessException("模型 ID 不能为空");
        }
        AiModelDO existing = aiModelMapper.selectById(id.trim());
        if (existing == null) {
            throw new BaseBusinessException("模型不存在");
        }
        int defaultCount = aiModelMapper.selectDefaultCountByModelId(existing.getId());
        if (defaultCount > 0) {
            throw new BaseBusinessException("绑定默认模型请取消绑定后删除");
        }
        aiModelMapper.deleteById(existing.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(AiModelUpdateDTO dto) {
        ModelType modelType = requireValidModelType(dto.getType());
        AiModelDO existing = aiModelMapper.selectById(dto.getId().trim());
        if (existing == null) {
            throw new BaseBusinessException("模型不存在");
        }

        existing.setName(dto.getName().trim());
        existing.setModel(dto.getModel().trim());
        existing.setChannelId(dto.getChannelId());
        existing.setType(modelType.getCode());
        existing.setDimension(dto.getDimension());
        existing.setBaseUrl(dto.getBaseUrl());
        existing.setVision(dto.getVision());
        existing.setCompletionsPath(dto.getCompletionsPath());
        existing.setEmbeddingsPath(dto.getEmbeddingsPath());
        existing.setDescription(dto.getDescription());
        if (StringUtils.hasText(dto.getApiKey())) {
            existing.setApiKey(apiKeyCrypto.encrypt(dto.getApiKey()));
        }
        aiModelMapper.updateById(existing);
        evictDefaultModelCacheAfterCommit();
    }

    @Override
    public AiModelVO info(String id) {
        if (!StringUtils.hasText(id)) {
            throw new BaseBusinessException("模型 ID 不能为空");
        }
        AiModelDetail detail = aiModelMapper.selectModelDetailById(id.trim());
        if (detail == null) {
            throw new BaseBusinessException("模型不存在");
        }
        return toMaskedModelVO(detail);
    }

    @Override
    public PageResult<AiModelVO> queryPage(AiModelQueryDTO query) {
        IPage<AiModelDetail> page = aiModelMapper.selectModelPage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, this::toMaskedModelVO);
    }

    @Override
    public Map<String, AiModelVO> defaultModelSettings() {
        Map<String, AiModelVO> settings = new LinkedHashMap<>();
        for (ModelType type : ModelType.values()) {
            AiModelDetail detail = getDefaultModelDetailCached(type);
            if (detail != null) {
                settings.put(type.getCode(), toMaskedModelVO(detail));
            }
        }
        return settings;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void setDefaultModel(String type, String modelId) {
        ModelType modelType = requireValidModelType(type);
        if (!StringUtils.hasText(modelId)) {
            throw new BaseBusinessException("模型 ID 不能为空");
        }
        AiModelDO model = aiModelMapper.selectOne(new LambdaQueryWrapper<AiModelDO>()
                .eq(AiModelDO::getId, modelId.trim())
                .eq(AiModelDO::getType, modelType.getCode()));
        if (model == null) {
            throw new BaseBusinessException("模型不存在或类型不匹配");
        }
        aiModelMapper.insertOrUpdateDefault(modelType.getCode(), model.getId());
        evictDefaultModelCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void clearDefaultModel(String type) {
        ModelType modelType = requireValidModelType(type);
        aiModelMapper.deleteDefaultByType(modelType.getCode());
        evictDefaultModelCacheAfterCommit();
    }

    @Override
    public List<AiModelVO> listByType(ModelType modelType) {
        if (modelType == null) {
            return Collections.emptyList();
        }
        List<AiModelDO> models = aiModelMapper.selectList(
                new LambdaQueryWrapper<AiModelDO>().eq(AiModelDO::getType, modelType.getCode()));
        return models.stream().map(this::toMaskedModelVO).toList();
    }

    @Override
    public AiResolvedModel resolveModelById(String id) {
        if (!StringUtils.hasText(id)) {
            throw new BaseBusinessException("模型 ID 不能为空");
        }
        AiModelDetail detail = aiModelMapper.selectModelDetailById(id.trim());
        if (detail == null) {
            throw new BaseBusinessException("模型不存在");
        }
        return toResolvedModel(detail);
    }

    @Override
    public AiResolvedModel resolveDefaultModel(ModelType modelType) {
        if (modelType == null) {
            throw new BaseBusinessException("模型类型错误");
        }
        AiModelDetail detail = getDefaultModelDetailCached(modelType);
        if (detail == null) {
            throw new BaseBusinessException("未配置默认" + modelType.getDesc());
        }
        return toResolvedModel(detail);
    }

    @Override
    public void evictDefaultModelCacheAfterCommit() {
        TransactionUtils.afterCommit(() -> {
            for (ModelType type : ModelType.values()) {
                cacheService.delete(AiConstants.DEFAULT_MODEL, type.getCode());
            }
        });
    }

    private AiModelDetail getDefaultModelDetailCached(ModelType modelType) {
        // Redis 中仅缓存密态 AiModelDetail，绝不落盘明文 API Key
        return cacheService.getOrLoad(
                AiConstants.DEFAULT_MODEL.key(modelType.getCode()),
                AiModelDetail.class,
                AiConstants.DEFAULT_MODEL.ttl(),
                () -> aiModelMapper.selectDefaultByType(modelType.getCode())
        );
    }

    private AiResolvedModel toResolvedModel(AiModelDetail detail) {
        String effectiveBaseUrl = firstNonBlank(detail.getBaseUrl(), detail.getChannelBaseUrl(), detail.getProviderBaseUrl());
        String effectiveEncryptedKey = firstNonBlank(detail.getApiKey(), detail.getChannelApiKey());
        String decryptedKey = apiKeyCrypto.decrypt(effectiveEncryptedKey);
        return new AiResolvedModel()
                .setId(detail.getId())
                .setName(detail.getName())
                .setModel(detail.getModel())
                .setType(detail.getType())
                .setDimension(detail.getDimension())
                .setVision(detail.getVision())
                .setBaseUrl(effectiveBaseUrl)
                .setApiKey(decryptedKey);
    }

    private AiModelVO toMaskedModelVO(AiModelDetail detail) {
        AiModelVO vo = AiConvert.INSTANCE.toModelVO(detail);
        boolean hasKey = StringUtils.hasText(detail.getApiKey());
        vo.setHasApiKey(hasKey);
        vo.setApiKeyMasked(hasKey ? apiKeyCrypto.decryptAndMask(detail.getApiKey()) : null);
        return vo;
    }

    private AiModelVO toMaskedModelVO(AiModelDO entity) {
        AiModelVO vo = AiConvert.INSTANCE.toModelVO(entity);
        boolean hasKey = StringUtils.hasText(entity.getApiKey());
        vo.setHasApiKey(hasKey);
        vo.setApiKeyMasked(hasKey ? apiKeyCrypto.decryptAndMask(entity.getApiKey()) : null);
        return vo;
    }

    private ModelType requireValidModelType(String type) {
        ModelType modelType = ModelType.of(type);
        if (modelType == null) {
            throw new BaseBusinessException("模型类型错误");
        }
        return modelType;
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (StringUtils.hasText(candidate)) {
                return candidate.trim();
            }
        }
        return null;
    }

    private static String currentUserIdOrNull() {
        Integer userId = SecurityUtils.getUserIdOrNull();
        return userId == null ? null : String.valueOf(userId);
    }

}
