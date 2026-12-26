package com.cat.simple.rapiddev.service.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.rapiddev.mapper.RapidDevelopmentMapper;
import com.cat.simple.rapiddev.model.dto.CodeGenRequestDTO;
import com.cat.simple.rapiddev.model.entity.ColumnMeta;
import com.cat.simple.rapiddev.model.entity.TableMeta;
import com.cat.simple.rapiddev.model.vo.CodeGenPreviewVO;
import com.cat.simple.rapiddev.model.vo.GeneratedTreeNodeVO;
import com.cat.simple.rapiddev.model.vo.TableSummaryVO;
import com.cat.simple.rapiddev.support.MySqlTypeMapper;
import freemarker.cache.ClassTemplateLoader;
import freemarker.template.Configuration;
import freemarker.template.TemplateExceptionHandler;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.view.freemarker.FreeMarkerConfigurer;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RapidDevelopmentServiceImpl 与 MySqlTypeMapper L1 单元测试（真实 FreeMarker 引擎端到端校验全部 14 后端 + 5 前端模板）
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RapidDevelopmentServiceImpl 单元测试")
class RapidDevelopmentServiceImplTest {

    @Mock
    private RapidDevelopmentMapper rapidDevelopmentMapper;

    private FreeMarkerConfigurer freeMarkerConfigurer;

    private RapidDevelopmentServiceImpl rapidDevelopmentService;

    @BeforeEach
    void setUp() {
        Configuration cfg = new Configuration(Configuration.VERSION_2_3_34);
        cfg.setTemplateLoader(new ClassTemplateLoader(getClass(), "/templates"));
        cfg.setDefaultEncoding(StandardCharsets.UTF_8.name());
        cfg.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);

