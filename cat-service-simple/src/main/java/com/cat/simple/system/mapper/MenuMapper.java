package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.system.model.dto.MenuQueryDTO;
import com.cat.simple.system.model.entity.MenuDO;
import com.cat.simple.system.model.vo.MenuVO;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 菜单表 Mapper 接口
 */
public interface MenuMapper extends BaseMapper<MenuDO> {

    IPage<MenuVO> selectMenuPage(IPage<?> page, @Param("query") MenuQueryDTO query);

    List<MenuDO> queryAllByAuth(@Param("roleIds") List<Integer> roleIds, @Param("isAdmin") boolean isAdmin);

    int deleteMenuApiRelation(@Param("menuId") Integer menuId);

    int deleteRoleMenuByMenuId(@Param("menuId") Integer menuId);

    int insertMenuApiRelation(@Param("menuId") Integer menuId,
                              @Param("relations") List<Map<String, String>> relations,
                              @Param("updateTime") LocalDateTime updateTime);

}
