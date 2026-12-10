package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.mapper.AiChannelMapper;
import com.cat.simple.ai.mapper.AiModelMapper;
import com.cat.simple.ai.mapper.AiProviderMapper;
import com.cat.simple.ai.model.convert.AiConvert;
import com.cat.simple.ai.model.dto.AiChannelCreateDTO;
import com.cat.simple.ai.model.dto.AiChannelModelItemDTO;
import com.cat.simple.ai.model.dto.AiChannelProbeDTO;
import com.cat.simple.ai.model.dto.AiChannelUpdateDTO;
import com.cat.simple.ai.model.entity.AiChannelDO;
import com.cat.simple.ai.model.entity.AiChannelDetail;
import com.cat.simple.ai.model.entity.AiModelDO;
import com.cat.simple.ai.model.entity.AiProviderDO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.AiRemoteModelVO;
import com.cat.simple.ai.service.AiChannelService;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.util.AiApiKeyCrypto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * AI 模型渠道服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChannelServiceImpl implements AiChannelService {

    private final AiChannelMapper aiChannelMapper;
    private final AiProviderMapper aiProviderMapper;
    private final AiModelMapper aiModelMapper;
    private final AiModelService aiModelService;
    private final AiApiKeyCrypto apiKeyCrypto;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(AiChannelCreateDTO dto) {
        AiChannelDO entity = AiConvert.INSTANCE.toChannelDO(dto);
        entity.setName(dto.getName().trim());
        if (StringUtils.hasText(dto.getApiKey())) {
            entity.setApiKey(apiKeyCrypto.encrypt(dto.getApiKey()));
        }
        aiChannelMapper.insert(entity);

        List<AiChannelModelItemDTO> models = filterValidModelItems(dto.getModels());
        if (!models.isEmpty()) {
            insertChannelModels(entity.getId(), models);
        }
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("渠道 ID 不能为空");
        }
        AiChannelDO existing = aiChannelMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("渠道不存在");
        }
        List<AiModelDO> models = aiModelMapper.selectList(
                new LambdaQueryWrapper<AiModelDO>().eq(AiModelDO::getChannelId, id));
        for (AiModelDO model : models) {
            aiModelService.delete(model.getId());
        }
        aiChannelMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(AiChannelUpdateDTO dto) {
        AiChannelDO existing = aiChannelMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BaseBusinessException("渠道不存在");
        }

        existing.setName(dto.getName().trim());
        existing.setProviderId(dto.getProviderId());
        existing.setBaseUrl(dto.getBaseUrl());
        if (StringUtils.hasText(dto.getApiKey())) {
            existing.setApiKey(apiKeyCrypto.encrypt(dto.getApiKey()));
        }
        aiChannelMapper.updateById(existing);

        if (dto.getModels() != null) {
            syncChannelModels(existing.getId(), dto.getModels());
        }
        aiModelService.evictDefaultModelCacheAfterCommit();
    }

    @Override
    public AiChannelVO info(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("渠道 ID 不能为空");
        }
        AiChannelDetail detail = aiChannelMapper.selectChannelDetailById(id);
        if (detail == null) {
            throw new BaseBusinessException("渠道不存在");
        }
        AiChannelVO vo = toMaskedChannelVO(detail);
        List<AiModelDO> models = aiModelMapper.selectList(
                new LambdaQueryWrapper<AiModelDO>().eq(AiModelDO::getChannelId, id));
        vo.setModels(models.stream().map(this::toMaskedModelVO).toList());
        return vo;
    }

    @Override
    public PageResult<AiChannelVO> queryPage(PageQuery query) {
        IPage<AiChannelDetail> page = aiChannelMapper.selectChannelPage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, this::toMaskedChannelVO);
    }

    @Override
    public boolean test(AiChannelProbeDTO dto) {
        try {
            return requestRemoteModelsData(dto) != null;
        } catch (Exception e) {
            log.warn("[AI] 渠道连通性测试失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public List<AiRemoteModelVO> fetchRemoteModels(AiChannelProbeDTO dto) {
        JsonNode dataNode = requestRemoteModelsData(dto);
        if (dataNode == null || !dataNode.isArray()) {
            throw new BaseBusinessException("拉取远端模型列表失败，请检查渠道地址与 API Key");
        }

        List<AiRemoteModelVO> result = new ArrayList<>(dataNode.size());
        for (JsonNode item : dataNode) {
            String modelId = textOrNull(item, "id");
            if (!StringUtils.hasText(modelId)) {
                continue;
            }
            String displayName = textOrNull(item, "name");
            if (!StringUtils.hasText(displayName)) {
                displayName = textOrNull(item, "display_name");
            }
            if (!StringUtils.hasText(displayName)) {
                displayName = modelId;
            }

            AiRemoteModelVO vo = new AiRemoteModelVO()
                    .setModel(modelId)
                    .setName(displayName);
            if (supportsImageInput(item)) {
                vo.setVision(true);
            }
            result.add(vo);
        }
        return result;
    }

    @Override
    public List<AiChannelVO> listByType(ModelType modelType) {
        List<AiChannelDO> channelEntities = aiChannelMapper.selectList(new LambdaQueryWrapper<>());
        List<AiModelVO> models = aiModelService.listByType(modelType);

        Map<Boolean, List<AiModelVO>> partition = models.stream()
                .collect(Collectors.partitioningBy(m -> m.getChannelId() != null));
        Map<Integer, List<AiModelVO>> modelsByChannel = partition.get(true).stream()
                .collect(Collectors.groupingBy(AiModelVO::getChannelId));

        List<AiChannelVO> result = new ArrayList<>();
        for (AiChannelDO channel : channelEntities) {
            AiChannelVO vo = AiConvert.INSTANCE.toChannelVO(channel);
            boolean hasKey = StringUtils.hasText(channel.getApiKey());
            vo.setHasApiKey(hasKey);
            vo.setApiKeyMasked(hasKey ? apiKeyCrypto.decryptAndMask(channel.getApiKey()) : null);
            vo.setModels(modelsByChannel.getOrDefault(channel.getId(), Collections.emptyList()));
            result.add(vo);
        }

        List<AiModelVO> customModels = partition.get(false);
        if (!customModels.isEmpty()) {
            AiChannelVO virtualChannel = new AiChannelVO();
            virtualChannel.setId(AiConstants.VIRTUAL_CUSTOM_CHANNEL_ID);
            virtualChannel.setName(AiConstants.VIRTUAL_CUSTOM_CHANNEL_NAME);
            virtualChannel.setIsCustom(true);
            virtualChannel.setModels(customModels);
            result.add(virtualChannel);
        }
        return result;
    }

    /**
     * 发送 HTTP 请求拉取远端 OpenAI 兼容 {@code /models} 原始 JSON（抽取为包可见方法便于 L1 单测覆盖）
     */
    String executeModelsHttpGet(String modelsUrl, String apiKey) throws IOException, InterruptedException {
        Duration timeout = Duration.ofMillis(Math.max(1000L, aiProperties.getChannelProbeTimeoutMs()));
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(modelsUrl))
                .timeout(timeout)
                .GET();
        if (StringUtils.hasText(apiKey)) {
            reqBuilder.header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey.trim());
        }
        HttpResponse<String> response = client.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new BaseBusinessException("渠道远端响应异常，HTTP 状态码: " + response.statusCode());
        }
        return response.body();
    }

    private JsonNode requestRemoteModelsData(AiChannelProbeDTO dto) {
        if (dto == null) {
            throw new BaseBusinessException("渠道测试参数不能为空");
        }
        String baseUrl = resolveProbeBaseUrl(dto);
        String apiKey = resolveProbeApiKey(dto);
        if (!StringUtils.hasText(baseUrl)) {
            throw new BaseBusinessException("渠道 Base URL 不能为空");
        }
        String normalizedBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        String modelsUrl = normalizedBase + "/models";

        try {
            String body = executeModelsHttpGet(modelsUrl, apiKey);
            if (!StringUtils.hasText(body)) {
                return null;
            }
            JsonNode root = objectMapper.readTree(body);
            if (root == null || (root.hasNonNull("error") && !root.get("error").isNull())) {
                return null;
            }
            JsonNode data = root.get("data");
            return data != null && data.isArray() ? data : null;
        } catch (BaseBusinessException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BaseBusinessException("拉取远端模型列表被中断");
        } catch (Exception e) {
            throw new BaseBusinessException("请求渠道远端模型接口失败: " + e.getMessage());
        }
    }

    private String resolveProbeBaseUrl(AiChannelProbeDTO dto) {
        Integer providerId = dto.getProviderId();
        String baseUrl = dto.getBaseUrl();
        if (dto.getChannelId() != null) {
            AiChannelDO saved = aiChannelMapper.selectById(dto.getChannelId());
            if (saved != null) {
                if (providerId == null) {
                    providerId = saved.getProviderId();
                }
                if (!StringUtils.hasText(baseUrl)) {
                    baseUrl = saved.getBaseUrl();
                }
            }
        }
        if (providerId != null) {
            AiProviderDO provider = aiProviderMapper.selectById(providerId);
            if (provider != null && StringUtils.hasText(provider.getBaseUrl())) {
                return provider.getBaseUrl().trim();
            }
        }
        return StringUtils.hasText(baseUrl) ? baseUrl.trim() : null;
    }

    private String resolveProbeApiKey(AiChannelProbeDTO dto) {
        if (StringUtils.hasText(dto.getApiKey())) {
            return dto.getApiKey().trim();
        }
        if (dto.getChannelId() != null) {
            AiChannelDO saved = aiChannelMapper.selectById(dto.getChannelId());
            if (saved != null && StringUtils.hasText(saved.getApiKey())) {
                return apiKeyCrypto.decrypt(saved.getApiKey());
            }
        }
        return null;
    }

    private void syncChannelModels(Integer channelId, List<AiChannelModelItemDTO> incoming) {
        List<AiModelDO> dbList = aiModelMapper.selectList(
                new LambdaQueryWrapper<AiModelDO>().eq(AiModelDO::getChannelId, channelId));
        Map<String, AiModelDO> dbMap = dbList.stream()
                .collect(Collectors.toMap(AiModelDO::getModel, Function.identity(), (a, b) -> a));

        Map<String, AiChannelModelItemDTO> inMap = filterValidModelItems(incoming).stream()
                .collect(Collectors.toMap(
                        item -> item.getModel().trim(),
                        Function.identity(),
                        (a, b) -> a,
                        LinkedHashMap::new));

        for (AiModelDO existing : dbList) {
            if (!inMap.containsKey(existing.getModel())) {
                aiModelService.delete(existing.getId());
            }
        }

        List<AiChannelModelItemDTO> toInsert = inMap.values().stream()
                .filter(item -> !dbMap.containsKey(item.getModel().trim()))
                .toList();
        if (!toInsert.isEmpty()) {
            insertChannelModels(channelId, toInsert);
        }

        for (AiChannelModelItemDTO item : inMap.values()) {
            AiModelDO db = dbMap.get(item.getModel().trim());
            if (db == null) {
                continue;
            }
            String nextName = StringUtils.hasText(item.getName()) ? item.getName().trim() : item.getModel().trim();
            if (!Objects.equals(db.getName(), nextName) || !Objects.equals(db.getVision(), item.getVision())) {
                db.setName(nextName);
                db.setVision(item.getVision());
                aiModelMapper.updateById(db);
            }
        }
    }

    private void insertChannelModels(Integer channelId, List<AiChannelModelItemDTO> items) {
        LocalDateTime now = LocalDateTime.now();
        String userId = currentUserIdOrNull();
        for (AiChannelModelItemDTO item : items) {
            String modelKey = item.getModel().trim();
            AiModelDO model = new AiModelDO();
            model.setChannelId(channelId);
            model.setModel(modelKey);
            model.setName(StringUtils.hasText(item.getName()) ? item.getName().trim() : modelKey);
            model.setVision(item.getVision());
            model.setType(ModelType.CHAT.getCode());
            model.setUserId(userId);
            model.setCreateTime(now);
            aiModelMapper.insert(model);
        }
    }

    private static List<AiChannelModelItemDTO> filterValidModelItems(List<AiChannelModelItemDTO> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        return items.stream()
                .filter(item -> item != null && StringUtils.hasText(item.getModel()))
                .toList();
    }

    private static boolean supportsImageInput(JsonNode item) {
        // DeepSeek 格式：input_modalities
        JsonNode modalitiesInput = item.get("input_modalities");
        // Kimi 格式：modalities.input
        JsonNode modalities = item.get("modalities");
        if (modalities != null && modalities.has("input") && modalities.get("input").isArray()) {
            modalitiesInput = modalities.get("input");
        }
        if (modalitiesInput != null && modalitiesInput.isArray()) {
            for (JsonNode typeNode : modalitiesInput) {
                if ("image".equals(typeNode.asText())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return child != null && child.isTextual() ? child.asText() : null;
    }

    private AiChannelVO toMaskedChannelVO(AiChannelDetail detail) {
        AiChannelVO vo = AiConvert.INSTANCE.toChannelVO(detail);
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

    private static String currentUserIdOrNull() {
        Integer userId = SecurityUtils.getUserIdOrNull();
        return userId == null ? null : String.valueOf(userId);
    }

}
