package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.form.model.entity.DynamicFormLinkageRuleDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 动态表单联动规则 Mapper（{@code cat_dynamic_form_linkage_rule}）
 */
@Mapper
public interface DynamicFormLinkageRuleMapper extends BaseMapper<DynamicFormLinkageRuleDO> {

    /**
     * 物理删除指定表单与版本的联动规则（{@code version} 为空时删除全部规则）
     */
    int deletePhysicsByFormIdAndVersion(@Param("formId") String formId, @Param("version") String version);

}
