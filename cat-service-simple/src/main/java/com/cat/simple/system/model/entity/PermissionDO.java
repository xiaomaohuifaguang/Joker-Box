package com.cat.simple.system.model.entity;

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
 * 统一权限资源表数据对象（严格对应 cat_permission 表字段）
 */
@Data
@TableName("cat_permission")
public class PermissionDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 父节点 ID（0 表示该 scope 下的根节点）
     */
    private Integer parentId;

    /**
     * 所属端：ADMIN-后台管理端，FRONT-前台应用端
     */
    private String scope;

    /**
     * 节点类型：DIR-目录，MENU-菜单页，ROUTE-非菜单路由，ACTION-操作
     */
    private String type;

    /**
     * 节点展示名称
     */
    private String name;

    /**
     * 权限标识码（ACTION 必填且全局唯一；空串入库前归一为 NULL）
     */
    private String code;

    /**
     * 前端路由路径（MENU/ROUTE 必填，DIR 可选，ACTION 强制 NULL）
     */
    private String path;

    /**
     * 仅 ROUTE 使用：进入该非菜单路由时侧边栏高亮的菜单 path
     */
    private String activeMenu;

    /**
     * 图标（DIR/MENU/ROUTE 使用）
     */
    private String icon;

    /**
     * 同级升序排序
     */
    private Integer sort;

    /**
     * 访问策略：ROLE-按角色授权，LOGIN-已登录放行，PUBLIC-匿名公开（ADMIN 端禁配 PUBLIC）
     */
    private String accessMode;

    /**
     * 状态：1-启用，0-停用
     */
    private String status;

    /**
     * 备注说明
     */
    private String description;

    /**
     * 创建人用户 ID
     */
    private Integer createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
