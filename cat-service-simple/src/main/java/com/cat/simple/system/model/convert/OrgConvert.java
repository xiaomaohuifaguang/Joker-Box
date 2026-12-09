package com.cat.simple.system.model.convert;

import com.cat.simple.system.model.dto.OrgCreateDTO;
import com.cat.simple.system.model.dto.OrgUpdateDTO;
import com.cat.simple.system.model.entity.OrgDO;
import com.cat.simple.system.model.vo.OrgVO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 组织机构对象转换器（MapStruct 编译期生成实现）
 */
@Mapper
public interface OrgConvert {

    OrgConvert INSTANCE = Mappers.getMapper(OrgConvert.class);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    OrgDO toDO(OrgCreateDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    void updateDO(OrgUpdateDTO dto, @MappingTarget OrgDO entity);

    @Mapping(target = "parentName", ignore = true)
    OrgVO toVO(OrgDO entity);

    List<OrgVO> toVOList(List<OrgDO> list);

}
