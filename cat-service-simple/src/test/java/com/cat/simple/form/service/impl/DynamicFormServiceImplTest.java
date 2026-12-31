package com.cat.simple.form.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.FormFieldRegistry;
import com.cat.simple.form.field.custom.UserSelectorFieldHandler;
import com.cat.simple.form.mapper.DynamicFormFieldGroupMapper;
import com.cat.simple.form.mapper.DynamicFormFieldInstanceMapper;
import com.cat.simple.form.mapper.DynamicFormFieldMapper;
import com.cat.simple.form.mapper.DynamicFormInstanceMapper;
import com.cat.simple.form.mapper.DynamicFormLinkageNodeMapper;
import com.cat.simple.form.mapper.DynamicFormLinkageRuleMapper;
import com.cat.simple.form.mapper.DynamicFormMapper;
import com.cat.simple.form.mapper.DynamicFormPublishHistoryMapper;
import com.cat.simple.form.model.dto.DynamicFormCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupDTO;
import com.cat.simple.form.model.dto.DynamicFormLinkageNodeDTO;
import com.cat.simple.form.model.dto.DynamicFormLinkageRuleDTO;
import com.cat.simple.form.model.dto.DynamicFormQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormUpdateDTO;
import com.cat.simple.form.model.dto.FormDataSubmitDTO;
import com.cat.simple.form.model.entity.DynamicFormDO;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupDO;
import com.cat.simple.form.model.entity.DynamicFormFieldInstanceDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDetail;
import com.cat.simple.form.model.entity.DynamicFormLinkageNodeDO;
import com.cat.simple.form.model.entity.DynamicFormLinkageRuleDO;
import com.cat.simple.form.model.entity.DynamicFormPublishHistoryDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormInstanceVO;
import com.cat.simple.form.model.vo.DynamicFormPublishedVersionVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * DynamicFormServiceImpl L1 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DynamicFormServiceImpl 单元测试")
class DynamicFormServiceImplTest {

    @Mock
    private DynamicFormMapper dynamicFormMapper;
    @Mock
    private DynamicFormFieldGroupMapper dynamicFormFieldGroupMapper;
    @Mock
    private DynamicFormFieldMapper dynamicFormFieldMapper;
    @Mock
    private DynamicFormLinkageRuleMapper dynamicFormLinkageRuleMapper;
    @Mock
    private DynamicFormLinkageNodeMapper dynamicFormLinkageNodeMapper;
    @Mock
    private DynamicFormPublishHistoryMapper dynamicFormPublishHistoryMapper;
    @Mock
    private DynamicFormInstanceMapper dynamicFormInstanceMapper;
    @Mock
    private DynamicFormFieldInstanceMapper dynamicFormFieldInstanceMapper;
    @Mock
    private UserService userService;

    @InjectMocks
    private DynamicFormServiceImpl dynamicFormService;

