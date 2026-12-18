package com.cat.simple.form.field;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.basic.CascaderFieldHandler;
import com.cat.simple.form.field.basic.CheckboxFieldHandler;
import com.cat.simple.form.field.basic.ColorFieldHandler;
import com.cat.simple.form.field.basic.DateFieldHandler;
import com.cat.simple.form.field.basic.DateRangeFieldHandler;
import com.cat.simple.form.field.basic.DateTimeFieldHandler;
import com.cat.simple.form.field.basic.InputFieldHandler;
import com.cat.simple.form.field.basic.MultiCascaderFieldHandler;
import com.cat.simple.form.field.basic.MultiSelectFieldHandler;
import com.cat.simple.form.field.basic.NumberFieldHandler;
import com.cat.simple.form.field.basic.RadioFieldHandler;
import com.cat.simple.form.field.basic.RateFieldHandler;
import com.cat.simple.form.field.basic.SelectFieldHandler;
import com.cat.simple.form.field.basic.SliderFieldHandler;
import com.cat.simple.form.field.basic.SwitchFieldHandler;
import com.cat.simple.form.field.basic.TableFieldHandler;
import com.cat.simple.form.field.basic.TextareaFieldHandler;
import com.cat.simple.form.field.basic.TimeFieldHandler;
import com.cat.simple.form.field.basic.UploadFieldHandler;
import com.cat.simple.form.field.custom.OrgSelectorFieldHandler;
import com.cat.simple.form.field.custom.OrgUserSelectorFieldHandler;
import com.cat.simple.form.field.custom.UserSelectorFieldHandler;
import com.cat.simple.form.field.model.FieldDefaultValueContext;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.form.support.FormDataValidator;
import com.cat.simple.form.support.FormSchemaValidator;
import com.cat.simple.form.support.LinkageEngine;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.gateway.ConditionOperatorRegistry;
import com.cat.simple.process.engine.gateway.ConditionValueContext;
import com.cat.simple.process.engine.gateway.ConditionValueResolver;
import com.cat.simple.process.engine.gateway.GatewayConditionEngine;
import com.cat.simple.process.engine.gateway.GatewayConditionValidator;
import com.cat.simple.process.enums.NodeFieldCategoryEnum;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import com.cat.simple.system.model.vo.OrgDisplayVO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 动态表单多态字段体系、3 个内置 CUSTOM 组件与双引擎（表单联动 + 流程网关）L1 离线单测
 */
@ExtendWith(MockitoExtension.class)
class CustomFieldHandlersTest {

    @Mock
    private OrgService orgService;

    @Mock
    private UserService userService;

    @Mock
    private DynamicFormService dynamicFormService;

    private OrgSelectorFieldHandler orgHandler;
    private UserSelectorFieldHandler userHandler;
    private OrgUserSelectorFieldHandler orgUserHandler;
    private FormFieldRegistry registry;
    private OrgTreeVO orgTree;

    @BeforeEach
    void setUp() {
        // 组织树：-1(全部) -> 1(总公司) -> 10(研发中心) -> 101(后端组)、102(前端组)；1 -> 20(财务部)
        OrgTreeVO backend = new OrgTreeVO(101, "后端组", 10, "研发中心", List.of());
        OrgTreeVO frontend = new OrgTreeVO(102, "前端组", 10, "研发中心", List.of());
        OrgTreeVO rd = new OrgTreeVO(10, "研发中心", 1, "总公司", List.of(backend, frontend));
        OrgTreeVO finance = new OrgTreeVO(20, "财务部", 1, "总公司", List.of());
        OrgTreeVO hq = new OrgTreeVO(1, "总公司", -1, "全部", List.of(rd, finance));
        orgTree = new OrgTreeVO(-1, "全部", null, null, List.of(hq));

        orgHandler = new OrgSelectorFieldHandler(orgService);
        userHandler = new UserSelectorFieldHandler(userService, orgService);
        orgUserHandler = new OrgUserSelectorFieldHandler(orgService, userService);

        registry = new FormFieldRegistry(List.of(
                new InputFieldHandler(),
                new NumberFieldHandler(),
                new SelectFieldHandler(),
                new MultiSelectFieldHandler(),
                new RadioFieldHandler(),
                new CheckboxFieldHandler(),
                new DateFieldHandler(),
                new DateTimeFieldHandler(),
                new TimeFieldHandler(),
                new SwitchFieldHandler(),
                new TextareaFieldHandler(),
                new UploadFieldHandler(),
                new RateFieldHandler(),
                new SliderFieldHandler(),
                new ColorFieldHandler(),
                new CascaderFieldHandler(),
                new MultiCascaderFieldHandler(),
                new DateRangeFieldHandler(),
                new TableFieldHandler(),
                orgHandler,
                userHandler,
                orgUserHandler
        ));

        lenient().when(orgService.getOrgTree()).thenReturn(orgTree);
        lenient().when(orgService.listSubTreeOrgIds(List.of(10))).thenReturn(List.of(10, 101, 102));
        lenient().when(orgService.listSubTreeOrgIds(List.of(101))).thenReturn(List.of(101));
    }

