package com.cat.simple.form.model.convert;

import com.cat.simple.form.model.dto.DynamicFormFieldDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupDTO;
import com.cat.simple.form.model.dto.DynamicFormLinkageNodeDTO;
import com.cat.simple.form.model.dto.DynamicFormLinkageRuleDTO;
import com.cat.simple.form.model.entity.DynamicFormDO;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDetail;
import com.cat.simple.form.model.entity.DynamicFormLinkageNodeDO;
import com.cat.simple.form.model.entity.DynamicFormLinkageRuleDO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupVO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormInstanceVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 动态表单域模型转换器
 */
@Mapper
public interface DynamicFormConvert {

    DynamicFormConvert INSTANCE = Mappers.getMapper(DynamicFormConvert.class);

    @Mapping(target = "createByName", ignore = true)
    @Mapping(target = "fields", ignore = true)
    @Mapping(target = "groups", ignore = true)
    @Mapping(target = "linkageRules", ignore = true)
    @Mapping(target = "formInstanceId", ignore = true)
    DynamicFormVO toFormVO(DynamicFormDO entity);

    @Mapping(target = "permission", ignore = true)
    @Mapping(target = "value", ignore = true)
    @Mapping(target = "displayValue", ignore = true)
    @Mapping(target = "displaySummary", ignore = true)
    DynamicFormFieldVO toFieldVO(DynamicFormFieldDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "formId", ignore = true)
    @Mapping(target = "groupId", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    DynamicFormFieldDO toFieldDO(DynamicFormFieldDTO dto);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "groupId", ignore = true)
    @Mapping(target = "permission", ignore = true)
    @Mapping(target = "value", ignore = true)
    @Mapping(target = "displayValue", ignore = true)
    @Mapping(target = "displaySummary", ignore = true)
    DynamicFormFieldVO toFieldVOFromDTO(DynamicFormFieldDTO dto);

    @Mapping(target = "fields", ignore = true)
    DynamicFormFieldGroupVO toGroupVO(DynamicFormFieldGroupDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "formId", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    DynamicFormFieldGroupDO toGroupDO(DynamicFormFieldGroupDTO dto);

    @Mapping(target = "conditionTree", ignore = true)
    DynamicFormLinkageRuleVO toRuleVO(DynamicFormLinkageRuleDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "formId", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    DynamicFormLinkageRuleDO toRuleDO(DynamicFormLinkageRuleDTO dto);

    @Mapping(target = "children", ignore = true)
    DynamicFormLinkageNodeVO toNodeVO(DynamicFormLinkageNodeDO entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "ruleId", ignore = true)
    @Mapping(target = "formId", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "parentId", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    DynamicFormLinkageNodeDO toNodeDO(DynamicFormLinkageNodeDTO dto);

    DynamicFormInstanceVO toInstanceVO(DynamicFormInstanceDetail detail);

}
