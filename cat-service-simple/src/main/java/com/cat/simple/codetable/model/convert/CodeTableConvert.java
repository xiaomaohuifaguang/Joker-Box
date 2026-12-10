package com.cat.simple.codetable.model.convert;

import com.cat.simple.codetable.model.dto.CodeItemCreateDTO;
import com.cat.simple.codetable.model.dto.CodeTableCreateDTO;
import com.cat.simple.codetable.model.entity.CodeItemDO;
import com.cat.simple.codetable.model.entity.CodeTableDO;
import com.cat.simple.codetable.model.vo.CodeItemVO;
import com.cat.simple.codetable.model.vo.CodeTableVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 码表与码表项模型转换器
 */
@Mapper
public interface CodeTableConvert {

    CodeTableConvert INSTANCE = Mappers.getMapper(CodeTableConvert.class);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    CodeTableDO toTableDO(CodeTableCreateDTO dto);

    CodeTableVO toTableVO(CodeTableDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    CodeItemDO toItemDO(CodeItemCreateDTO dto);

    CodeItemVO toItemVO(CodeItemDO entity);

    List<CodeItemVO> toItemVOList(List<CodeItemDO> entities);

}
