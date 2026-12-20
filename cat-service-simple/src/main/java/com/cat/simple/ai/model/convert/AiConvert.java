package com.cat.simple.ai.model.convert;

import com.cat.simple.ai.model.dto.AiChannelCreateDTO;
import com.cat.simple.ai.model.dto.AiModelCreateDTO;
import com.cat.simple.ai.model.dto.AiProviderCreateDTO;
import com.cat.simple.ai.model.dto.AiSystemPromptCreateDTO;
import com.cat.simple.ai.model.entity.AiChannelDO;
import com.cat.simple.ai.model.entity.AiChannelDetail;
import com.cat.simple.ai.model.entity.AiModelDO;
import com.cat.simple.ai.model.entity.AiModelDetail;
import com.cat.simple.ai.model.entity.AiProviderDO;
import com.cat.simple.ai.model.entity.AiSystemPromptDO;
import com.cat.simple.ai.model.entity.ChatMessageDO;
import com.cat.simple.ai.model.entity.ChatSessionDO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.AiProviderVO;
import com.cat.simple.ai.model.vo.AiSystemPromptVO;
import com.cat.simple.ai.model.vo.ChatFinishedVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * AI 配置模型转换器
 */
@Mapper
public interface AiConvert {

    AiConvert INSTANCE = Mappers.getMapper(AiConvert.class);

    @Mapping(target = "id", ignore = true)
    AiProviderDO toProviderDO(AiProviderCreateDTO dto);

    AiProviderVO toProviderVO(AiProviderDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "apiKey", ignore = true)
    AiChannelDO toChannelDO(AiChannelCreateDTO dto);

    @Mapping(target = "apiKeyMasked", ignore = true)
    @Mapping(target = "hasApiKey", ignore = true)
    @Mapping(target = "models", ignore = true)
    AiChannelVO toChannelVO(AiChannelDetail detail);

    @Mapping(target = "apiKeyMasked", ignore = true)
    @Mapping(target = "hasApiKey", ignore = true)
    @Mapping(target = "isCustom", ignore = true)
    @Mapping(target = "providerName", ignore = true)
    @Mapping(target = "providerBaseUrl", ignore = true)
    @Mapping(target = "models", ignore = true)
    AiChannelVO toChannelVO(AiChannelDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "apiKey", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    AiModelDO toModelDO(AiModelCreateDTO dto);

    @Mapping(target = "apiKeyMasked", ignore = true)
    @Mapping(target = "hasApiKey", ignore = true)
    AiModelVO toModelVO(AiModelDetail detail);

    @Mapping(target = "apiKeyMasked", ignore = true)
    @Mapping(target = "hasApiKey", ignore = true)
    @Mapping(target = "providerName", ignore = true)
    @Mapping(target = "providerBaseUrl", ignore = true)
    @Mapping(target = "channelName", ignore = true)
    @Mapping(target = "channelBaseUrl", ignore = true)
    AiModelVO toModelVO(AiModelDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    AiSystemPromptDO toSystemPromptDO(AiSystemPromptCreateDTO dto);

    AiSystemPromptVO toSystemPromptVO(AiSystemPromptDO entity);

    @Mapping(target = "generating", ignore = true)
    ChatSessionVO toChatSessionVO(ChatSessionDO entity);

    ChatMessageVO toChatMessageVO(ChatMessageDO entity);

    ChatFinishedVO toChatFinishedVO(ChatMessageDO entity);

}
