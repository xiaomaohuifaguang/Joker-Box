package com.cat.simple.ai.langchain4j.service;

import dev.langchain4j.data.message.Content;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;

import java.util.List;

/**
 * LangChain4j 声明式 AI 对话服务接口（同时支持同步结果与流式 TokenStream 输出）
 */
public interface CatAiService {

    /**
     * 同步对话并返回包含完整文本与 Token 用量的 {@link Result}
     */
    Result<String> chatResult(@MemoryId String memoryId,
                              @UserMessage String userMessage,
                              @UserMessage List<Content> contents,
                              InvocationParameters parameters);

    /**
     * 流式对话并返回逐分片推送的 {@link TokenStream}
     */
    TokenStream chatStream(@MemoryId String memoryId,
                           @UserMessage String userMessage,
                           @UserMessage List<Content> contents,
                           InvocationParameters parameters);

}