    @BeforeAll
    static void initMybatisLambdaCache() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                DynamicFormFieldDO.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("add / update / delete 应正确持久化分组字段与联动树，并强制状态与本人/管理员权限校验")
    void addUpdateDeleteShouldEnforceStatusAndOwnerOrAdminPermission() {
        loginAs(10, false);
        doAnswer(inv -> {
            DynamicFormDO form = inv.getArgument(0);
            form.setId("form-1");
            return 1;
        }).when(dynamicFormMapper).insert(any(DynamicFormDO.class));
        doAnswer(inv -> {
            DynamicFormLinkageRuleDO r = inv.getArgument(0);
            r.setId("rule-1");
            return 1;
        }).when(dynamicFormLinkageRuleMapper).insert(any(DynamicFormLinkageRuleDO.class));
        doAnswer(inv -> {
            DynamicFormLinkageNodeDO n = inv.getArgument(0);
            if (n.getId() == null) {
                n.setId("node-" + (n.getParentId() == null ? "root" : "child"));
            }
            return 1;
        }).when(dynamicFormLinkageNodeMapper).insert(any(DynamicFormLinkageNodeDO.class));

        DynamicFormCreateDTO createDTO = new DynamicFormCreateDTO()
                .setName("报销单")
                .setDescription("费用报销")
                .setGroups(List.of(new DynamicFormFieldGroupDTO()
                        .setName("基础分组")
                        .setFields(List.of(new DynamicFormFieldDTO()
                                .setFieldId("f1").setTitle("标题").setType(DynamicFormFieldType.INPUT)))))
                .setFields(List.of(new DynamicFormFieldDTO()
                        .setFieldId("f2").setTitle("备注").setType(DynamicFormFieldType.TEXTAREA)))
                .setLinkageRules(List.of(new DynamicFormLinkageRuleDTO()
                        .setName("联动1").setTargetFieldId("f2").setActionType(DynamicFormLinkageActionType.HIDE)
                        .setConditionTree(List.of(new DynamicFormLinkageNodeDTO()
                                .setNodeType("AND")
                                .setChildren(List.of(new DynamicFormLinkageNodeDTO()
                                        .setNodeType("CONDITION").setTriggerFieldId("f1")
                                        .setTriggerCondition("EQ").setTriggerValue("skip")))))));

        String createdId = dynamicFormService.add(createDTO);
        assertThat(createdId).isEqualTo("form-1");
        verify(dynamicFormFieldGroupMapper).insert(any(DynamicFormFieldGroupDO.class));
        verify(dynamicFormLinkageRuleMapper).insert(any(DynamicFormLinkageRuleDO.class));

        // 他人非管理员修改草稿应被 403 拦截
        DynamicFormDO draft = new DynamicFormDO()
                .setId("form-1").setName("报销单").setStatus(FormConstants.STATUS_DRAFT)
                .setVersion(FormConstants.VERSION_DRAFT).setCreateBy("10");
        when(dynamicFormMapper.selectById("form-1")).thenReturn(draft);

        loginAs(20, false);
        assertThatThrownBy(() -> dynamicFormService.update(new DynamicFormUpdateDTO().setId("form-1").setName("篡改")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("仅创建人或管理员");

        // 管理员可以修改与删除他人草稿
        loginAs(1, true);
        dynamicFormService.update(new DynamicFormUpdateDTO().setId("form-1").setName("新报销单"));
        verify(dynamicFormMapper).updateById(draft);
        assertThat(draft.getName()).isEqualTo("新报销单");

        dynamicFormService.delete("form-1");
        verify(dynamicFormMapper).deleteById("form-1");

        // 已发布表单禁止删除或直接修改
        DynamicFormDO published = new DynamicFormDO()
                .setId("form-pub").setStatus(FormConstants.STATUS_PUBLISHED).setCreateBy("10");
        when(dynamicFormMapper.selectById("form-pub")).thenReturn(published);
        assertThatThrownBy(() -> dynamicFormService.delete("form-pub"))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("仅草稿态");
        assertThatThrownBy(() -> dynamicFormService.update(new DynamicFormUpdateDTO().setId("form-pub").setName("x")))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("已发布表单不可直接编辑");
    }

    @Test
    @DisplayName("deploy 与 stop 应正确完成版本号递增、分组与联动树重映射拷贝及发布历史记录")
    void deployAndStopShouldCopySnapshotAndRecordHistory() {
        loginAs(10, false);
        DynamicFormDO form = new DynamicFormDO()
                .setId("f1").setName("请假单").setStatus(FormConstants.STATUS_DRAFT)
                .setVersion(FormConstants.VERSION_DRAFT).setCreateBy("10");
        when(dynamicFormMapper.selectById("f1")).thenReturn(form);

        DynamicFormFieldGroupDO group = new DynamicFormFieldGroupDO()
                .setId("g-old").setFormId("f1").setVersion("DRAFT").setName("基础").setSort(0).setCollapsed("0");
        DynamicFormFieldDO field1 = new DynamicFormFieldDO()
                .setId("fd-1").setFormId("f1").setGroupId("g-old").setVersion("DRAFT")
                .setFieldId("title").setTitle("标题").setType(DynamicFormFieldType.INPUT).setRequired("1").setSpan(24);
        DynamicFormFieldDO field2 = new DynamicFormFieldDO()
                .setId("fd-2").setFormId("f1").setGroupId(null).setVersion("DRAFT")
                .setFieldId("remark").setTitle("备注").setType(DynamicFormFieldType.TEXTAREA).setRequired("0").setSpan(24);
        DynamicFormLinkageRuleDO rule = new DynamicFormLinkageRuleDO()
                .setId("r-old").setFormId("f1").setVersion("DRAFT").setTargetFieldId("remark")
                .setActionType(DynamicFormLinkageActionType.HIDE).setEnable(true).setSortOrder(0);
        DynamicFormLinkageNodeDO rootNode = new DynamicFormLinkageNodeDO()
                .setId("n-root").setRuleId("r-old").setFormId("f1").setVersion("DRAFT")
                .setParentId(null).setNodeType("AND").setSortOrder(0);
        DynamicFormLinkageNodeDO leafNode = new DynamicFormLinkageNodeDO()
                .setId("n-leaf").setRuleId("r-old").setFormId("f1").setVersion("DRAFT")
                .setParentId("n-root").setNodeType("CONDITION").setTriggerFieldId("title")
                .setTriggerCondition("EQ").setTriggerValue("skip").setSortOrder(0);

        when(dynamicFormFieldGroupMapper.selectList(any())).thenReturn(List.of(group));
        when(dynamicFormFieldMapper.selectList(any())).thenReturn(List.of(field1, field2));
        when(dynamicFormLinkageRuleMapper.selectList(any())).thenReturn(List.of(rule));
        when(dynamicFormLinkageNodeMapper.selectList(any())).thenReturn(List.of(rootNode, leafNode));

        String newVersion = dynamicFormService.deploy("f1");
        assertThat(newVersion).isEqualTo("1");
        assertThat(form.getStatus()).isEqualTo(FormConstants.STATUS_PUBLISHED);
        assertThat(form.getVersion()).isEqualTo("1");
        verify(dynamicFormFieldMapper).copyVersion("f1", "DRAFT", "1");
        verify(dynamicFormFieldMapper).deletePhysicsByFormIdAndVersion("f1", "DRAFT");
        verify(dynamicFormPublishHistoryMapper).insert(any(DynamicFormPublishHistoryDO.class));

        // 停用：将版本 1 回拷为 DRAFT，状态改为 -1
        dynamicFormService.stop("f1");
        assertThat(form.getStatus()).isEqualTo(FormConstants.STATUS_STOPPED);
        verify(dynamicFormFieldMapper).copyVersion("f1", "1", "DRAFT");

        // 再次停用非发布态应抛异常
        assertThatThrownBy(() -> dynamicFormService.stop("f1"))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("仅已发布表单");
    }

    @Test
    @DisplayName("queryPage / publishedForms / info 应通过 UserService 回填昵称并按数字版本号降序排列")
    void queryPagePublishedFormsAndInfoShouldWork() {
        DynamicFormDO f1 = new DynamicFormDO()
                .setId("f1").setName("审批单").setVersion("10").setStatus(FormConstants.STATUS_PUBLISHED).setCreateBy("10");
        Page<DynamicFormDO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(f1));
        when(dynamicFormMapper.selectFormPage(any(), any())).thenReturn(page);
        when(userService.getDisplayNamesByIds(List.of(10))).thenReturn(Map.of(10, "爱丽丝"));

        PageResult<DynamicFormVO> result = dynamicFormService.queryPage(new DynamicFormQueryDTO());
        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().getFirst().getCreateByName()).isEqualTo("爱丽丝");

        // publishedForms 按数字版本降序（10 > 2 > 1）
        when(dynamicFormMapper.selectList(any())).thenReturn(List.of(f1));
        LocalDateTime t = LocalDateTime.of(2026, 12, 10, 10, 0);
        when(dynamicFormPublishHistoryMapper.selectList(any())).thenReturn(List.of(
                new DynamicFormPublishHistoryDO().setFormId("f1").setVersion("2").setCreateTime(t),
                new DynamicFormPublishHistoryDO().setFormId("f1").setVersion("10").setCreateTime(t.plusDays(1)),
                new DynamicFormPublishHistoryDO().setFormId("f1").setVersion("1").setCreateTime(t.minusDays(1))
        ));
        List<DynamicFormPublishedVersionVO> published = dynamicFormService.publishedForms("f1");
        assertThat(published).hasSize(1);
        assertThat(published.getFirst().getLatestVersion()).isEqualTo("10");
        assertThat(published.getFirst().getVersions())
                .extracting(DynamicFormPublishedVersionVO.VersionItem::getVersion)
                .containsExactly("10", "2", "1");

        // info 支持已发布表单留空 version 时默认查当前线上版本，也支持指定历史版本
        when(dynamicFormMapper.selectById("f1")).thenReturn(f1);
        when(dynamicFormFieldGroupMapper.selectList(any())).thenReturn(List.of());
        when(dynamicFormFieldMapper.selectList(any())).thenReturn(List.of());
        when(dynamicFormLinkageRuleMapper.selectList(any())).thenReturn(List.of());
        DynamicFormVO latestVo = dynamicFormService.info("f1", null);
        assertThat(latestVo.getId()).isEqualTo("f1");
        assertThat(latestVo.getVersion()).isEqualTo("10");

        DynamicFormVO historyVo = dynamicFormService.info("f1", "2");
        assertThat(historyVo.getId()).isEqualTo("f1");
    }