        freeMarkerConfigurer = new FreeMarkerConfigurer();
        freeMarkerConfigurer.setConfiguration(cfg);
        rapidDevelopmentService = new RapidDevelopmentServiceImpl(rapidDevelopmentMapper, freeMarkerConfigurer);
    }

    @Test
    @DisplayName("MySqlTypeMapper 应准确映射全量 MySQL 类型与表名/列名命名规则")
    void typeMapperShouldCoverAllTypesAndNamingRules() {
        assertThat(MySqlTypeMapper.map("bit", "bit(1)"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Boolean", null, "boolean"));
        assertThat(MySqlTypeMapper.map("bit", "bit"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Boolean", null, "boolean"));
        assertThat(MySqlTypeMapper.map("tinyint", "tinyint(1)"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Boolean", null, "boolean"));
        assertThat(MySqlTypeMapper.map("tinyint", "tinyint(4)"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Integer", null, "number"));
        assertThat(MySqlTypeMapper.map("int", "int(11)"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Integer", null, "number"));
        assertThat(MySqlTypeMapper.map("bigint", "bigint(20)"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Long", null, "string"));
        assertThat(MySqlTypeMapper.map("decimal", "decimal(10,2)"))
                .isEqualTo(new MySqlTypeMapper.MappedType("BigDecimal", "java.math.BigDecimal", "number"));
        assertThat(MySqlTypeMapper.map("double", "double"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Double", null, "number"));
        assertThat(MySqlTypeMapper.map("float", "float"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Float", null, "number"));
        assertThat(MySqlTypeMapper.map("boolean", "boolean"))
                .isEqualTo(new MySqlTypeMapper.MappedType("Boolean", null, "boolean"));
        assertThat(MySqlTypeMapper.map("date", "date"))
                .isEqualTo(new MySqlTypeMapper.MappedType("LocalDate", "java.time.LocalDate", "string"));
        assertThat(MySqlTypeMapper.map("time", "time"))
                .isEqualTo(new MySqlTypeMapper.MappedType("LocalTime", "java.time.LocalTime", "string"));
        assertThat(MySqlTypeMapper.map("datetime", "datetime"))
                .isEqualTo(new MySqlTypeMapper.MappedType("LocalDateTime", "java.time.LocalDateTime", "string"));
        assertThat(MySqlTypeMapper.map("varchar", "varchar(64)"))
                .isEqualTo(new MySqlTypeMapper.MappedType("String", null, "string"));
        assertThat(MySqlTypeMapper.map(null, null))
                .isEqualTo(new MySqlTypeMapper.MappedType("String", null, "string"));

        assertThat(MySqlTypeMapper.tableToEntityName("cat_code_table")).isEqualTo("CodeTable");
        assertThat(MySqlTypeMapper.tableToEntityVarName("cat_code_table")).isEqualTo("codeTable");
        assertThat(MySqlTypeMapper.tableToDomainPackage("cat_code_table")).isEqualTo("codetable");
        assertThat(MySqlTypeMapper.tableToKebabName("cat_code_table")).isEqualTo("code-table");
        assertThat(MySqlTypeMapper.tableToKebabName("cat_website")).isEqualTo("website");
        assertThat(MySqlTypeMapper.tableToKebabName("custom_item")).isEqualTo("custom-item");
        assertThat(MySqlTypeMapper.tableToKebabName("   ")).isEqualTo("module");
        assertThat(MySqlTypeMapper.tableToKebabName("___")).isEqualTo("module");
        assertThat(MySqlTypeMapper.tableToEntityName("custom_item")).isEqualTo("CustomItem");
        assertThat(MySqlTypeMapper.tableToEntityName("cat_")).isEqualTo("Cat");
        assertThat(MySqlTypeMapper.tableToDomainPackage("   ")).isEqualTo("module");
        assertThat(MySqlTypeMapper.toLowerCamel("")).isEmpty();
        assertThat(MySqlTypeMapper.toUpperCamel("foo-bar_baz test")).isEqualTo("FooBarBazTest");
    }

    @Test
    @DisplayName("listTables 应支持关键字裁剪、空关键字与空结果")
    void listTablesShouldTrimSearchAndHandleEmpty() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 10, 12, 0);
        when(rapidDevelopmentMapper.selectTables("user")).thenReturn(List.of(
                new TableMeta().setTableName("cat_user").setTableComment("用户表").setCreateTime(now)
        ));
        when(rapidDevelopmentMapper.selectTables(null)).thenReturn(List.of());

        List<TableSummaryVO> matched = rapidDevelopmentService.listTables("  user  ");
        assertThat(matched).hasSize(1);
        assertThat(matched.getFirst().getTableName()).isEqualTo("cat_user");
        assertThat(matched.getFirst().getTableComment()).isEqualTo("用户表");
        assertThat(matched.getFirst().getCreateTime()).isEqualTo(now);

        assertThat(rapidDevelopmentService.listTables("   ")).isEmpty();
        verify(rapidDevelopmentMapper).selectTables(null);
    }

    @Test
    @DisplayName("generate 应端到端渲染 14 后端 + 5 前端全部 19 个模板并满足目录树折叠与字段规范")
    void generateShouldRenderAllBackendAndFrontendTemplatesEndToEnd() {
        String tableName = "cat_sample_order";
        when(rapidDevelopmentMapper.selectTableByName(tableName)).thenReturn(
                new TableMeta().setTableName(tableName).setTableComment("示例\"订单\"\n主表")
        );
        when(rapidDevelopmentMapper.selectColumnsByTableName(tableName)).thenReturn(richOrderColumns());

        // 默认 includeTests=true 且 includeFrontend=true
        CodeGenRequestDTO request = new CodeGenRequestDTO().setTableName(tableName);
        assertThat(request.isIncludeTests()).isTrue();
        assertThat(request.isIncludeFrontend()).isTrue();

        CodeGenPreviewVO preview = rapidDevelopmentService.generate(request);

        assertThat(preview.getTableName()).isEqualTo(tableName);
        assertThat(preview.getTableComment()).isEqualTo("示例'订单' 主表");
        assertThat(preview.getDomainPackage()).isEqualTo("sampleorder");
        assertThat(preview.getEntityName()).isEqualTo("SampleOrder");
        assertThat(preview.getFileCount()).isEqualTo(19);
        assertThat(preview.getReadme())
                .contains("cat_sample_order", "/sampleOrder", "SampleOrderController.java")
                .contains("export * from \"./sample-order\";")
                .contains("/console/sample-order");

        // 1. 校验后端目录树折叠与排序
        assertThat(preview.getBackendTree()).hasSize(1);
        GeneratedTreeNodeVO srcRoot = preview.getBackendTree().getFirst();
        assertThat(srcRoot.getName()).isEqualTo("cat-service-simple/src");
        assertThat(srcRoot.getPath()).isEqualTo("cat-service-simple/src");
        assertThat(srcRoot.getType()).isEqualTo(RapidDevelopmentServiceImpl.NODE_TYPE_DIR);
        assertThat(srcRoot.getContent()).isNull();
        assertThat(srcRoot.getChildren()).extracting(GeneratedTreeNodeVO::getName)
                .containsExactly("main", "test/java/com/cat/simple/sampleorder");

        GeneratedTreeNodeVO mainDir = srcRoot.getChildren().getFirst();
        assertThat(mainDir.getChildren()).extracting(GeneratedTreeNodeVO::getName)
                .containsExactly("java/com/cat/simple/sampleorder", "resources/mapper/sampleorder");

        GeneratedTreeNodeVO mapperXmlDir = mainDir.getChildren().get(1);
        assertThat(mapperXmlDir.getType()).isEqualTo(RapidDevelopmentServiceImpl.NODE_TYPE_DIR);
        assertThat(mapperXmlDir.getChildren()).hasSize(1);
        assertThat(mapperXmlDir.getChildren().getFirst().getName()).isEqualTo("SampleOrderMapper.xml");

        GeneratedTreeNodeVO domainJavaDir = mainDir.getChildren().getFirst();
        assertThat(domainJavaDir.getChildren()).extracting(GeneratedTreeNodeVO::getName)
                .containsExactly("controller", "mapper", "model", "service", "README.md");

        // 2. 校验前端目录树顶层前缀 frontend/ 与 5 个标准文件
        assertThat(preview.getFrontendTree()).hasSize(1);
        GeneratedTreeNodeVO frontendRoot = preview.getFrontendTree().getFirst();
        assertThat(frontendRoot.getName()).isEqualTo("frontend");
        assertThat(frontendRoot.getPath()).isEqualTo("frontend");
        assertThat(frontendRoot.getChildren()).extracting(GeneratedTreeNodeVO::getName)
                .containsExactly("app/console/sample-order", "hooks", "lib/api", "types");

        // 3. 校验后端 14 个叶子文件内容
        List<GeneratedTreeNodeVO> backendLeaves = collectFiles(preview.getBackendTree());
        assertThat(backendLeaves).hasSize(14);
        assertThat(backendLeaves.stream().filter(f -> "java".equals(f.getLanguage())).count()).isEqualTo(12);
        assertThat(backendLeaves.stream().filter(f -> "xml".equals(f.getLanguage())).count()).isEqualTo(1);
        assertThat(backendLeaves.stream().filter(f -> "markdown".equals(f.getLanguage())).count()).isEqualTo(1);

        Map<String, GeneratedTreeNodeVO> backendByName = indexByName(backendLeaves);
        assertThat(backendByName.get("SampleOrderDO.java").getContent())
                .contains("@TableName(\"cat_sample_order\")")
                .contains("@TableId(value = \"id\", type = IdType.AUTO)")
                .contains("@TableLogic")
                .contains("FieldFill.INSERT")
                .contains("FieldFill.INSERT_UPDATE")
                .contains("private BigDecimal amount;")
                .contains("private Long tenantId;");

        assertThat(backendByName.get("SampleOrderVO.java").getContent())
                .contains("private Integer id;", "private String orderNo;")
                .doesNotContain("passwordHash", "apiKey", "private String deleted;");

        assertThat(backendByName.get("SampleOrderCreateDTO.java").getContent())
                .contains("@NotBlank(message = \"订单编号不能为空\")")
                .doesNotContain("private Integer id;", "createTime", "deleted");

        assertThat(backendByName.get("SampleOrderUpdateDTO.java").getContent())
                .contains("@NotNull(message = \"主键不能为空\")", "private Integer id;")
                .contains("访问密码（留空则保留原值）")
                .doesNotContain("updateTime", "访问密码不能为空");

        assertThat(backendByName.get("SampleOrderServiceImpl.java").getContent())
                .contains("if (StringUtils.hasText(dto.getPasswordHash()))");

        assertThat(backendByName.get("SampleOrderMapper.xml").getContent())
                .contains("FROM cat_sample_order", "deleted = '0'", "CONCAT('%', #{query.search}, '%')", "order_no LIKE")
                .doesNotContain("content LIKE", "password_hash LIKE");

        assertThat(backendByName.get("SampleOrderController.java").getContent())
                .contains("@RequestMapping(\"/sampleOrder\")", "@GetMapping(\"/info\")",
                        "@PostMapping(\"/add\")", "@PostMapping(\"/update\")",
                        "@PostMapping(\"/remove\")", "@PostMapping(\"/queryPage\")");

        // 4. 校验前端 5 个叶子文件内容（覆盖全量 9 种类型 + React 19 prevKey + shadcn/ui + 无 FreeMarker 转义损坏）
        List<GeneratedTreeNodeVO> frontendLeaves = collectFiles(preview.getFrontendTree());
        assertThat(frontendLeaves).hasSize(5);
        Map<String, GeneratedTreeNodeVO> frontendByName = indexByName(frontendLeaves);

        String typesCode = frontendByName.get("sample-order.ts").getContent();
        String voBlock = typesCode.substring(0, typesCode.indexOf("export interface SampleOrderPageParam"));
        assertThat(voBlock)
                .contains("export interface SampleOrder {")
                .contains("id: number;")
                .contains("tenantId: string;")
                .contains("enabled: boolean;")
                .doesNotContain("passwordHash", "apiKey", "deleted");
        assertThat(typesCode)
                .contains("export interface SampleOrderCreatePayload {")
                .contains("passwordHash: string;")
                .contains("export interface SampleOrderUpdatePayload {")
                .contains("passwordHash?: string;")
                .doesNotContain("deleted");

        String apiCode = frontendByName.get("sampleOrder.ts").getContent();
        assertThat(apiCode)
                .contains("export async function querySampleOrderPage(")
                .contains("api.post<Page<SampleOrder>>(\"/sampleOrder/queryPage\"")
                .contains("api.get<SampleOrder>(\"/sampleOrder/info\", { id })")
                .contains("api.post<unknown>(\"/sampleOrder/remove\", { params: { id } })");

        String hookCode = frontendByName.get("useSampleOrderPage.ts").getContent();
        assertThat(hookCode)
                .contains("export function useSampleOrderPage(")
                .contains("const depKey = `${search}|${current}|${size}|${refreshKey}`;")
                .contains("if (prevKey !== depKey)");

        String dialogCode = frontendByName.get("SampleOrderFormDialog.tsx").getContent();
        assertThat(dialogCode)
                .contains("import { format } from \"date-fns\";")
                .contains("import { Calendar } from \"@/components/ui/calendar\";")
                .contains("import { ObsidianDialogContent } from \"@/components/console/ObsidianDialog\";")
                .contains("import { Switch } from \"@/components/ui/switch\";")
                .contains("import { Textarea } from \"@/components/ui/textarea\";")
                .contains("<ObsidianDialogContent")
                .contains("return v.length === 5 ? `${v}:00` : v;")
                .contains("set(\"expireTime\", `${base} ${normalizeTime(keep)}`);")
                .contains("className=\"field-sizing-fixed h-28 resize-y\"")
                .contains("type=\"number\"")
                .contains("type=\"date\"")
                .contains("type=\"time\"")
                .contains("maxLength={1024}")
                .contains("setReloadKey((k) => k + 1);")
                .contains("if (!editing && !form.passwordHash.trim())")
                .contains("passwordHash: form.passwordHash.trim() || undefined,")
                .contains("passwordHash: form.passwordHash.trim(),")
                .contains("type=\"password\"")
                .contains("placeholder={editing ? \"留空则保留原值\" : \"请输入访问密码\"}")
                .doesNotContain("d.passwordHash", "d.apiKey", "<DialogContent", "</DialogContent>", "DialogFooter");

        String pageCode = frontendByName.get("page.tsx").getContent().replace("\r\n", "\n");
        assertThat(pageCode)
                .contains("import { Badge } from \"@/components/ui/badge\";")
                .contains("import { ConsolePageHeader } from \"@/components/console/ConsolePageHeader\";")
                .contains("import { ConsoleTableCard } from \"@/components/console/ConsoleTableCard\";")
                .contains("import { ObsidianConfirmDialog } from \"@/components/console/ObsidianConfirmDialog\";")
                .contains("export default function SampleOrderManagerPage()")
                .contains("subtitle={`共 ${total.toLocaleString()} 条记录`}")
                .contains("placeholder=\"搜索订单编号 / 订单标题\"")
                .contains("hidden md:table-cell")
                .contains("hidden lg:table-cell")
                .contains("<TableCell className=\"hidden md:table-cell\">\n                    <Skeleton className=\"h-6 w-full\" />")
                .contains("<TableCell className=\"hidden lg:table-cell\">\n                    <Skeleton className=\"h-6 w-full\" />")
                .contains("title={`确认删除「${deleting?.orderNo ?? ''}」？`}")
                .contains("DataPagination")
                .contains("TableEmptyRow")
                .doesNotContain("record.content", "@/components/ui/alert-dialog");
    }

    @Test
    @DisplayName("generate 处理非自增字符串主键、无布尔/大文本/日期时间列与关闭测试/前端开关时应精准按需导入")
    void generateShouldHandleStringPkMinimalFrontendImportsAndToggles() {
        String tableName = "custom_metric";
        when(rapidDevelopmentMapper.selectTableByName(tableName)).thenReturn(
                new TableMeta().setTableName(tableName).setTableComment("")
        );
        when(rapidDevelopmentMapper.selectColumnsByTableName(tableName)).thenReturn(List.of(
                col("metric_id", "varchar", "varchar(32)", "NO", "", "", "", 32L),
                col("stat_date", "date", "date", "NO", "", "", "统计日期", null),
                col("secret_token", "varchar", "varchar(64)", "YES", "", "", "密钥", 64L),
                col("private_key_pem", "varchar", "varchar(64)", "YES", "", "", "私钥", 64L),
                col("apikey_val", "varchar", "varchar(64)", "YES", "", "", "API Key", 64L)
        ));

        // 1. 仅关闭后端测试，开启前端模板：校验非自增主键 + 0 未使用 import
        CodeGenRequestDTO withFrontend = new CodeGenRequestDTO()
                .setTableName(tableName)
                .setServiceModule("cat-service-analytics")
                .setBasePackage("com.cat.analytics")
                .setDomainName("Metric")
                .setIncludeTests(false)
                .setIncludeFrontend(true);

        CodeGenPreviewVO preview = rapidDevelopmentService.generate(withFrontend);

        assertThat(preview.getTableComment()).isEqualTo(tableName);
        assertThat(preview.getDomainPackage()).isEqualTo("metric");
        assertThat(preview.getFileCount()).isEqualTo(17);
        assertThat(preview.getBackendTree().getFirst().getName()).isEqualTo("cat-service-analytics/src/main");

        Map<String, GeneratedTreeNodeVO> backendByName = indexByName(collectFiles(preview.getBackendTree()));
        assertThat(backendByName.get("CustomMetricDO.java").getContent())
                .contains("@TableId(value = \"metric_id\", type = IdType.ASSIGN_ID)")
                .doesNotContain("@TableLogic");
        assertThat(backendByName.get("CustomMetricUpdateDTO.java").getContent())
                .contains("@NotBlank(message = \"metricId不能为空\")")
                .containsOnlyOnce("private String metricId;");
        assertThat(backendByName.get("CustomMetricServiceImpl.java").getContent())
                .contains("StringUtils.hasText(metricId)");
        assertThat(backendByName.get("CustomMetricMapper.xml").getContent())
                .doesNotContain("deleted = '0'");
        assertThat(backendByName.get("CustomMetricConvert.java").getContent())
                .doesNotContain("org.mapstruct.Mapping");

        Map<String, GeneratedTreeNodeVO> frontendByName = indexByName(collectFiles(preview.getFrontendTree()));
        assertThat(frontendByName).hasSize(5);

        // FormDialog：无 boolean/largeText/datetime/time 时绝不生成冗余 import 或 helper；非自增主键编辑态 disabled 且不重复赋值
        String dialogCode = frontendByName.get("CustomMetricFormDialog.tsx").getContent();
        assertThat(dialogCode)
                .contains("disabled={!!editing}")
                .contains("metricId: editing.metricId")
                .contains("metricId: form.metricId.trim()")
                .doesNotContain("date-fns", "Switch", "Textarea", "Popover", "Calendar", "normalizeTime", "parseDateTime");

        // page.tsx：无 boolean 列不导入 Badge，无 searchableFields 时搜索框回退"搜索关键字"，删除标题回退主键 metricId
        String pageCode = frontendByName.get("page.tsx").getContent().replace("\r\n", "\n");
        assertThat(pageCode)
                .contains("placeholder=\"搜索关键字\"")
                .contains("title={`确认删除「${deleting?.metricId ?? ''}」？`}")
                .doesNotContain("@/components/ui/badge");

        // 2. 关闭前端模板：frontendTree 为空，readme 不含前端接入步骤
        CodeGenRequestDTO backendOnly = new CodeGenRequestDTO()
                .setTableName(tableName)
                .setIncludeTests(false)
                .setIncludeFrontend(false);
        CodeGenPreviewVO backendOnlyPreview = rapidDevelopmentService.generate(backendOnly);
        assertThat(backendOnlyPreview.getFileCount()).isEqualTo(12);
        assertThat(backendOnlyPreview.getFrontendTree()).isEmpty();
        assertThat(backendOnlyPreview.getReadme()).doesNotContain("前端接入步骤");
    }

    @Test
    @DisplayName("generate 遇到空入参、表不存在、无列定义或模板异常时应抛出业务异常")
    void generateShouldRejectInvalidInputsAndTemplateErrors() {
        assertThatThrownBy(() -> rapidDevelopmentService.generate(null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("表名不能为空");

        assertThatThrownBy(() -> rapidDevelopmentService.generate(new CodeGenRequestDTO().setTableName("   ")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("表名不能为空");

        when(rapidDevelopmentMapper.selectTableByName("missing_tbl")).thenReturn(null);
        assertThatThrownBy(() -> rapidDevelopmentService.generate(new CodeGenRequestDTO().setTableName("missing_tbl")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("数据表不存在");

        when(rapidDevelopmentMapper.selectTableByName("empty_tbl"))
                .thenReturn(new TableMeta().setTableName("empty_tbl"));
        when(rapidDevelopmentMapper.selectColumnsByTableName("empty_tbl")).thenReturn(List.of());
        assertThatThrownBy(() -> rapidDevelopmentService.generate(new CodeGenRequestDTO().setTableName("empty_tbl")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("未定义任何列");

        FreeMarkerConfigurer brokenConfigurer = new FreeMarkerConfigurer();
        brokenConfigurer.setConfiguration(new Configuration(Configuration.VERSION_2_3_34));
        RapidDevelopmentServiceImpl brokenService = new RapidDevelopmentServiceImpl(rapidDevelopmentMapper, brokenConfigurer);
        when(rapidDevelopmentMapper.selectTableByName("cat_sample_order"))
                .thenReturn(new TableMeta().setTableName("cat_sample_order").setTableComment("订单"));
        when(rapidDevelopmentMapper.selectColumnsByTableName("cat_sample_order")).thenReturn(richOrderColumns());
        assertThatThrownBy(() -> brokenService.generate(new CodeGenRequestDTO().setTableName("cat_sample_order")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("代码模板渲染失败");
    }

    @Test
    @DisplayName("downloadZip 应输出标准 UTF-8 ZIP 压缩包并包含后端 14 文件、前端 5 文件与接入说明")
    void downloadZipShouldWriteValidZipArchive() throws Exception {
        String tableName = "cat_sample_order";
        when(rapidDevelopmentMapper.selectTableByName(tableName)).thenReturn(
                new TableMeta().setTableName(tableName).setTableComment("订单表")
        );
        when(rapidDevelopmentMapper.selectColumnsByTableName(tableName)).thenReturn(richOrderColumns());

        MockHttpServletResponse response = new MockHttpServletResponse();
        rapidDevelopmentService.downloadZip(new CodeGenRequestDTO().setTableName(tableName), response);

        assertThat(response.getContentType()).startsWith("application/zip");
        assertThat(response.getHeader("Content-Disposition")).contains("cat_sample_order-code.zip");

        Map<String, String> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(
                new ByteArrayInputStream(response.getContentAsByteArray()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
                zis.closeEntry();
            }
        }
        assertThat(entries).hasSize(20);
        assertThat(entries).containsKey("GEN-GUIDE.md");
        assertThat(entries.keySet())
                .anyMatch(path -> path.endsWith("SampleOrderController.java"))
                .anyMatch(path -> path.endsWith("SampleOrderMapper.xml"))
                .anyMatch(path -> path.endsWith("SampleOrderServiceImplTest.java"))
                .contains(
                        "frontend/types/sample-order.ts",
                        "frontend/lib/api/sampleOrder.ts",
                        "frontend/hooks/useSampleOrderPage.ts",
                        "frontend/app/console/sample-order/_components/SampleOrderFormDialog.tsx",
                        "frontend/app/console/sample-order/page.tsx"
                );
        assertThat(entries.get("GEN-GUIDE.md")).contains("cat_sample_order", "export * from \"./sample-order\";");
    }

    @Test
    @DisplayName("downloadZip 底层输出流写入失败时应包装为 BaseBusinessException")
    void downloadZipShouldWrapIoException() throws Exception {
        String tableName = "cat_sample_order";
        when(rapidDevelopmentMapper.selectTableByName(tableName)).thenReturn(
                new TableMeta().setTableName(tableName).setTableComment("订单表")
        );
        when(rapidDevelopmentMapper.selectColumnsByTableName(tableName)).thenReturn(richOrderColumns());

        HttpServletResponse failingResponse = mock(HttpServletResponse.class);
        when(failingResponse.getOutputStream()).thenThrow(new IOException("broken pipe"));

        assertThatThrownBy(() -> rapidDevelopmentService.downloadZip(
                new CodeGenRequestDTO().setTableName(tableName), failingResponse))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("生成代码压缩包失败");
    }

    @Test
    @DisplayName("buildFileTree 应正确处理空输入")
    void buildFileTreeShouldHandleEmptyInput() {
        assertThat(RapidDevelopmentServiceImpl.buildFileTree(List.of())).isEmpty();
    }

    private static List<ColumnMeta> richOrderColumns() {
        return List.of(
                col("id", "int", "int(11)", "NO", "PRI", "auto_increment", "主键", null),
                col("tenant_id", "bigint", "bigint(20)", "NO", "", "", "租户ID", null),
                col("order_no", "varchar", "varchar(64)", "NO", "", "", "订单编号", 64L),
                col("title", "varchar", "varchar(1024)", "YES", "", "", "订单标题", 1024L),
                col("sort", "int", "int(11)", "YES", "", "", "排序号", null),
                col("amount", "decimal", "decimal(10,2)", "NO", "", "", "金额", null),
                col("enabled", "tinyint", "tinyint(1)", "NO", "", "", "是否启用", null),
                col("publish_date", "date", "date", "YES", "", "", "发布日期", null),
                col("remind_time", "time", "time", "YES", "", "", "提醒时间", null),
                col("expire_time", "datetime", "datetime", "YES", "", "", "过期时间", null),
                col("content", "text", "text", "YES", "", "", "详情正文", 65535L),
                col("password_hash", "varchar", "varchar(255)", "NO", "", "", "访问密码", 255L),
                col("api_key", "varchar", "varchar(128)", "YES", "", "", "回调密钥", 128L),
                col("deleted", "char", "char(1)", "NO", "", "", "逻辑删除标志", 1L),
                col("create_time", "datetime", "datetime", "YES", "", "", "创建时间", null),
                col("update_time", "datetime", "datetime", "YES", "", "", "更新时间", null)
        );
    }

    private static ColumnMeta col(String name, String dataType, String columnType,
                                  String nullable, String key, String extra,
                                  String comment, Long maxLen) {
        return new ColumnMeta()
                .setColumnName(name)
                .setDataType(dataType)
                .setColumnType(columnType)
                .setIsNullable(nullable)
                .setColumnKey(key)
                .setExtra(extra)
                .setColumnComment(comment)
                .setCharacterMaximumLength(maxLen);
    }

    private static List<GeneratedTreeNodeVO> collectFiles(List<GeneratedTreeNodeVO> nodes) {
        List<GeneratedTreeNodeVO> files = new ArrayList<>();
        for (GeneratedTreeNodeVO node : nodes) {
            if (RapidDevelopmentServiceImpl.NODE_TYPE_FILE.equals(node.getType())) {
                files.add(node);
            } else if (node.getChildren() != null) {
                files.addAll(collectFiles(node.getChildren()));
            }
        }
        return files;
    }

    private static Map<String, GeneratedTreeNodeVO> indexByName(List<GeneratedTreeNodeVO> files) {
        Map<String, GeneratedTreeNodeVO> map = new LinkedHashMap<>();
        for (GeneratedTreeNodeVO file : files) {
            map.put(file.getName(), file);
        }
        return map;
    }

}