    @Test
    @DisplayName("FormFieldRegistry 应完整注册 19 种基础字段 + 3 种内置 CUSTOM 字段")
    void registryShouldExposeAll22Descriptors() {
        List<FieldTypeDescriptor> descriptors = registry.listDescriptors();
        assertThat(descriptors).hasSize(22);
        assertThat(descriptors.stream().filter(d -> "CUSTOM".equals(d.category())).map(FieldTypeDescriptor::customType))
                .containsExactly("ORG_SELECTOR", "USER_SELECTOR", "ORG_USER_SELECTOR");
    }

    @Test
    @DisplayName("ORG_ID_LIST / USER_ID_LIST 边界真值表：四组互逆运算符在全部空与非空组合下 100% 互逆")
    void idListTruthTableShouldBeStrictlyInvertible() {
        // 1. actual 非空 & target 非空：多选 EQ 为严格集合相等
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "EQ", 10, orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(10, 20), "EQ", 10, orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(10, 20), "NE", 10, orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(10, 20), "IN", List.of(10, 30), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(10, 20), "NOT_IN", List.of(10, 30), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(10, 20), "CONTAINS_ALL", List.of(20, 10), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(10, 20), "CONTAINS_ALL", List.of(10, 30), orgTree)).isFalse();

        // UNDER_ORG / NOT_UNDER_ORG
        assertThat(FieldCompareUtils.compareIdList(List.of(101), "UNDER_ORG", List.of(10), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(101), "NOT_UNDER_ORG", List.of(10), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(20), "UNDER_ORG", List.of(10), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(20), "NOT_UNDER_ORG", List.of(10), orgTree)).isTrue();

        // 2. actual 空 & target 非空
        assertThat(FieldCompareUtils.compareIdList(List.of(), "EQ", 10, orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "NE", 10, orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "IN", List.of(10), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "NOT_IN", List.of(10), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "UNDER_ORG", List.of(10), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "NOT_UNDER_ORG", List.of(10), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "CONTAINS_ALL", List.of(10), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "EMPTY", null, orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "NOT_EMPTY", null, orgTree)).isFalse();

        // 3. actual 非空 & target 空（兜底）
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "EQ", List.of(), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "NE", List.of(), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "IN", List.of(), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "NOT_IN", List.of(), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "UNDER_ORG", List.of(), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "NOT_UNDER_ORG", List.of(), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(10), "CONTAINS_ALL", List.of(), orgTree)).isFalse();

        // 4. actual 空 & target 空（兜底）
        assertThat(FieldCompareUtils.compareIdList(List.of(), "EQ", List.of(), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "NE", List.of(), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "IN", List.of(), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "NOT_IN", List.of(), orgTree)).isTrue();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "UNDER_ORG", List.of(), orgTree)).isFalse();
        assertThat(FieldCompareUtils.compareIdList(List.of(), "NOT_UNDER_ORG", List.of(), orgTree)).isTrue();
    }

    @Test
    @DisplayName("ORG_SELECTOR：checkStrictly=false 仅允许选叶子部门，多部门用户动态默认值按多选/单选与 rootOrgId 过滤")
    void orgSelectorValidationAndDynamicDefault() {
        DynamicFormFieldDO leafOnlyField = new DynamicFormFieldDO()
                .setFieldId("dept")
                .setTitle("归属部门")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("ORG_SELECTOR")
                .setRequired("1")
                .setProps(Map.of("multiple", false, "checkStrictly", false, "rootOrgId", 10));

        // 选非叶子部门 10 应报错
        Map<String, Object> badData = new HashMap<>(Map.of("dept", List.of(10)));
        assertThatThrownBy(() -> FormDataValidator.validate(List.of(leafOnlyField), badData, List.of(), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("叶子部门");

        // 选子树外部门 20 应报错
        Map<String, Object> outOfRoot = new HashMap<>(Map.of("dept", List.of(20)));
        assertThatThrownBy(() -> FormDataValidator.validate(List.of(leafOnlyField), outOfRoot, List.of(), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("不在允许范围内");

        // 选子树内叶子部门 101 应通过并规整为数组
        Map<String, Object> okData = new HashMap<>(Map.of("dept", 101));
        FormDataValidator.validate(List.of(leafOnlyField), okData, List.of(), registry, null);
        assertThat(okData.get("dept")).isEqualTo(List.of(101));

        // 多部门用户 CURRENT_USER_ORG 动态默认值：多选截断与单选取首个
        LoginUser multiOrgUser = new LoginUser().setUserId(7).setOrgIds(List.of(-1, 20, 101, 102));
        DynamicFormFieldVO multiVo = new DynamicFormFieldVO()
                .setTitle("部门")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("ORG_SELECTOR")
                .setProps(Map.of("multiple", true, "maxCount", 1, "rootOrgId", 10, "defaultValueMode", "CURRENT_USER_ORG"));
        Object resolved = orgHandler.resolveDefaultValue(multiVo, new FieldDefaultValueContext(multiOrgUser, orgTree));
        assertThat(resolved).isEqualTo(List.of(101));
    }

    @Test
    @DisplayName("USER_SELECTOR：部门范围校验、批量水合与已删除用户兜底标记")
    void userSelectorScopeAndDisplayFallback() {
        UserSelectorVO alice = new UserSelectorVO()
                .setId(501).setUsername("alice").setNickname("爱丽丝")
                .setOrgIds(List.of(101)).setOrgNames(List.of("总公司/研发中心/后端组")).setDeleted(false);
        UserSelectorVO bob = new UserSelectorVO()
                .setId(502).setUsername("bob").setNickname("鲍勃")
                .setOrgIds(List.of(20)).setOrgNames(List.of("总公司/财务部")).setDeleted(false);
        when(userService.selectorInitByIds(List.of(501))).thenReturn(List.of(alice));
        when(userService.selectorInitByIds(List.of(502))).thenReturn(List.of(bob));

        DynamicFormFieldDO field = new DynamicFormFieldDO()
                .setFieldId("owner")
                .setTitle("负责人")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("USER_SELECTOR")
                .setRequired("1")
                .setProps(Map.of("multiple", false, "scopeType", "ORG", "scopeIds", List.of(10), "includeSubOrg", true));

        // 501 属于研发中心下级后端组 -> 通过
        Map<String, Object> okData = new HashMap<>(Map.of("owner", List.of(501)));
        FormDataValidator.validate(List.of(field), okData, List.of(), registry, null);

        // 502 属于财务部 -> 越界拒绝
        Map<String, Object> badData = new HashMap<>(Map.of("owner", List.of(502)));
        assertThatThrownBy(() -> FormDataValidator.validate(List.of(field), badData, List.of(), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("不在限定部门范围内");

        // 批量水合：501 正常 + 999 已删除兜底
        when(userService.selectorInitByIds(List.of(501, 999))).thenReturn(List.of(alice));
        DynamicFormFieldVO vo = new DynamicFormFieldVO().setTitle("负责人").setType(DynamicFormFieldType.CUSTOM).setCustomType("USER_SELECTOR");
        List<Object> displays = userHandler.batchEnrichDisplay(vo, List.of(List.of(501, 999)));
        @SuppressWarnings("unchecked")
        List<UserSelectorVO> items = (List<UserSelectorVO>) displays.getFirst();
        assertThat(items).hasSize(2);
        assertThat(items.get(0).getDeleted()).isFalse();
        assertThat(items.get(1).getId()).isEqualTo(999);
        assertThat(items.get(1).getDeleted()).isTrue();
        assertThat(userHandler.formatSummary(vo, List.of(501, 999), items)).isEqualTo("爱丽丝、已删除用户(ID:999)");
    }

    @Test
    @DisplayName("ORG_USER_SELECTOR：双值校验、归属关系校验、子维度联动（fieldId.orgIds UNDER_ORG）与发布校验全链路")
    void orgUserSelectorFullLifecycleAndLinkage() {
        UserSelectorVO alice = new UserSelectorVO()
                .setId(501).setUsername("alice").setNickname("爱丽丝")
                .setOrgIds(List.of(101)).setOrgNames(List.of("总公司/研发中心/后端组")).setDeleted(false);
        UserSelectorVO bob = new UserSelectorVO()
                .setId(502).setUsername("bob").setNickname("鲍勃")
                .setOrgIds(List.of(20)).setOrgNames(List.of("总公司/财务部")).setDeleted(false);
        when(userService.selectorInitByIds(List.of(501))).thenReturn(List.of(alice));
        when(userService.selectorInitByIds(List.of(502))).thenReturn(List.of(bob));

        // 1. 发布前 Schema 校验：含 ORG_USER_SELECTOR 与子维度 orgIds UNDER_ORG 联动规则
        DynamicFormFieldVO orgUserField = new DynamicFormFieldVO()
                .setFieldId("handler_info")
                .setTitle("经办人")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("ORG_USER_SELECTOR")
                .setRequired("1")
                .setProps(Map.of("orgMultiple", false, "userMultiple", false, "includeSubOrg", true, "validateRelation", true));
        DynamicFormFieldVO techNoteField = new DynamicFormFieldVO()
                .setFieldId("tech_note")
                .setTitle("技术说明")
                .setType(DynamicFormFieldType.INPUT)
                .setRequired("0");
        DynamicFormLinkageRuleVO rule = new DynamicFormLinkageRuleVO()
                .setTargetFieldId("tech_note")
                .setActionType(DynamicFormLinkageActionType.REQUIRED)
                .setActionValue(true)
                .setEnable(true)
                .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                        .setNodeType("CONDITION")
                        .setTriggerFieldId("handler_info.orgIds")
                        .setTriggerCondition("UNDER_ORG")
                        .setTriggerValue(List.of(10))));
        DynamicFormVO form = new DynamicFormVO()
                .setName("研发立项单")
                .setFields(List.of(orgUserField, techNoteField))
                .setLinkageRules(List.of(rule));
        FormSchemaValidator.validateBeforeDeploy(form, registry);

        // 2. 运行时联动 + 数据校验：选后端组(101) + 爱丽丝(501) -> 触发 tech_note 必填！
        DynamicFormFieldDO orgUserDO = new DynamicFormFieldDO()
                .setFieldId("handler_info").setTitle("经办人")
                .setType(DynamicFormFieldType.CUSTOM).setCustomType("ORG_USER_SELECTOR")
                .setRequired("1").setProps(orgUserField.getProps());
        DynamicFormFieldDO techNoteDO = new DynamicFormFieldDO()
                .setFieldId("tech_note").setTitle("技术说明")
                .setType(DynamicFormFieldType.INPUT).setRequired("0");

        Map<String, Object> triggerMissingNote = new HashMap<>();
        triggerMissingNote.put("handler_info", Map.of("orgIds", List.of(101), "userIds", List.of(501)));
        assertThatThrownBy(() -> FormDataValidator.validate(
                List.of(orgUserDO, techNoteDO), triggerMissingNote, List.of(rule), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("技术说明 必填");

        // 补齐 tech_note 后通过
        triggerMissingNote.put("tech_note", "架构评审通过");
        FormDataValidator.validate(List.of(orgUserDO, techNoteDO), triggerMissingNote, List.of(rule), registry, null);

        // 部门-人员归属不一致（选研发中心 10 + 财务部鲍勃 502）应拒绝
        Map<String, Object> mismatchRelation = new HashMap<>();
        mismatchRelation.put("handler_info", Map.of("orgIds", List.of(10), "userIds", List.of(502)));
        mismatchRelation.put("tech_note", "x");
        assertThatThrownBy(() -> FormDataValidator.validate(
                List.of(orgUserDO, techNoteDO), mismatchRelation, List.of(rule), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("不属于所选部门范围");

        // 清空态 "" 规整为空双键结构
        assertThat(orgUserHandler.normalizeValue(orgUserDO, ""))
                .isEqualTo(Map.of("orgIds", List.of(), "userIds", List.of()));
    }

    @Test
    @DisplayName("流程网关引擎与校验器：绑定全局表单时委托 DynamicFormService 处理复合字段子维度与扩展运算符")
    void gatewayEngineAndValidatorShouldDelegateFormFieldToDynamicFormService() {
        GatewayConditionEngine engine = new GatewayConditionEngine(
                null, null, new ConditionOperatorRegistry(), new ConditionValueResolver(), null, dynamicFormService);
        GatewayConditionValidator validator = new GatewayConditionValidator(
                new ConditionOperatorRegistry(), dynamicFormService);

        ProcessGatewayConditionNodeVO condNode = new ProcessGatewayConditionNodeVO()
                .setNodeType(ProcessConstants.RULE_NODE_CONDITION)
                .setCategory(NodeFieldCategoryEnum.FORM_FIELD)
                .setFieldKey("handler_info.orgIds")
                .setOperator("UNDER_ORG")
                .setValue(List.of(10));
        ProcessGatewayConditionVO gatewayCond = new ProcessGatewayConditionVO()
                .setSequenceFlowId("flow_1")
                .setSourceNodeId("gw_1")
                .setTargetNodeId("task_1")
                .setConditionType(ProcessConstants.CONDITION_TYPE_CUSTOM)
                .setIsDefault(false)
                .setRuleTree(List.of(condNode));

        // 1. 网关校验委托给 dynamicFormService.validateFieldCondition
        validator.validate(List.of(gatewayCond), "form-1", "1");
        verify(dynamicFormService).validateFieldCondition("form-1", "1", "handler_info.orgIds", "UNDER_ORG", List.of(10));

        // 2. 网关求值按根字段取出复合值并委托给 dynamicFormService.evaluateFieldCondition
        Map<String, Object> actualObj = Map.of("orgIds", List.of(101), "userIds", List.of(501));
        when(dynamicFormService.evaluateFieldCondition("form-1", "1", "handler_info.orgIds", actualObj, "UNDER_ORG", List.of(10)))
                .thenReturn(true);
        boolean matched = engine.evaluateTree(
                List.of(condNode),
                new ConditionValueContext(Map.of("handler_info", actualObj), Map.of()),
                "form-1",
                "1");
        assertThat(matched).isTrue();
    }

    @Test
    @DisplayName("ORG_USER_SELECTOR 批量回显与摘要生成")
    void orgUserSelectorDisplayAndSummary() {
        when(orgService.selectorInitByIds(anyList())).thenReturn(List.of(
                new OrgDisplayVO().setId(101).setName("后端组").setFullPath("总公司/研发中心/后端组").setDeleted(false)
        ));
        when(userService.selectorInitByIds(anyList())).thenReturn(List.of(
                new UserSelectorVO().setId(501).setUsername("alice").setNickname("爱丽丝").setOrgIds(List.of(101)).setDeleted(false)
        ));

        DynamicFormFieldVO vo = new DynamicFormFieldVO()
                .setTitle("经办人")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("ORG_USER_SELECTOR");
        Map<String, Object> raw = Map.of("orgIds", List.of(101), "userIds", List.of(501));
        List<Object> displayList = orgUserHandler.batchEnrichDisplay(vo, List.of(raw));
        assertThat(displayList).hasSize(1);
        assertThat(orgUserHandler.formatSummary(vo, raw, displayList.getFirst()))
                .isEqualTo("总公司/研发中心/后端组 · 爱丽丝");
    }

}
