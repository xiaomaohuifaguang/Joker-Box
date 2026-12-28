package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.system.model.dto.ApiPathQueryDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.vo.ApiPathBindVO;
import com.cat.simple.system.model.vo.ApiPathVO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 接口路径表 Mapper 接口
 */
public interface ApiPathMapper extends BaseMapper<ApiPathDO> {

    IPage<ApiPathVO> selectApiPathPage(IPage<?> page, @Param("query") ApiPathQueryDTO query);

    List<String> selectServers();

    List<String> selectGroups(@Param("server") String server);

    List<ApiPathBindVO> selectListByRoleId(@Param("roleId") Integer roleId,
                                           @Param("server") String server,
                                           @Param("groupName") String groupName);

    List<ApiPathBindVO> selectListByPermissionId(@Param("permissionId") Integer permissionId,
                                                 @Param("server") String server,
                                                 @Param("groupName") String groupName);

    List<ApiPathDO> selectAllByRoleId(@Param("roleId") Integer roleId);

    int deleteStaleRoleApi(@Param("server") String server, @Param("paths") List<String> paths);

    int deleteStalePermissionApi(@Param("server") String server, @Param("paths") List<String> paths);

}
