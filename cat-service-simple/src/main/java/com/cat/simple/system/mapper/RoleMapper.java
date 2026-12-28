package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.system.model.dto.RoleQueryDTO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.vo.RoleVO;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 角色表 Mapper 接口
 */
public interface RoleMapper extends BaseMapper<RoleDO> {

    IPage<RoleVO> selectRolePage(IPage<?> page, @Param("query") RoleQueryDTO query);

    List<RoleDO> getRolesByUserId(@Param("userId") Integer userId);

    List<Integer> selectRoleIdsByDirectApiPath(@Param("server") String server, @Param("apiPath") String apiPath);

    List<Integer> selectRoleIdsByPermissionIds(@Param("permissionIds") List<Integer> permissionIds);

    int bindDefaultRole(@Param("userId") Integer userId);

    long countActiveUsersByRoleId(@Param("roleId") Integer roleId);

    long countApiByRoleId(@Param("roleId") Integer roleId);

    int deleteUserRoleByRoleId(@Param("roleId") Integer roleId);

    int deleteRoleApiRelation(@Param("roleId") Integer roleId);

    int insertRoleApiRelation(@Param("roleId") Integer roleId,
                              @Param("relations") List<Map<String, String>> relations,
                              @Param("updateTime") LocalDateTime updateTime);

    int deleteRolePermissionRelation(@Param("roleId") Integer roleId);

    int insertRolePermissionRelation(@Param("roleId") Integer roleId,
                                     @Param("permissionIds") List<Integer> permissionIds,
                                     @Param("createTime") LocalDateTime createTime);

}
