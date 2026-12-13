package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormQueryDTO;
import com.cat.simple.form.model.entity.DynamicFormDO;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupTemplateDO;
import com.cat.simple.form.model.entity.DynamicFormFieldInstanceDO;
import com.cat.simple.form.model.entity.DynamicFormFieldTemplateDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDetail;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 动态表单域 10 张表与 Jackson TypeHandler L2 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("DynamicForm Mapper 联调测试")
class DynamicFormMapperIT {

    @Autowired
    private DynamicFormMapper dynamicFormMapper;
    @Autowired
    private DynamicFormFieldMapper dynamicFormFieldMapper;
    @Autowired
    private DynamicFormInstanceMapper dynamicFormInstanceMapper;
    @Autowired
    private DynamicFormFieldInstanceMapper dynamicFormFieldInstanceMapper;
    @Autowired
    private DynamicFormFieldTemplateMapper fieldTemplateMapper;
    @Autowired
    private DynamicFormFieldGroupTemplateMapper groupTemplateMapper;

    @Test
    @DisplayName("表单、字段 JSON TypeHandler、copyVersion(含props)、实例联表及两个模板库应与库结构 100% 兼容")
    void allFormTablesAndTypeHandlersShouldMatchDatabaseSchema() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        LocalDateTime now = LocalDateTime.now();

        DynamicFormDO form = new DynamicFormDO()
                .setName("联调表单_" + suffix)
                .setDescription("IT")
                .setVersion(FormConstants.VERSION_DRAFT)
                .setStatus(FormConstants.STATUS_DRAFT)
                .setDeleted(FormConstants.DELETED_FALSE)
                .setCreateBy("1")
                .setCreateTime(now)
                .setUpdateTime(now);
        dynamicFormMapper.insert(form);
        assertThat(form.getId()).isNotBlank();

        DynamicFormFieldDO field = new DynamicFormFieldDO()
                .setFormId(form.getId())
                .setVersion(FormConstants.VERSION_DRAFT)
                .setFieldId("sel_" + suffix)
                .setTitle("下拉项")
                .setType(DynamicFormFieldType.SELECT)
                .setRequired("1")
                .setDefaultValue("v1")
                .setOptions(List.of(new DynamicFormOption("选项一", "v1", true, null)))
                .setProps(Map.of("checkStrictly", true))
                .setSpan(24)
                .setSort(0)
                .setDeleted(FormConstants.DELETED_FALSE)
                .setCreateBy("1")
                .setCreateTime(now)
                .setUpdateTime(now);
        dynamicFormFieldMapper.insert(field);

        // 验证 copyVersion 完整复制 props 列
        int copied = dynamicFormFieldMapper.copyVersion(form.getId(), FormConstants.VERSION_DRAFT, "1");
        assertThat(copied).isEqualTo(1);
        DynamicFormFieldDO copiedField = dynamicFormFieldMapper.selectOne(new LambdaQueryWrapper<DynamicFormFieldDO>()
                .eq(DynamicFormFieldDO::getFormId, form.getId())
                .eq(DynamicFormFieldDO::getVersion, "1"));
        assertThat(copiedField).isNotNull();
        assertThat(copiedField.getOptions()).hasSize(1);
        assertThat(copiedField.getProps()).isEqualTo(Map.of("checkStrictly", true));

        // 验证实例写入与 selectInstancePage / selectFieldInstances
        DynamicFormInstanceDO instance = new DynamicFormInstanceDO()
                .setFormId(form.getId())
                .setVersion("1")
                .setDeleted(FormConstants.DELETED_FALSE)
                .setCreateBy("1")
                .setCreateTime(now)
                .setUpdateTime(now)
                .setFormData(Map.of(field.getFieldId(), "v1"));
        dynamicFormInstanceMapper.insert(instance);

        dynamicFormFieldInstanceMapper.insert(new DynamicFormFieldInstanceDO()
                .setFormFieldId(copiedField.getId())
                .setFormInstanceId(instance.getId())
                .setVersion("1")
                .setVal("v1")
                .setDeleted(FormConstants.DELETED_FALSE)
                .setCreateBy("1")
                .setCreateTime(now)
                .setUpdateTime(now));

        Page<DynamicFormInstanceDetail> instPage = (Page<DynamicFormInstanceDetail>) dynamicFormInstanceMapper
                .selectInstancePage(new Page<>(1, 10), new DynamicFormQueryDTO().setSearch(suffix));
        assertThat(instPage.getRecords()).hasSize(1);
        assertThat(instPage.getRecords().getFirst().getFormData()).containsEntry(field.getFieldId(), "v1");

        List<DynamicFormFieldVO> fieldInstances = dynamicFormInstanceMapper.selectFieldInstances(instance.getId());
        assertThat(fieldInstances).hasSize(1);
        assertThat(fieldInstances.getFirst().getValue()).isEqualTo("v1");

        // 验证两个模板库表（含双下划线表 cat_dynamic_form_field__group_template）
        DynamicFormFieldTemplateDO ft = new DynamicFormFieldTemplateDO()
                .setTitle("IT_FT_" + suffix).setFieldTemplate("{}");
        fieldTemplateMapper.insert(ft);
        DynamicFormFieldTemplateQueryDTO ftQuery = new DynamicFormFieldTemplateQueryDTO();
        ftQuery.setSearch(suffix);
        assertThat(fieldTemplateMapper.selectFieldTemplatePage(new Page<>(1, 10), ftQuery).getRecords()).hasSize(1);

        DynamicFormFieldGroupTemplateDO gt = new DynamicFormFieldGroupTemplateDO()
                .setTitle("IT_GT_" + suffix).setFieldsTemplate("[]").setLinkageRules("[]");
        groupTemplateMapper.insert(gt);
        DynamicFormFieldGroupTemplateQueryDTO gtQuery = new DynamicFormFieldGroupTemplateQueryDTO();
        gtQuery.setSearch(suffix);
        assertThat(groupTemplateMapper.selectGroupTemplatePage(new Page<>(1, 10), gtQuery).getRecords()).hasSize(1);
    }

}
