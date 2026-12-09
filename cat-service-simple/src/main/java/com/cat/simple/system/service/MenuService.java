package com.cat.simple.system.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.system.model.dto.MenuCreateDTO;
import com.cat.simple.system.model.dto.MenuQueryDTO;
import com.cat.simple.system.model.dto.MenuSaveDTO;
import com.cat.simple.system.model.dto.MenuUpdateDTO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.MenuTreeVO;
import com.cat.simple.system.model.vo.MenuVO;

import java.util.List;

/**
 * 菜单管理服务接口
 */
public interface MenuService {

    /**
     * 新增菜单（默认归属后台菜单 -1；校验父节点存在，事务提交后清理菜单与接口鉴权缓存）
     */
    Integer add(MenuCreateDTO dto);

    /**
     * 删除菜单（存在子菜单时拒绝删除；级联解除菜单-API 与角色-菜单关联，事务提交后清理相关缓存）
     */
    void remove(Integer id);

    /**
     * 修改菜单基础信息（校验父节点不能为自身或自身下级防成环；事务提交后清理相关缓存）
     */
    void update(MenuUpdateDTO dto);

    /**
     * 保存菜单基础信息并全量覆写菜单关联的 API 路径（事务提交后清理菜单与接口鉴权缓存）
     */
    void save(MenuSaveDTO dto);

    /**
     * 查询菜单详情（不存在抛出业务异常）
     */
    MenuVO info(Integer id);

    /**
     * 分页查询菜单列表
     */
    PageResult<MenuVO> queryPage(MenuQueryDTO query);

    /**
     * 查询当前登录用户有权限访问的菜单树（按 menuType 区分后台 -1 / 前台 -2，优先命中角色菜单缓存）
     */
    List<MenuTreeVO> queryAllByAuth(Integer menuType);

    /**
     * 查询指定类型下的全量菜单树（基于全量菜单缓存构建）
     */
    List<MenuTreeVO> queryAll(Integer menuType);

    /**
     * 查询指定角色在目标菜单类型下已勾选的菜单 ID 列表
     */
    List<Integer> queryMenuChoose(Integer roleId, Integer menuType);

    /**
     * 构建「服务 → 分组 → API」树并标记指定菜单的绑定状态
     */
    List<ApiPathServerTreeVO> apiPathTree(Integer menuId);

    /**
     * 查询当前登录用户有权限访问的全部前端路由路径集合（复用菜单缓存，未登录返回空列表）
     */
    List<String> queryAllPathByAuth();

}
