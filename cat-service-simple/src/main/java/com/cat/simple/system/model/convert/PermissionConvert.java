package com.cat.simple.system.model.convert;

import com.cat.simple.system.model.entity.PermissionDO;
import com.cat.simple.system.model.vo.PermissionNavTreeVO;
import com.cat.simple.system.model.vo.PermissionRouteVO;
import com.cat.simple.system.model.vo.PermissionTreeVO;
import com.cat.simple.system.model.vo.PermissionVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 权限资源对象转换器
 */
@Mapper
public interface PermissionConvert {

    PermissionConvert INSTANCE = Mappers.getMapper(PermissionConvert.class);

    PermissionVO toVO(PermissionDO entity);

    @Mapping(target = "effectiveEnabled", ignore = true)
    @Mapping(target = "children", ignore = true)
    PermissionTreeVO toTreeVO(PermissionDO entity);

    @Mapping(target = "children", ignore = true)
    PermissionNavTreeVO toNavTreeVO(PermissionDO entity);

    PermissionRouteVO toRouteVO(PermissionDO entity);

}
