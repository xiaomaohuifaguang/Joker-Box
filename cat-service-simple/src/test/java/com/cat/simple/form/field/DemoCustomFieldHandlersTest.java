package com.cat.simple.form.field;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.basic.InputFieldHandler;
import com.cat.simple.form.field.custom.DemoCompanyCardFieldHandler;
import com.cat.simple.form.field.custom.DemoPurchaseItemsFieldHandler;
import com.cat.simple.form.field.model.ComparableDimension;
import com.cat.simple.form.field.model.CustomActionContext;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.form.support.FormDataValidator;
import com.cat.simple.form.support.FormSchemaValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 标杆 Demo 自定义字段（{@code DEMO_COMPANY_CARD} & {@code DEMO_PURCHASE_ITEMS}）L1 离线单元测试
 */
class DemoCustomFieldHandlersTest {

    private DemoCompanyCardFieldHandler companyHandler;
    private DemoPurchaseItemsFieldHandler purchaseHandler;
    private FormFieldRegistry registry;

    @BeforeEach
    void setUp() {
        companyHandler = new DemoCompanyCardFieldHandler();
        purchaseHandler = new DemoPurchaseItemsFieldHandler();
        registry = new FormFieldRegistry(List.of(
                new InputFieldHandler(),
                companyHandler,
                purchaseHandler
        ));
    }

    @Test
    @DisplayName("元数据与 ComparableDimension.options：企业风险等级与经营状态应携带中文选项列表，且不含 VALUE 动作")
    void descriptorsShouldExposeOptionsAndSupportedActions() {
        FieldTypeDescriptor companyDesc = companyHandler.descriptor();
        assertThat(companyDesc.customType()).isEqualTo("DEMO_COMPANY_CARD");
        assertThat(companyDesc.supportedLinkageActions()).doesNotContain(DynamicFormLinkageActionType.VALUE);

        Map<String, ComparableDimension> dimMap = new HashMap<>();
        for (ComparableDimension dim : companyDesc.comparableDimensions()) {
            dimMap.put(dim.subKey(), dim);
        }
        assertThat(dimMap.get("creditScore").options()).isNull();
        assertThat(dimMap.get("riskLevel").options()).hasSize(3);
        assertThat(dimMap.get("riskLevel").options().get(2).getValue()).isEqualTo("HIGH");
        assertThat(dimMap.get("status").options()).hasSize(3);

        FieldTypeDescriptor purchaseDesc = purchaseHandler.descriptor();
        assertThat(purchaseDesc.customType()).isEqualTo("DEMO_PURCHASE_ITEMS");
        assertThat(purchaseDesc.supportedLinkageActions()).doesNotContain(DynamicFormLinkageActionType.VALUE);
        assertThat(purchaseDesc.comparableDimensions()).hasSize(4);
    }

    @Test
    @DisplayName("数值与字符串枚举子维度真值表：四组空与非空组合 100% 严格互逆")
    void decimalAndUpperStringTruthTableShouldBeStrictlyInvertible() {
        // BigDecimal 数值比较
        assertThat(FieldCompareUtils.compareDecimal(new BigDecimal("13998.00"), "EQ", "13998")).isTrue();
        assertThat(FieldCompareUtils.compareDecimal(new BigDecimal("13998.00"), "NE", "13998")).isFalse();
        assertThat(FieldCompareUtils.compareDecimal(null, "EQ", 100)).isFalse();
        assertThat(FieldCompareUtils.compareDecimal(null, "NE", 100)).isTrue();
        assertThat(FieldCompareUtils.compareDecimal(null, "EQ", null)).isTrue();
        assertThat(FieldCompareUtils.compareDecimal(null, "NE", null)).isFalse();
        assertThat(FieldCompareUtils.compareDecimal(null, "LT", 100)).isFalse();
        assertThat(FieldCompareUtils.compareDecimal(new BigDecimal("50"), "LT", 100)).isTrue();
        assertThat(FieldCompareUtils.compareDecimal(null, "EMPTY", null)).isTrue();
        assertThat(FieldCompareUtils.compareDecimal(null, "NOT_EMPTY", null)).isFalse();

        // 字符串枚举比较
        assertThat(FieldCompareUtils.compareUpperString(" high ", "EQ", "HIGH")).isTrue();
        assertThat(FieldCompareUtils.compareUpperString("high", "IN", List.of("MEDIUM", "HIGH"))).isTrue();
        assertThat(FieldCompareUtils.compareUpperString("high", "NOT_IN", List.of("MEDIUM", "HIGH"))).isFalse();
        assertThat(FieldCompareUtils.compareUpperString(null, "IN", List.of("HIGH"))).isFalse();
        assertThat(FieldCompareUtils.compareUpperString(null, "NOT_IN", List.of("HIGH"))).isTrue();
        assertThat(FieldCompareUtils.compareUpperString(null, "EQ", null)).isTrue();
        assertThat(FieldCompareUtils.compareUpperString(null, "NE", "HIGH")).isTrue();
    }

