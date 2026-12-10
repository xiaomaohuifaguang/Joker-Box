package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.ai.model.entity.AiMemoryDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI Agent 会话记忆 Mapper（{@code cat_ai_memory}）
 */
@Mapper
public interface AiMemoryMapper extends BaseMapper<AiMemoryDO> {
}
