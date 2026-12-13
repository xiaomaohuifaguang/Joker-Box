package com.cat.simple.form.model.convert;

import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateCreateDTO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupTemplateDO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupTemplateVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 字段分组模板模型转换器
 */
@Mapper
public interface DynamicFormFieldGroupTemplateConvert {

    DynamicFormFieldGroupTemplateConvert INSTANCE = Mappers.getMapper(DynamicFormFieldGroupTemplateConvert.class);

    @Mapping(target = "id", ignore = true)
    DynamicFormFieldGroupTemplateDO toDO(DynamicFormFieldGroupTemplateCreateDTO dto);

    DynamicFormFieldGroupTemplateVO toVO(DynamicFormFieldGroupTemplateDO entity);

}
