package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.system.model.dto.PermissionQueryDTO;
import com.cat.simple.system.model.entity.PermissionDO;
import com.cat.simple.system.model.vo.PermissionVO;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 统一权限资源表 Mapper 接口
 */
public interface PermissionMapper extends BaseMapper<PermissionDO> {

    IPage<PermissionVO> selectPermissionPage(IPage<?> page, @Param("query") PermissionQueryDTO query);

    List<PermissionDO> selectAllOrdered();

    List<Integer> selectPermissionIdsByRoleId(@Param("roleId") Integer roleId);

    List<Integer> selectPermissionIdsByApiPath(@Param("server") String server,
                                               @Param("apiPath") String apiPath);

    int deletePermissionApiByPermissionIds(@Param("permissionIds") List<Integer> permissionIds);

    int deleteRolePermissionByPermissionIds(@Param("permissionIds") List<Integer> permissionIds);

    int insertPermissionApiRelation(@Param("permissionId") Integer permissionId,
                                    @Param("relations") List<Map<String, String>> relations,
                                    @Param("createTime") LocalDateTime createTime);

}
