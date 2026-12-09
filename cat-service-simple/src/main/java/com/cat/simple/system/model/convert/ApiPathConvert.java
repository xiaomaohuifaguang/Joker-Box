package com.cat.simple.system.model.convert;

import com.cat.simple.system.model.dto.ApiPathSaveDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.vo.ApiPathVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * API 路径对象转换器
 */
@Mapper
public interface ApiPathConvert {

    ApiPathConvert INSTANCE = Mappers.getMapper(ApiPathConvert.class);

    @Mapping(target = "server", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    ApiPathDO toDO(ApiPathSaveDTO dto);

    ApiPathVO toVO(ApiPathDO entity);

}
