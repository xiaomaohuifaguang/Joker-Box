package com.cat.simple.website.model.convert;

import com.cat.simple.website.model.dto.WebsiteCreateDTO;
import com.cat.simple.website.model.entity.WebsiteDO;
import com.cat.simple.website.model.vo.WebsiteVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 网站收藏对象转换器
 */
@Mapper
public interface WebsiteConvert {

    WebsiteConvert INSTANCE = Mappers.getMapper(WebsiteConvert.class);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    WebsiteDO toDO(WebsiteCreateDTO dto);

    WebsiteVO toVO(WebsiteDO entity);

    List<WebsiteVO> toVOList(List<WebsiteDO> list);

}
