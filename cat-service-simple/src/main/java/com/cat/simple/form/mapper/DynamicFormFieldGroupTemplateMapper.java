package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateQueryDTO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupTemplateDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 字段分组模板 Mapper（{@code cat_dynamic_form_field__group_template}）
 */
@Mapper
public interface DynamicFormFieldGroupTemplateMapper extends BaseMapper<DynamicFormFieldGroupTemplateDO> {

    /**
     * 分页查询字段分组模板列表
     */
    IPage<DynamicFormFieldGroupTemplateDO> selectGroupTemplatePage(IPage<DynamicFormFieldGroupTemplateDO> page,
                                                                   @Param("query") DynamicFormFieldGroupTemplateQueryDTO query);

}
