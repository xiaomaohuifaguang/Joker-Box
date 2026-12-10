package com.cat.simple.ai.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI Agent 会话记忆持久化对象（映射表 {@code cat_ai_memory}）
 */
@Data
@Accessors(chain = true)
@TableName("cat_ai_memory")
public class AiMemoryDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private String sessionId;

    /**
     * LangChain4j 官方序列化器输出的对话消息 JSON 字符串
     */
    private String messages;

}
