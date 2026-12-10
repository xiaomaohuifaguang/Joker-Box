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
 * 码表项数据对象（严格对应 cat_code_item 表字段）
 */
@Data
@TableName("cat_code_item")
public class CodeItemDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.ASSIGN_UUID)
    private String id;

    /**
     * 所属码表 ID
     */
    private String tableId;

    /**
     * 父级码表项 ID（仅树形码表有效，顶级项为 null）
     */
    private String parentId;

    /**
     * 展示标签
     */
    private String label;

    /**
     * 选项值（同码表内唯一）
     */
    private String value;

    /**
     * 排序值（升序排列，默认 0）
     */
    private Integer sort;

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
