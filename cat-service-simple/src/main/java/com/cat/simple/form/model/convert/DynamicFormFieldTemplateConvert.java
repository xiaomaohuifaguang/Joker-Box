package com.cat.simple.form.model.convert;

import com.cat.simple.form.model.dto.DynamicFormFieldTemplateCreateDTO;
import com.cat.simple.form.model.entity.DynamicFormFieldTemplateDO;
import com.cat.simple.form.model.vo.DynamicFormFieldTemplateVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 字段模板模型转换器
 */
@Mapper
public interface DynamicFormFieldTemplateConvert {

    DynamicFormFieldTemplateConvert INSTANCE = Mappers.getMapper(DynamicFormFieldTemplateConvert.class);

    @Mapping(target = "id", ignore = true)
    DynamicFormFieldTemplateDO toDO(DynamicFormFieldTemplateCreateDTO dto);

    DynamicFormFieldTemplateVO toVO(DynamicFormFieldTemplateDO entity);

}
