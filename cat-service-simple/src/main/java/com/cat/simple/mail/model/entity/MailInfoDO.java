package com.cat.simple.mail.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 邮件发送记录表数据对象（严格对应 cat_mail_info 表字段）
 */
@Data
@TableName("cat_mail_info")
public class MailInfoDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 收件人邮箱
     */
    private String toMail;

    /**
     * 邮件主题
     */
    private String subject;

    /**
     * 邮件 HTML 内容
     */
    private String content;

    /**
     * 模板变量 JSON
     */
    private String variable;

    /**
     * 发送时间
     */
    private LocalDateTime sendTime;

}
