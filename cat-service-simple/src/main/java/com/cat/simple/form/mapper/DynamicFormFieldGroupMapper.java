package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 动态表单字段分组 Mapper（{@code cat_dynamic_form_field_group}）
 */
@Mapper
public interface DynamicFormFieldGroupMapper extends BaseMapper<DynamicFormFieldGroupDO> {

    /**
     * 物理删除指定表单与版本的分组（{@code version} 为空时删除该表单全部分组）
     */
    int deletePhysicsByFormIdAndVersion(@Param("formId") String formId, @Param("version") String version);

}
