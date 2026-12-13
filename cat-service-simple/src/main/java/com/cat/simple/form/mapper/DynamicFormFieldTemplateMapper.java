package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateQueryDTO;
import com.cat.simple.form.model.entity.DynamicFormFieldTemplateDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 字段模板 Mapper（{@code cat_dynamic_form_field_template}）
 */
@Mapper
public interface DynamicFormFieldTemplateMapper extends BaseMapper<DynamicFormFieldTemplateDO> {

    /**
     * 分页查询字段模板列表
     */
    IPage<DynamicFormFieldTemplateDO> selectFieldTemplatePage(IPage<DynamicFormFieldTemplateDO> page,
                                                              @Param("query") DynamicFormFieldTemplateQueryDTO query);

}
