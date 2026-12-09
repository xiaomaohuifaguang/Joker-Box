package com.cat.simple.file.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 文件信息视图对象
 */
@Data
@Schema(description = "文件信息视图对象")
public class FileInfoVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "文件唯一 ID")
    private String id;

    @Schema(description = "文件名或文件夹名")
    private String filename;

    @Schema(description = "MIME 类型")
    private String contentType;

    @Schema(description = "类型（file-文件，folder-文件夹）")
    private String type;

    @Schema(description = "父级文件夹 ID（根目录为 0）")
    private String parentId;

    @Schema(description = "文件大小（字节）")
    private long size;

    @Schema(description = "创建人 ID")
    private Integer userId;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}
