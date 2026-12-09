package com.cat.simple.system.model.entity;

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
 * 组织机构表数据对象（严格对应 cat_org 表字段）
 */
@Data
@TableName("cat_org")
public class OrgDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 组织 ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 父级机构 ID（-1 表示顶级根节点）
     */
    private Integer parentId;

    /**
     * 机构名称
     */
    private String name;

    /**
     * 逻辑删除（0-正常，1-已删除）
     */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
