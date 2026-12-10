package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.ai.model.entity.ChatMessageDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 对话消息 Mapper（{@code cat_chat_message}）
 */
@Mapper
public interface ChatMessageMapper extends BaseMapper<ChatMessageDO> {
}