    @Test
    @DisplayName("submit / saveFormData / infoInstance / queryPageInstance 及流程内部接口应全流程可用")
    void instanceSubmitSaveAndInternalApisShouldWork() {
        loginAs(10, false);
        DynamicFormDO form = new DynamicFormDO()
                .setId("f1").setName("请假单").setVersion("1").setStatus(FormConstants.STATUS_PUBLISHED);
        when(dynamicFormMapper.selectById("f1")).thenReturn(form);
        when(dynamicFormPublishHistoryMapper.exists(any())).thenReturn(true);

        DynamicFormFieldDO fTitle = new DynamicFormFieldDO()
                .setId("fd-1").setFormId("f1").setVersion("1")
                .setFieldId("title").setTitle("标题").setType(DynamicFormFieldType.INPUT).setRequired("1");
        when(dynamicFormFieldMapper.selectList(any())).thenReturn(List.of(fTitle));
        when(dynamicFormLinkageRuleMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            DynamicFormInstanceDO inst = inv.getArgument(0);
            inst.setId("inst-1");
            return 1;
        }).when(dynamicFormInstanceMapper).insert(any(DynamicFormInstanceDO.class));
        when(dynamicFormFieldInstanceMapper.selectList(any())).thenReturn(List.of());

        String instId = dynamicFormService.submit(new FormDataSubmitDTO()
                .setFormId("f1")
                .setData(new HashMap<>(Map.of("title", "年假申请", "extraUnknown", "drop"))));
        assertThat(instId).isEqualTo("inst-1");
        verify(dynamicFormFieldInstanceMapper).insert(any(DynamicFormFieldInstanceDO.class));

