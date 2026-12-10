package com.cat.simple.gandashi.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 干大事帖子视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "干大事帖子视图对象")
public class GanDaShiPostVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "帖子 ID")
    private Integer id;

    @Schema(description = "标题")
    private String title;

    @Schema(description = "帖子内容（列表检索可省略或按需返回）")
    private String content;

    @Schema(description = "纯文本正文")
    private String text;

    @Schema(description = "摘要")
    private String digest;

    @Schema(description = "创建人用户 ID")
    private String createBy;

    @Schema(description = "创建人用户名")
    private String createUsername;

    @Schema(description = "创建人昵称")
    private String createByName;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "浏览次数")
    private Integer viewCount;

}
