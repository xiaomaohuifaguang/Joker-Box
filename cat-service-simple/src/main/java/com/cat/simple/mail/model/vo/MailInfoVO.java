package com.cat.simple.mail.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 邮件发送记录视图对象
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "邮件发送记录视图对象")
public class MailInfoVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "邮件记录 ID")
    private Integer id;

    @Schema(description = "收件人邮箱")
    private String toMail;

    @Schema(description = "邮件主题")
    private String subject;

    @Schema(description = "邮件 HTML 内容（列表查询时不返回，详情接口返回）")
    private String content;

    @Schema(description = "模板变量 JSON（列表查询时不返回，详情接口返回）")
    private String variable;

    @Schema(description = "发送时间")
    private LocalDateTime sendTime;

}