        // saveFormData 局部更新已有实例
        DynamicFormInstanceDO existingInst = new DynamicFormInstanceDO()
                .setId("inst-1").setFormId("f1").setVersion("1")
                .setFormData(new HashMap<>(Map.of("title", "旧标题")));
        when(dynamicFormInstanceMapper.selectById("inst-1")).thenReturn(existingInst);
        when(dynamicFormFieldInstanceMapper.selectList(any())).thenReturn(List.of(
                new DynamicFormFieldInstanceDO().setId("fi-1").setFormFieldId("fd-1").setFormInstanceId("inst-1").setVal("旧标题")
        ));
        String updatedInstId = dynamicFormService.saveFormData(new FormDataSubmitDTO()
                .setFormInstanceId("inst-1")
                .setData(new HashMap<>(Map.of("title", "新标题"))), "10");
        assertThat(updatedInstId).isEqualTo("inst-1");
        verify(dynamicFormFieldInstanceMapper).updateById(any(DynamicFormFieldInstanceDO.class));

        // infoInstance 回填实例值，缺失实例抛异常
        when(dynamicFormFieldGroupMapper.selectList(any())).thenReturn(List.of());
        DynamicFormVO instVO = dynamicFormService.infoInstance("inst-1");
        assertThat(instVO.getFormInstanceId()).isEqualTo("inst-1");
        assertThat(instVO.getFields().getFirst().getValue()).isEqualTo("新标题");

