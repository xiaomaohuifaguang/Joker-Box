package com.cat.simple.process.service.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.model.dto.FormDataSubmitDTO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.ProcessDefinitionFormMapper;
import com.cat.simple.process.mapper.ProcessInstanceFormMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.mapper.ProcessNodeFieldPermissionMapper;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessInstanceFormDO;
import com.cat.simple.process.model.entity.ProcessNodeFieldPermissionDO;
import com.cat.simple.process.model.vo.TaskFormVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessFormServiceImpl 单元测试")
class ProcessFormServiceImplTest {

    @Mock private ProcessInstanceMapper processInstanceMapper;
    @Mock private ProcessInstanceFormMapper processInstanceFormMapper;
    @Mock private ProcessDefinitionFormMapper processDefinitionFormMapper;
    @Mock private ProcessNodeFieldPermissionMapper processNodeFieldPermissionMapper;
    @Mock private DynamicFormService dynamicFormService;

    private ProcessFormServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProcessFormServiceImpl(
                processInstanceMapper, processInstanceFormMapper,
                processDefinitionFormMapper, processNodeFieldPermissionMapper, dynamicFormService);
    }

    @Test
    @DisplayName("saveDraftBindings：禁止绑定 DRAFT 版本表单")
    void saveDraftBindingsRejectsDraftFormVersion() {
        ProcessDefinitionFormDO badGlobal = new ProcessDefinitionFormDO()
                .setFormId("form-1").setFormVersion("DRAFT");
        assertThrows(BaseBusinessException.class,
                () -> service.saveDraftBindings(1, badGlobal, List.of(), List.of(), "10"));
    }

    @Test
    @DisplayName("renderStartForm：按节点权限注入字段 permission，未配置字段默认 VISIBLE")
    void renderStartFormAppliesPermissions() {
        when(processDefinitionFormMapper.selectOne(any()))
                .thenReturn(new ProcessDefinitionFormDO()
                        .setBindType(ProcessConstants.BIND_TYPE_NODE)
                        .setInheritMainForm(ProcessConstants.INHERIT_MAIN_FORM_YES))
                .thenReturn(new ProcessDefinitionFormDO()
                        .setBindType(ProcessConstants.BIND_TYPE_GLOBAL)
                        .setFormId("form-1").setFormVersion("1"));
        when(processNodeFieldPermissionMapper.selectList(any())).thenReturn(List.of(
                new ProcessNodeFieldPermissionDO().setFieldKey("amount").setPermission(ProcessConstants.PERM_REQUIRED)
        ));
        DynamicFormVO formVO = new DynamicFormVO()
                .setId("form-1")
                .setFields(List.of(
                        new DynamicFormFieldVO().setFieldId("amount"),
                        new DynamicFormFieldVO().setFieldId("remark")
                ));
        when(dynamicFormService.info("form-1", "1", true)).thenReturn(formVO);

        TaskFormVO taskForm = service.renderStartForm(1, "1", "start1");
        assertNotNull(taskForm);
        assertEquals(ProcessConstants.PERM_REQUIRED, taskForm.getGlobalForm().getFields().get(0).getPermission());
        assertEquals(ProcessConstants.PERM_VISIBLE, taskForm.getGlobalForm().getFields().get(1).getPermission());
        verify(dynamicFormService).assertPublishedVersionExists("form-1", "1");
    }

    @Test
    @DisplayName("saveGlobalFormData 与 getGlobalFieldValues：经由 DynamicFormService 读写")
    void saveAndReadGlobalFormData() {
        when(processInstanceFormMapper.selectOne(any())).thenReturn(null);
        when(processDefinitionFormMapper.selectOne(any())).thenReturn(
                new ProcessDefinitionFormDO().setFormId("form-1").setFormVersion("2"));
        when(dynamicFormService.saveFormData(any(FormDataSubmitDTO.class), eq("10"))).thenReturn("fi-1");

        service.saveGlobalFormData(9, 1, "1", "start1", Map.of("amount", 88), "10");
        verify(processInstanceFormMapper).insert(any(ProcessInstanceFormDO.class));

        when(processInstanceFormMapper.selectOne(any())).thenReturn(
                new ProcessInstanceFormDO().setFormInstanceId("fi-1"));
        when(dynamicFormService.listFieldInstances("fi-1")).thenReturn(List.of(
                new DynamicFormFieldVO().setFieldId("amount").setValue(88)
        ));
        Map<String, Object> values = service.getGlobalFieldValues(9);
        assertEquals(88, values.get("amount"));
    }

    @Test
    @DisplayName("renderTaskForm（4参重载）：直接复用定义版本，不重查实例表且不查多余全局绑定")
    void renderTaskFormFourArgSkipsInstanceAndGlobalBindingQueries() {
        when(processInstanceFormMapper.selectOne(any())).thenReturn(
                new ProcessInstanceFormDO().setFormInstanceId("fi-99"));
        when(processDefinitionFormMapper.selectOne(any())).thenReturn(
                new ProcessDefinitionFormDO()
                        .setBindType(ProcessConstants.BIND_TYPE_NODE)
                        .setInheritMainForm(ProcessConstants.INHERIT_MAIN_FORM_YES));
        when(processNodeFieldPermissionMapper.selectList(any())).thenReturn(List.of(
                new ProcessNodeFieldPermissionDO().setFieldKey("reason").setPermission(ProcessConstants.PERM_REQUIRED)));
        when(dynamicFormService.infoInstance("fi-99")).thenReturn(new DynamicFormVO()
                .setId("form-1")
                .setFields(List.of(new DynamicFormFieldVO().setFieldId("reason"))));

        TaskFormVO vo = service.renderTaskForm(99, 1, "2", "mgr");
        assertNotNull(vo);
        assertEquals(ProcessConstants.PERM_REQUIRED, vo.getGlobalForm().getFields().get(0).getPermission());
        verifyNoInteractions(processInstanceMapper);
        verify(processDefinitionFormMapper, times(1)).selectOne(any());
    }

}
