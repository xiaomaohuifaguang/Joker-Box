package com.cat.simple.ai.langchain4j.store;

import com.cat.common.cache.CacheService;
import com.cat.simple.ai.constant.AiConstants;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Redis（{@link CacheService}）的 LangChain4j 会话记忆存储器。
 * <p>
 * 统一使用 {@link AiConstants#CHAT_MEMORY}（Key 前缀 {@code ai:chat:memory:{sessionId}}，TTL 30 分钟），
 * 严禁写入无前缀或永不过期 Key。
 */
@Component
@RequiredArgsConstructor
public class RedisMemoryStore implements ChatMemoryStore {

    private final CacheService cacheService;

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        if (memoryId == null) {
            return new ArrayList<>();
        }
        String json = cacheService.get(AiConstants.CHAT_MEMORY, String.class, memoryId);
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        return ChatMessageDeserializer.messagesFromJson(json);
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        if (memoryId == null) {
            return;
        }
        String json = ChatMessageSerializer.messagesToJson(messages);
        cacheService.set(AiConstants.CHAT_MEMORY, json, memoryId);
    }

    @Override
    public void deleteMessages(Object memoryId) {
        if (memoryId == null) {
            return;
        }
        cacheService.delete(AiConstants.CHAT_MEMORY, memoryId);
    }

}
