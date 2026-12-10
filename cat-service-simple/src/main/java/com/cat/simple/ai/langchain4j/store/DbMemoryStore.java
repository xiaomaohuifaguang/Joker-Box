package com.cat.simple.ai.langchain4j.store;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cat.simple.ai.mapper.AiMemoryMapper;
import com.cat.simple.ai.model.entity.AiMemoryDO;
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
 * 基于关系型数据库（{@code cat_ai_memory}）的 LangChain4j 会话记忆存储器。
 * <p>
 * 按 {@code sessionId} 持久化与恢复 LangChain4j 序列化后的多轮对话消息列表。
 */
@Component
@RequiredArgsConstructor
public class DbMemoryStore implements ChatMemoryStore {

    private final AiMemoryMapper aiMemoryMapper;

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        if (memoryId == null) {
            return new ArrayList<>();
        }
        AiMemoryDO record = aiMemoryMapper.selectOne(new LambdaQueryWrapper<AiMemoryDO>()
                .eq(AiMemoryDO::getSessionId, String.valueOf(memoryId)));
        if (record == null || !StringUtils.hasText(record.getMessages())) {
            return new ArrayList<>();
        }
        return ChatMessageDeserializer.messagesFromJson(record.getMessages());
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        if (memoryId == null) {
            return;
        }
        String sessionId = String.valueOf(memoryId);
        String messagesJson = ChatMessageSerializer.messagesToJson(messages);
        AiMemoryDO existing = aiMemoryMapper.selectOne(new LambdaQueryWrapper<AiMemoryDO>()
                .eq(AiMemoryDO::getSessionId, sessionId));
        if (existing != null) {
            existing.setMessages(messagesJson);
            aiMemoryMapper.updateById(existing);
        } else {
            AiMemoryDO entity = new AiMemoryDO()
                    .setSessionId(sessionId)
                    .setMessages(messagesJson);
            aiMemoryMapper.insert(entity);
        }
    }

    @Override
    public void deleteMessages(Object memoryId) {
        if (memoryId == null) {
            return;
        }
        aiMemoryMapper.delete(new LambdaQueryWrapper<AiMemoryDO>()
                .eq(AiMemoryDO::getSessionId, String.valueOf(memoryId)));
    }

}