        when(dynamicFormInstanceMapper.selectById("missing")).thenReturn(null);
        assertThatThrownBy(() -> dynamicFormService.infoInstance("missing"))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("表单实例不存在");

        // queryPageInstance
        Page<DynamicFormInstanceDetail> instPage = new Page<>(1, 10, 1);
        instPage.setRecords(List.of(new DynamicFormInstanceDetail().setId("inst-1").setFormId("f1").setFormName("请假单")));
        when(dynamicFormInstanceMapper.selectInstancePage(any(), any())).thenReturn(instPage);
        PageResult<DynamicFormInstanceVO> pageRes = dynamicFormService.queryPageInstance(new DynamicFormQueryDTO());
        assertThat(pageRes.getRecords().getFirst().getFormName()).isEqualTo("请假单");

        // 流程内部能力接口
        assertThatCode(() -> dynamicFormService.assertPublishedVersionExists("f1", "1")).doesNotThrowAnyException();
        assertThatThrownBy(() -> dynamicFormService.assertPublishedVersionExists("f1", "DRAFT"))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("禁止绑定 DRAFT");
        assertThat(dynamicFormService.listFieldsByVersion("f1", "1")).hasSize(1);
        when(dynamicFormInstanceMapper.selectFieldInstances("inst-1"))
                .thenReturn(List.of(new DynamicFormFieldVO().setFieldId("title").setValue("新标题")));
        assertThat(dynamicFormService.listFieldInstances("inst-1")).hasSize(1);
        assertThat(dynamicFormService.listFieldInstances("")).isEmpty();
    }

    @Test
    @DisplayName("历史表单实例包含未注册或已关闭开关的 customType 时应安全返回原值与兜底摘要而不抛 500")
    void infoInstanceShouldGracefullyFallbackForUnregisteredCustomType() {
        DynamicFormDO form = new DynamicFormDO()
                .setId("f-demo").setName("历史演示单").setVersion("1").setStatus(FormConstants.STATUS_PUBLISHED);
        DynamicFormInstanceDO inst = new DynamicFormInstanceDO()
                .setId("inst-demo").setFormId("f-demo").setVersion("1")
                .setFormData(new HashMap<>(Map.of(
                        "company", Map.of("companyName", "北京星辰智能科技有限公司", "creditScore", 92),
                        "purchase", Map.of("itemCount", 2, "totalAmount", 13998)
                )));
        DynamicFormFieldDO fCompany = new DynamicFormFieldDO()
                .setId("fd-c").setFormId("f-demo").setVersion("1")
                .setFieldId("company").setTitle("合作企业")
                .setType(DynamicFormFieldType.CUSTOM).setCustomType("DEMO_COMPANY_CARD");
        DynamicFormFieldDO fPurchase = new DynamicFormFieldDO()
                .setId("fd-p").setFormId("f-demo").setVersion("1")
                .setFieldId("purchase").setTitle("采购清单")
                .setType(DynamicFormFieldType.CUSTOM).setCustomType("DEMO_PURCHASE_ITEMS");

        when(dynamicFormInstanceMapper.selectById("inst-demo")).thenReturn(inst);
        when(dynamicFormMapper.selectById("f-demo")).thenReturn(form);
        when(dynamicFormFieldGroupMapper.selectList(any())).thenReturn(List.of());
        when(dynamicFormFieldMapper.selectList(any())).thenReturn(List.of(fCompany, fPurchase));
        when(dynamicFormLinkageRuleMapper.selectList(any())).thenReturn(List.of());

        DynamicFormVO vo = dynamicFormService.infoInstance("inst-demo");
        assertThat(vo.getFields()).hasSize(2);
        assertThat(vo.getFields().get(0).getDisplayValue()).isNull();
        assertThat(vo.getFields().get(0).getDisplaySummary()).isEqualTo("北京星辰智能科技有限公司");
        assertThat(vo.getFields().get(1).getDisplaySummary()).isEqualTo("共 2 项 · 合计 13998");

        // submit 传入不存在或跨表单的 formInstanceId 应显式拒绝
        when(dynamicFormInstanceMapper.selectById("not-exist")).thenReturn(null);
        assertThatThrownBy(() -> dynamicFormService.submit(
                new FormDataSubmitDTO().setFormId("f-demo").setFormInstanceId("not-exist").setData(Map.of())))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("表单实例不存在");

        assertThatThrownBy(() -> dynamicFormService.submit(
                new FormDataSubmitDTO().setFormId("other-form").setFormInstanceId("inst-demo").setData(Map.of())))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("表单实例与当前表单不匹配");
    }

    @Test
    @DisplayName("infoInstance：已发布表单结构走 CacheService 缓存且多个选人字段合并为单次批量回填")
    void infoInstanceUsesPublishedSchemaCacheAndBatchesUserSelectorFields() {
        CacheService mockCache = mock(CacheService.class);
        OrgService mockOrg = mock(OrgService.class);
        UserSelectorFieldHandler userHandler = new UserSelectorFieldHandler(userService, mockOrg);
        FormFieldRegistry registry = new FormFieldRegistry(List.of(userHandler));
        DynamicFormServiceImpl svcWithCache = new DynamicFormServiceImpl(
                dynamicFormMapper, dynamicFormFieldGroupMapper, dynamicFormFieldMapper,
                dynamicFormLinkageRuleMapper, dynamicFormLinkageNodeMapper,
                dynamicFormPublishHistoryMapper, dynamicFormInstanceMapper,
                dynamicFormFieldInstanceMapper, userService, mockOrg, registry, mockCache);

        DynamicFormDO form = new DynamicFormDO()
                .setId("f-batch").setName("批量测试单").setVersion("3").setStatus(FormConstants.STATUS_PUBLISHED);
        DynamicFormInstanceDO inst = new DynamicFormInstanceDO()
                .setId("inst-batch").setFormId("f-batch").setVersion("3")
                .setFormData(new HashMap<>(Map.of("applicant", List.of(10), "reviewer", List.of(20))));
        when(dynamicFormInstanceMapper.selectById("inst-batch")).thenReturn(inst);
        when(dynamicFormMapper.selectById("f-batch")).thenReturn(form);

        DynamicFormServiceImpl.PublishedFormSchema cachedSchema = new DynamicFormServiceImpl.PublishedFormSchema();
        cachedSchema.setGroups(List.of());
        cachedSchema.setFields(List.of(
                new DynamicFormFieldVO().setFieldId("applicant").setTitle("经办人")
                        .setType(DynamicFormFieldType.CUSTOM).setCustomType(UserSelectorFieldHandler.CUSTOM_TYPE),
                new DynamicFormFieldVO().setFieldId("reviewer").setTitle("复核人")
                        .setType(DynamicFormFieldType.CUSTOM).setCustomType(UserSelectorFieldHandler.CUSTOM_TYPE)));
        cachedSchema.setLinkageRules(List.of());
        when(mockCache.getOrLoad(
                eq(FormConstants.PUBLISHED_FORM_SCHEMA.key("f-batch", "3")),
                eq(DynamicFormServiceImpl.PublishedFormSchema.class),
                eq(FormConstants.PUBLISHED_FORM_SCHEMA.ttl()),
                any()))
                .thenReturn(cachedSchema);

        when(userService.selectorInitByIds(anyList())).thenReturn(List.of(
                new UserSelectorVO().setId(10).setUsername("u10").setNickname("张三"),
                new UserSelectorVO().setId(20).setUsername("u20").setNickname("李四")));

        DynamicFormVO vo = svcWithCache.infoInstance("inst-batch");
        assertThat(vo.getFields()).hasSize(2);
        assertThat(vo.getFields().get(0).getDisplaySummary()).isEqualTo("张三");
        assertThat(vo.getFields().get(1).getDisplaySummary()).isEqualTo("李四");
        // 命中缓存：零字段/分组/联动 SQL；2 个选人字段合并为 1 次 selectorInitByIds
        verifyNoInteractions(dynamicFormFieldGroupMapper, dynamicFormFieldMapper, dynamicFormLinkageRuleMapper);
        verify(userService, times(1)).selectorInitByIds(anyList());
    }

    private static void loginAs(int userId, boolean admin) {
        LoginUser user = new LoginUser()
                .setUserId(userId)
                .setUsername("user" + userId)
                .setNickname("用户" + userId)
                .setAdmin(admin);
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

}
