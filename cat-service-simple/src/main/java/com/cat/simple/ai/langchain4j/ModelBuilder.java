package com.cat.simple.ai.langchain4j;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * LangChain4j 模型客户端构建器（基于 OpenAI 兼容协议动态构建对话、流式对话与向量模型）
 */
@Component
@RequiredArgsConstructor
public class ModelBuilder {

    private static final long MIN_MODEL_TIMEOUT_MS = 10_000L;

    private final AiProperties aiProperties;

    /**
     * 构建同步对话模型
     */
    public ChatModel makeChatModel(AiResolvedModel model) {
        validateResolvedModel(model);
        return OpenAiChatModel.builder()
                .apiKey(model.getApiKey())
                .baseUrl(model.getBaseUrl())
                .modelName(model.getModel())
                .timeout(resolveModelTimeout())
                .returnThinking(true)
                .temperature(1.0D)
                .logRequests(aiProperties.isLogModelRequests())
                .logResponses(aiProperties.isLogModelRequests())
                .maxRetries(3)
                .build();
    }

    /**
     * 构建流式对话模型
     */
    public StreamingChatModel makeStreamingChatModel(AiResolvedModel model) {
        validateResolvedModel(model);
        return OpenAiStreamingChatModel.builder()
                .apiKey(model.getApiKey())
                .baseUrl(model.getBaseUrl())
                .modelName(model.getModel())
                .timeout(resolveModelTimeout())
                .returnThinking(true)
                .temperature(1.0D)
                .logRequests(aiProperties.isLogModelRequests())
                .logResponses(aiProperties.isLogModelRequests())
                .build();
    }

    Duration resolveModelTimeout() {
        return Duration.ofMillis(Math.max(MIN_MODEL_TIMEOUT_MS, aiProperties.getModelTimeoutMs()));
    }

    /**
     * 构建文本向量化模型
     */
    public EmbeddingModel makeEmbeddingModel(AiResolvedModel model) {
        validateResolvedModel(model);
        OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder builder = OpenAiEmbeddingModel.builder()
                .apiKey(model.getApiKey())
                .baseUrl(model.getBaseUrl())
                .modelName(model.getModel());
        if (model.getDimension() != null && model.getDimension() > 0) {
            builder.dimensions(model.getDimension());
        }
        return builder.build();
    }

    private void validateResolvedModel(AiResolvedModel model) {
        if (model == null) {
            throw new BaseBusinessException("AI 模型配置不能为空");
        }
        if (!StringUtils.hasText(model.getBaseUrl())) {
            throw new BaseBusinessException("AI 模型未配置有效的 Base URL");
        }
        if (!StringUtils.hasText(model.getApiKey())) {
            throw new BaseBusinessException("AI 模型未配置有效的 API Key");
        }
        if (!StringUtils.hasText(model.getModel())) {
            throw new BaseBusinessException("AI 模型标识不能为空");
        }
    }

}
