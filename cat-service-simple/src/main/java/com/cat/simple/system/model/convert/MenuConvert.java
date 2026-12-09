package com.cat.simple.system.model.convert;

import com.cat.simple.system.model.dto.MenuCreateDTO;
import com.cat.simple.system.model.dto.MenuUpdateDTO;
import com.cat.simple.system.model.entity.MenuDO;
import com.cat.simple.system.model.vo.MenuTreeVO;
import com.cat.simple.system.model.vo.MenuVO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 菜单对象转换器
 */
@Mapper
public interface MenuConvert {

    MenuConvert INSTANCE = Mappers.getMapper(MenuConvert.class);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    MenuDO toDO(MenuCreateDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    void updateDO(MenuUpdateDTO dto, @MappingTarget MenuDO entity);

    MenuVO toVO(MenuDO entity);

    @Mapping(target = "children", ignore = true)
    MenuTreeVO toTreeVO(MenuDO entity);

    List<MenuVO> toVOList(List<MenuDO> list);

}
