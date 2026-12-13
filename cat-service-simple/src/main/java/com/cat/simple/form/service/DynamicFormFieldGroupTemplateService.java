package com.cat.simple.form.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateUpdateDTO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupTemplateVO;

/**
 * 动态表单字段分组模板业务接口
 */
public interface DynamicFormFieldGroupTemplateService {

    /**
     * 新增字段分组模板
     */
    Integer add(DynamicFormFieldGroupTemplateCreateDTO dto);

    /**
     * 删除字段分组模板
     */
    void delete(Integer id);

    /**
     * 修改字段分组模板
     */
    void update(DynamicFormFieldGroupTemplateUpdateDTO dto);

    /**
     * 查询字段分组模板详情
     */
    DynamicFormFieldGroupTemplateVO info(Integer id);

    /**
     * 分页查询字段分组模板
     */
    PageResult<DynamicFormFieldGroupTemplateVO> queryPage(DynamicFormFieldGroupTemplateQueryDTO query);

}
