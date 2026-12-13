package com.cat.simple.form.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.simple.form.mapper.DynamicFormFieldGroupTemplateMapper;
import com.cat.simple.form.mapper.DynamicFormFieldTemplateMapper;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateUpdateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateUpdateDTO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupTemplateDO;
import com.cat.simple.form.model.entity.DynamicFormFieldTemplateDO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupTemplateVO;
import com.cat.simple.form.model.vo.DynamicFormFieldTemplateVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DynamicFormFieldTemplateServiceImpl 与 DynamicFormFieldGroupTemplateServiceImpl L1 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("动态表单模板库 Service 单元测试")
class DynamicFormTemplateServicesTest {

    @Mock
    private DynamicFormFieldTemplateMapper fieldTemplateMapper;

    @Mock
    private DynamicFormFieldGroupTemplateMapper groupTemplateMapper;

    @InjectMocks
    private DynamicFormFieldTemplateServiceImpl fieldTemplateService;

    @InjectMocks
    private DynamicFormFieldGroupTemplateServiceImpl groupTemplateService;

    @Test
    @DisplayName("字段模板 CRUD、分页与异常分支应符合预期")
    void fieldTemplateCrudShouldWork() {
        doAnswer(inv -> {
            DynamicFormFieldTemplateDO entity = inv.getArgument(0);
            entity.setId(10);
            return 1;
        }).when(fieldTemplateMapper).insert(any(DynamicFormFieldTemplateDO.class));

        Integer id = fieldTemplateService.add(new DynamicFormFieldTemplateCreateDTO()
                .setTitle("手机号模板").setDescription("标准手机号").setFieldTemplate("{\"type\":\"INPUT\"}"));
        assertThat(id).isEqualTo(10);

        DynamicFormFieldTemplateDO existing = new DynamicFormFieldTemplateDO()
                .setId(10).setTitle("手机号模板").setFieldTemplate("{\"type\":\"INPUT\"}");
        when(fieldTemplateMapper.selectById(10)).thenReturn(existing);

        assertThat(fieldTemplateService.info(10).getTitle()).isEqualTo("手机号模板");

        fieldTemplateService.update(new DynamicFormFieldTemplateUpdateDTO()
                .setId(10).setTitle("新标题").setDescription("新描述").setFieldTemplate("{}"));
        assertThat(existing.getTitle()).isEqualTo("新标题");
        verify(fieldTemplateMapper).updateById(existing);

        fieldTemplateService.delete(10);
        verify(fieldTemplateMapper).deleteById(10);

        Page<DynamicFormFieldTemplateDO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(existing));
        when(fieldTemplateMapper.selectFieldTemplatePage(any(), any())).thenReturn(page);
        PageResult<DynamicFormFieldTemplateVO> result = fieldTemplateService.queryPage(new DynamicFormFieldTemplateQueryDTO());
        assertThat(result.getTotal()).isEqualTo(1L);

        assertThatThrownBy(() -> fieldTemplateService.info(null))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("ID 不能为空");
        when(fieldTemplateMapper.selectById(99)).thenReturn(null);
        assertThatThrownBy(() -> fieldTemplateService.info(99))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("不存在");
    }

    @Test
    @DisplayName("字段分组模板 CRUD、分页与异常分支应符合预期")
    void groupTemplateCrudShouldWork() {
        doAnswer(inv -> {
            DynamicFormFieldGroupTemplateDO entity = inv.getArgument(0);
            entity.setId(20);
            return 1;
        }).when(groupTemplateMapper).insert(any(DynamicFormFieldGroupTemplateDO.class));

        Integer id = groupTemplateService.add(new DynamicFormFieldGroupTemplateCreateDTO()
                .setTitle("联系方式分组").setFieldsTemplate("[]").setLinkageRules("[]"));
        assertThat(id).isEqualTo(20);

        DynamicFormFieldGroupTemplateDO existing = new DynamicFormFieldGroupTemplateDO()
                .setId(20).setTitle("联系方式分组").setFieldsTemplate("[]");
        when(groupTemplateMapper.selectById(20)).thenReturn(existing);

        assertThat(groupTemplateService.info(20).getTitle()).isEqualTo("联系方式分组");

        groupTemplateService.update(new DynamicFormFieldGroupTemplateUpdateDTO()
                .setId(20).setTitle("新分组").setFieldsTemplate("[{}]").setLinkageRules("[]"));
        assertThat(existing.getTitle()).isEqualTo("新分组");
        verify(groupTemplateMapper).updateById(existing);

        groupTemplateService.delete(20);
        verify(groupTemplateMapper).deleteById(20);

        Page<DynamicFormFieldGroupTemplateDO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(existing));
        when(groupTemplateMapper.selectGroupTemplatePage(any(), any())).thenReturn(page);
        PageResult<DynamicFormFieldGroupTemplateVO> result = groupTemplateService.queryPage(new DynamicFormFieldGroupTemplateQueryDTO());
        assertThat(result.getTotal()).isEqualTo(1L);

        assertThatThrownBy(() -> groupTemplateService.info(null))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("ID 不能为空");
        when(groupTemplateMapper.selectById(99)).thenReturn(null);
        assertThatThrownBy(() -> groupTemplateService.info(99))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("不存在");
    }

}
