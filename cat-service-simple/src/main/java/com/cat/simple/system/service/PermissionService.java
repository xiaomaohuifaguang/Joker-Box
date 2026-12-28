package com.cat.simple.system.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.system.model.dto.PermissionBatchSortDTO;
import com.cat.simple.system.model.dto.PermissionCreateDTO;
import com.cat.simple.system.model.dto.PermissionQueryDTO;
import com.cat.simple.system.model.dto.PermissionSaveDTO;
import com.cat.simple.system.model.dto.PermissionUpdateDTO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.PermissionTreeVO;
import com.cat.simple.system.model.vo.PermissionVO;
import com.cat.simple.system.model.vo.RolePermissionChooseVO;
import com.cat.simple.system.model.vo.UserAccessVO;

import java.util.List;

/**
 * 统一权限资源管理服务接口
 */
public interface PermissionService {

    /**
     * 新增权限节点（校验父子类型矩阵、跨端继承、ADMIN 禁 PUBLIC、code/path 唯一性；事务提交后清缓存）
     */
    Integer add(PermissionCreateDTO dto);

    /**
     * 修改权限节点基础信息（防成环、禁跨端、校验子节点兼容性；事务提交后清缓存）
     */
    void update(PermissionUpdateDTO dto);

    /**
     * 保存权限节点基础信息并全量覆写关联 API（DIR 节点禁止绑定 API；事务提交后清缓存）
     */
    void save(PermissionSaveDTO dto);

    /**
     * 单事务批量拖拽排序/改挂（统一校验目标态防成环、禁跨端、父子类型合法性，提交后清一次缓存）
     */
    void batchSort(PermissionBatchSortDTO dto);

    /**
     * 切换目标节点自身启用/停用状态（不覆写子节点 DB 状态，运行期推导有效启用态；提交后清缓存）
     */
    void toggleStatus(Integer id, String status);

    /**
     * 删除权限节点（含非 ACTION 子节点拒删；仅含 ACTION 时需显式 cascadeActions=true；提交后清缓存）
     */
    void remove(Integer id, boolean cascadeActions);

    /**
     * 查询单个权限节点详情（不存在抛出业务异常）
     */
    PermissionVO info(Integer id);

    /**
     * 分页查询权限节点列表（统一 sort ASC, id ASC）
     */
    PageResult<PermissionVO> queryPage(PermissionQueryDTO query);

    /**
     * 查询目标 scope 下的完整四类节点树（包含 effectiveEnabled 推导字段）
     */
    List<PermissionTreeVO> tree(String scope, Boolean includeDisabled);

    /**
     * 查询角色在目标 scope 下已选权限节点（实质节点独立勾选，DIR 三态拆分 checkedIds/halfCheckedIds）
     */
    RolePermissionChooseVO roleChoose(Integer roleId, String scope);

    /**
     * 构建「服务 → 分组 → API」树并标记指定权限节点的绑定状态
     */
    List<ApiPathServerTreeVO> apiPathTree(Integer permissionId);

    /**
     * 获取当前访问者在指定 scope 下的权限快照（menus + routes + actionCodes，不含 superAdmin）
     */
    UserAccessVO myAccess(String scope);

    /**
     * 零 SQL 校验当前用户是否拥有指定操作权限码（后端内部超管直接返回 true）
     */
    boolean hasCode(String code);

}
