package com.cat.simple.log.model.convert;

import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.model.vo.WebLogVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 审计日志对象转换器
 */
@Mapper
public interface WebLogConvert {

    WebLogConvert INSTANCE = Mappers.getMapper(WebLogConvert.class);

    WebLogVO toVO(WebLogDO entity);

}
