package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.system.model.dto.UserQueryDTO;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.entity.UserOrgPair;
import com.cat.simple.system.model.entity.UserRolePair;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.model.vo.UserVO;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户表 Mapper 接口
 */
public interface UserMapper extends BaseMapper<UserDO> {

    IPage<UserVO> selectUserPage(IPage<?> page, @Param("query") UserQueryDTO query);

    List<UserSelectorVO> selectUsersByRoleIds(@Param("roleIds") List<Integer> roleIds);

    List<UserSelectorVO> selectUsersByOrgIds(@Param("orgIds") List<Integer> orgIds);

    List<UserSelectorVO> selectUsersByScope(@Param("orgIds") List<Integer> orgIds,
                                            @Param("roleIds") List<Integer> roleIds,
                                            @Param("search") String search,
                                            @Param("limit") int limit);

    List<UserOrgPair> selectUserOrgPairs(@Param("userIds") List<Integer> userIds);

    List<UserRolePair> selectActiveRoleUserPairs(@Param("roleIds") List<Integer> roleIds);

    List<UserOrgPair> selectActiveOrgUserPairs(@Param("orgIds") List<Integer> orgIds);

    int insertUserAndRole(@Param("userId") Integer userId,
                          @Param("roleId") Integer roleId,
                          @Param("createTime") LocalDateTime createTime);

    int removeUserAndRole(@Param("userId") Integer userId, @Param("roleId") Integer roleId);

    int deleteRolesByUserId(@Param("userId") Integer userId);

    int insertUserAndOrg(@Param("userId") Integer userId,
                         @Param("orgId") Integer orgId,
                         @Param("createTime") LocalDateTime createTime);

    int removeUserAndOrg(@Param("userId") Integer userId, @Param("orgId") Integer orgId);

    int deleteOrgsByUserId(@Param("userId") Integer userId);

}
