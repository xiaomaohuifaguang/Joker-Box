package com.cat.simple.file.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 文件信息表数据对象（严格对应 cat_file_info 表字段）
 */
@Data
@TableName("cat_file_info")
public class FileInfoDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    /**
     * 文件或文件夹名称
     */
    private String filename;

    /**
     * MIME 类型
     */
    private String contentType;

    /**
     * 类型：file-文件，folder-文件夹
     */
    private String type;

    /**
     * 父级文件夹 ID（根目录为 "0"）
     */
    private String parentId;

    /**
     * 文件字节大小
     */
    private Long size;

    /**
     * 创建人 ID
     */
    private Integer userId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
