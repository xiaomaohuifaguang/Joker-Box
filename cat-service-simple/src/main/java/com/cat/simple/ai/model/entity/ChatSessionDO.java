package com.cat.simple.ai.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 对话会话持久化对象（映射表 {@code cat_chat_session}）
 */
@Data
@Accessors(chain = true)
@TableName("cat_chat_session")
public class ChatSessionDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Integer id;

    private String sessionId;

    private String userId;

    private String title;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

}
