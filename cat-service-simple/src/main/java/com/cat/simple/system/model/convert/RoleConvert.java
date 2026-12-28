package com.cat.simple.system.model.convert;

import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.vo.RoleVO;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 角色对象转换器
 */
@Mapper
public interface RoleConvert {

    RoleConvert INSTANCE = Mappers.getMapper(RoleConvert.class);

    @Mapping(target = "builtIn", ignore = true)
    @Mapping(target = "permissionReadonly", ignore = true)
    RoleVO toVO(RoleDO entity);

    List<RoleVO> toVOList(List<RoleDO> list);

    /**
     * 填充系统内置与权限只读保护标记（零 DDL 计算字段）
     */
    @AfterMapping
    default void fillProtectionFlags(@MappingTarget RoleVO vo) {
        if (vo == null) {
            return;
        }
        Integer id = vo.getId();
        vo.setBuiltIn(RoleConstants.ROLE_ADMIN_ID.equals(id) || RoleConstants.ROLE_DEFAULT_ID.equals(id));
        vo.setPermissionReadonly(RoleConstants.ROLE_ADMIN_ID.equals(id));
    }

}
