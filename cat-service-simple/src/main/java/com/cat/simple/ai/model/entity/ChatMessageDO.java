package com.cat.simple.ai.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cat.simple.ai.mapper.handler.ChatAttachmentListTypeHandler;
import com.cat.simple.file.model.vo.FileInfoVO;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 对话消息持久化对象（映射表 {@code cat_chat_message}）
 */
@Data
@Accessors(chain = true)
@TableName(value = "cat_chat_message", autoResultMap = true)
public class ChatMessageDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Integer id;

    private String messageId;

    private String sessionId;

    private String role;

    private String content;

    @TableField(typeHandler = ChatAttachmentListTypeHandler.class)
    private List<FileInfoVO> files;

    private String reasonContent;

    private Integer tokenCount;

    private String status;

    private String errorMsg;

    private String parentMessageId;

    private String runId;

    private String modelId;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

}