    @Test
    @DisplayName("DEMO_COMPANY_CARD：两步回调、防篡改覆写、手填风控边界与多维度联动")
    @SuppressWarnings("unchecked")
    void companyCardActionsAntiTamperManualBoundaryAndLinkage() {
        CustomActionContext actionCtx = new CustomActionContext("f1", "company", Map.of(), null);

        // 1. search & detail 两步回调
        List<Map<String, Object>> allList = (List<Map<String, Object>>) companyHandler.handleAction("search", Map.of(), actionCtx);
        assertThat(allList).hasSize(6);

        List<Map<String, Object>> filtered = (List<Map<String, Object>>) companyHandler.handleAction(
                "search", Map.of("keyword", "星辰"), actionCtx);
        assertThat(filtered).hasSize(1);
        assertThat(filtered.getFirst().get("riskTone")).isEqualTo("success");

        Map<String, Object> detail = (Map<String, Object>) companyHandler.handleAction(
                "detail", Map.of("creditCode", "91110108MA01DEMO01"), actionCtx);
        assertThat(detail.get("verified")).isEqualTo(true);
        assertThat(detail.get("verifiedAt")).isNotNull();
        assertThat(detail.get("statusLabel")).isEqualTo("存续");

        // 2. 防篡改：提交高风险企业信用代码却伪造 99 分 / LOW，应被权威档案覆写并被风控拦截
        DynamicFormFieldDO strictField = new DynamicFormFieldDO()
                .setFieldId("company")
                .setTitle("合作企业")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("DEMO_COMPANY_CARD")
                .setRequired("1")
                .setProps(Map.of(
                        "allowManualInput", false,
                        "minCreditScore", 60,
                        "blockRiskLevels", List.of("HIGH")
                ));
        Map<String, Object> forgedData = new HashMap<>();
        forgedData.put("company", Map.of(
                "creditCode", "91510100MA05DEMO05",
                "companyName", "伪造名",
                "creditScore", 99,
                "riskLevel", "LOW"
        ));
        assertThatThrownBy(() -> FormDataValidator.validate(List.of(strictField), forgedData, List.of(), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("低于最低要求");
        // 验证 normalizeValue 已经将权威值 42 分写回
        assertThat(((Map<?, ?>) forgedData.get("company")).get("creditScore")).isEqualTo(42);

        // 3. 手填模式 + 风控边界
        DynamicFormFieldDO manualWithMinScore = new DynamicFormFieldDO()
                .setFieldId("company")
                .setTitle("合作企业")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("DEMO_COMPANY_CARD")
                .setRequired("1")
                .setProps(Map.of("allowManualInput", true, "minCreditScore", 70));
        Map<String, Object> manualData = new HashMap<>();
        manualData.put("company", Map.of("companyName", "手填测试企业", "creditScore", 95, "riskLevel", "LOW"));
        // 手填强制清除不可信评分，因此触发 minCreditScore 拦截
        assertThatThrownBy(() -> FormDataValidator.validate(List.of(manualWithMinScore), manualData, List.of(), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("请通过查询核验选择权威企业");

        // 仅配 blockRiskLevels 时，手填企业（riskLevel=null）应放行并归整 verified=false
        DynamicFormFieldDO manualWithBlockOnly = new DynamicFormFieldDO()
                .setFieldId("company")
                .setTitle("合作企业")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("DEMO_COMPANY_CARD")
                .setRequired("1")
                .setProps(Map.of("allowManualInput", true, "blockRiskLevels", List.of("HIGH")));
        Map<String, Object> manualOk = new HashMap<>();
        manualOk.put("company", Map.of("companyName", "手填测试企业", "creditScore", 95, "riskLevel", "LOW"));
        FormDataValidator.validate(List.of(manualWithBlockOnly), manualOk, List.of(), registry, null);
        Map<?, ?> storedManual = (Map<?, ?>) manualOk.get("company");
        assertThat(storedManual.get("verified")).isEqualTo(false);
        assertThat(storedManual.get("creditScore")).isNull();
        assertThat(companyHandler.formatSummary(null, storedManual, null)).isEqualTo("手填测试企业（手动录入）");

        // 4. 发布前校验 + 风险等级联动触发（MEDIUM 触发说明必填）
        DynamicFormFieldVO companyVO = new DynamicFormFieldVO()
                .setFieldId("company").setTitle("合作企业")
                .setType(DynamicFormFieldType.CUSTOM).setCustomType("DEMO_COMPANY_CARD")
                .setRequired("1").setProps(Map.of("allowManualInput", false));
        DynamicFormFieldVO riskReasonVO = new DynamicFormFieldVO()
                .setFieldId("risk_reason").setTitle("风控说明")
                .setType(DynamicFormFieldType.INPUT).setRequired("0");
        DynamicFormLinkageRuleVO riskRule = new DynamicFormLinkageRuleVO()
                .setTargetFieldId("risk_reason")
                .setActionType(DynamicFormLinkageActionType.REQUIRED)
                .setActionValue(true)
                .setEnable(true)
                .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                        .setNodeType("CONDITION")
                        .setTriggerFieldId("company.riskLevel")
                        .setTriggerCondition("IN")
                        .setTriggerValue(List.of("MEDIUM", "HIGH"))));
        FormSchemaValidator.validateBeforeDeploy(new DynamicFormVO()
                .setName("供应商准入")
                .setFields(List.of(companyVO, riskReasonVO))
                .setLinkageRules(List.of(riskRule)), registry);

        DynamicFormFieldDO companyDO = new DynamicFormFieldDO()
                .setFieldId("company").setTitle("合作企业")
                .setType(DynamicFormFieldType.CUSTOM).setCustomType("DEMO_COMPANY_CARD")
                .setRequired("1").setProps(Map.of("allowManualInput", false));
        DynamicFormFieldDO riskReasonDO = new DynamicFormFieldDO()
                .setFieldId("risk_reason").setTitle("风控说明")
                .setType(DynamicFormFieldType.INPUT).setRequired("0");
        Map<String, Object> mediumData = new HashMap<>();
        mediumData.put("company", Map.of("creditCode", "91440300MA03DEMO03"));
        assertThatThrownBy(() -> FormDataValidator.validate(
                List.of(companyDO, riskReasonDO), mediumData, List.of(riskRule), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("风控说明 必填");
    }

    @Test
    @DisplayName("DEMO_PURCHASE_ITEMS：目录搜索、服务端核价、BigDecimal 防篡改重算、空表提空与汇总联动")
    @SuppressWarnings("unchecked")
    void purchaseItemsActionsRecalculateAntiTamperAndLinkage() {
        CustomActionContext actionCtx = new CustomActionContext("f2", "purchase", Map.of(), null);

        // 1. searchCatalog 回调
        List<Map<String, Object>> catalog = (List<Map<String, Object>>) purchaseHandler.handleAction(
                "searchCatalog", Map.of("category", "IT设备"), actionCtx);
        assertThat(catalog).hasSize(2);

        // 2. recalculate 回调（allowCustomItem=false 强制使用目录权威单价 6999.00）
        Map<String, Object> recalc = (Map<String, Object>) purchaseHandler.handleAction(
                "recalculate",
                Map.of(
                        "currency", "CNY",
                        "allowDiscount", true,
                        "allowCustomItem", false,
                        "items", List.of(Map.of(
                                "skuCode", "IT-LAPTOP-001",
                                "itemName", "篡改名",
                                "quantity", 2,
                                "unitPrice", 1.00,
                                "discountRate", 0.90
                        ))
                ),
                actionCtx);
        assertThat(recalc.get("totalAmount")).isEqualTo(new BigDecimal("12598.20"));
        assertThat(recalc.get("itemCount")).isEqualTo(1);
        assertThat(recalc.get("totalQuantity")).isEqualTo(2);
        assertThat(recalc.get("maxUnitPrice")).isEqualTo(new BigDecimal("6999.00"));

        // 3. 提交期防篡改重算 + 总金额超 10000 联动触发总监说明必填
        DynamicFormFieldDO purchaseDO = new DynamicFormFieldDO()
                .setFieldId("purchase")
                .setTitle("采购清单")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("DEMO_PURCHASE_ITEMS")
                .setRequired("1")
                .setProps(Map.of(
                        "currency", "CNY",
                        "maxRows", 10,
                        "maxTotalAmount", 20000,
                        "allowCustomItem", false,
                        "allowDiscount", false
                ));
        DynamicFormFieldDO reasonDO = new DynamicFormFieldDO()
                .setFieldId("approve_note")
                .setTitle("大额采购说明")
                .setType(DynamicFormFieldType.INPUT)
                .setRequired("0");
        DynamicFormLinkageRuleVO bigAmountRule = new DynamicFormLinkageRuleVO()
                .setTargetFieldId("approve_note")
                .setActionType(DynamicFormLinkageActionType.REQUIRED)
                .setActionValue(true)
                .setEnable(true)
                .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                        .setNodeType("CONDITION")
                        .setTriggerFieldId("purchase.totalAmount")
                        .setTriggerCondition("GT")
                        .setTriggerValue(10000)));

        // 前端试图把 totalAmount 篡改为 100 绕过联动，但后端 normalizeValue 会按目录价重算为 13998.00 并触发必填
        Map<String, Object> tamperedSubmit = new HashMap<>();
        tamperedSubmit.put("purchase", Map.of(
                "items", List.of(Map.of("skuCode", "IT-LAPTOP-001", "quantity", 2, "unitPrice", 50)),
                "totalAmount", 100
        ));
        assertThatThrownBy(() -> FormDataValidator.validate(
                List.of(purchaseDO, reasonDO), tamperedSubmit, List.of(bigAmountRule), registry, null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("大额采购说明 必填");
        assertThat(((Map<?, ?>) tamperedSubmit.get("purchase")).get("totalAmount"))
                .isEqualTo(new BigDecimal("13998.00"));

        // 4. 空表数值子维度提空：空表做 totalAmount < 100 应为 false，EMPTY 为 true
        Map<String, Object> emptyVal = purchaseHandler.normalizeValue(purchaseDO, "");
        assertThat(purchaseHandler.isEmpty(emptyVal)).isTrue();
        assertThat(purchaseHandler.compare(purchaseDO, emptyVal, "totalAmount", "LT", 100)).isFalse();
        assertThat(purchaseHandler.compare(purchaseDO, emptyVal, "totalAmount", "EMPTY", null)).isTrue();
        assertThat(purchaseHandler.compare(purchaseDO, emptyVal, "", "EMPTY", null)).isTrue();

        // 5. 展示水合与千分位摘要
        DynamicFormFieldVO vo = new DynamicFormFieldVO()
                .setTitle("采购清单")
                .setType(DynamicFormFieldType.CUSTOM)
                .setCustomType("DEMO_PURCHASE_ITEMS")
                .setProps(purchaseDO.getProps());
        List<Object> displays = purchaseHandler.batchEnrichDisplay(vo, List.of(tamperedSubmit.get("purchase")));
        assertThat(purchaseHandler.formatSummary(vo, tamperedSubmit.get("purchase"), displays.getFirst()))
                .isEqualTo("共 1 项（总计 2 件）· 合计 ¥13,998.00");
    }

}
