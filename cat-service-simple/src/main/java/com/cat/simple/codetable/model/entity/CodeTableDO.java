package com.cat.simple.codetable.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 码表数据对象（严格对应 cat_code_table 表字段）
 */
@Data
@TableName("cat_code_table")
public class CodeTableDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.ASSIGN_UUID)
    private String id;

    /**
     * 码表编码（全局唯一，字母开头）
     */
    private String code;

    /**
     * 码表名称
     */
    private String name;

    /**
     * 是否树形结构（0-否，1-是）
     */
    private String tree;

    /**
     * 状态（0-停用，1-启用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

    /**
     * 逻辑删除（0-正常，1-已删除）
     */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    /**
     * 创建人用户 ID（字符串形式，兼容历史库字段类型）
     */
    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
