package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cat.simple.ai.enums.ChatRole;
import com.cat.simple.ai.model.entity.AiMemoryDO;
import com.cat.simple.ai.model.entity.ChatMessageDO;
import com.cat.simple.ai.model.entity.ChatSessionDO;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 阶段二对话会话、消息（含 JSON 附件列）与记忆表 L2 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("AI 对话与记忆 Mapper 联调测试")
class AiChatMapperIT {

    @Autowired
    private ChatSessionMapper chatSessionMapper;
    @Autowired
    private ChatMessageMapper chatMessageMapper;
    @Autowired
    private AiMemoryMapper aiMemoryMapper;

    @Test
    @DisplayName("cat_chat_session / cat_chat_message(files JSON) / cat_ai_memory 读写应与真实表结构兼容")
    void chatSessionMessageAndMemoryShouldRoundTrip() {
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = LocalDateTime.now().withNano(0);

        ChatSessionDO session = new ChatSessionDO()
                .setSessionId(sessionId)
                .setUserId("1")
                .setTitle("IT联调对话")
                .setCreateTime(now)
                .setUpdateTime(now);
        chatSessionMapper.insert(session);
        assertThat(session.getId()).isNotNull();

        FileInfoVO attachment = new FileInfoVO();
        attachment.setId("it-file-1");
        attachment.setFilename("demo.pdf");
        attachment.setContentType("application/pdf");
        attachment.setSize(1024L);
        attachment.setCreateTime(now);

        ChatMessageDO message = new ChatMessageDO()
                .setMessageId(UUID.randomUUID().toString().replace("-", ""))
                .setSessionId(sessionId)
                .setRole(ChatRole.USER.name())
                .setContent("测试消息")
                .setFiles(List.of(attachment))
                .setTokenCount(12)
                .setCreateTime(now);
        chatMessageMapper.insert(message);

        ChatMessageDO loaded = chatMessageMapper.selectById(message.getId());
        assertThat(loaded).isNotNull();
        assertThat(loaded.getFiles()).hasSize(1);
        assertThat(loaded.getFiles().getFirst().getFilename()).isEqualTo("demo.pdf");

        AiMemoryDO memory = new AiMemoryDO()
                .setSessionId(sessionId)
                .setMessages("[{\"type\":\"USER\",\"text\":\"hello\"}]");
        aiMemoryMapper.insert(memory);

        AiMemoryDO loadedMemory = aiMemoryMapper.selectOne(new LambdaQueryWrapper<AiMemoryDO>()
                .eq(AiMemoryDO::getSessionId, sessionId));
        assertThat(loadedMemory).isNotNull();
        assertThat(loadedMemory.getMessages()).contains("hello");
    }

}
