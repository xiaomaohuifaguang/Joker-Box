package com.cat.simple.mail.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 邮件记录分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "邮件记录分页查询入参")
public class MailInfoQueryDTO extends PageQuery {

    @Schema(description = "收件人邮箱（模糊匹配）")
    private String toMail;

    @Schema(description = "邮件主题（模糊匹配）")
    private String subject;

}
