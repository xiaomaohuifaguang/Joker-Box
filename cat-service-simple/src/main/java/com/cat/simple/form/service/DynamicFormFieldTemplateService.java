package com.cat.simple.form.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateUpdateDTO;
import com.cat.simple.form.model.vo.DynamicFormFieldTemplateVO;

/**
 * 动态表单字段模板业务接口
 */
public interface DynamicFormFieldTemplateService {

    /**
     * 新增字段模板
     */
    Integer add(DynamicFormFieldTemplateCreateDTO dto);

    /**
     * 删除字段模板
     */
    void delete(Integer id);

    /**
     * 修改字段模板
     */
    void update(DynamicFormFieldTemplateUpdateDTO dto);

    /**
     * 查询字段模板详情
     */
    DynamicFormFieldTemplateVO info(Integer id);

    /**
     * 分页查询字段模板
     */
    PageResult<DynamicFormFieldTemplateVO> queryPage(DynamicFormFieldTemplateQueryDTO query);

}
