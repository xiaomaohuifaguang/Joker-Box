package com.cat.simple.systemprompt.model.convert;

import com.cat.simple.systemprompt.model.dto.SystemPromptCreateDTO;
import com.cat.simple.systemprompt.model.entity.SystemPromptDO;
import com.cat.simple.systemprompt.model.vo.SystemPromptVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 系统提示对象转换器
 */
@Mapper
public interface SystemPromptConvert {

    SystemPromptConvert INSTANCE = Mappers.getMapper(SystemPromptConvert.class);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    SystemPromptDO toDO(SystemPromptCreateDTO dto);

    @Mapping(target = "createByName", ignore = true)
    SystemPromptVO toVO(SystemPromptDO entity);

    List<SystemPromptVO> toVOList(List<SystemPromptDO> list);

}
