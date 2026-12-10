package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.ai.model.entity.ChatSessionDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 对话会话 Mapper（{@code cat_chat_session}）
 */
@Mapper
public interface ChatSessionMapper extends BaseMapper<ChatSessionDO> {
}
