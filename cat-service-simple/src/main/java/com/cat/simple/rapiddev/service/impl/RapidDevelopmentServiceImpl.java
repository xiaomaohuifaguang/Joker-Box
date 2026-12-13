package com.cat.simple.rapiddev.service.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.rapiddev.mapper.RapidDevelopmentMapper;
import com.cat.simple.rapiddev.model.CodeGenContext;
import com.cat.simple.rapiddev.model.dto.CodeGenRequestDTO;
import com.cat.simple.rapiddev.model.entity.ColumnMeta;
import com.cat.simple.rapiddev.model.entity.TableMeta;
import com.cat.simple.rapiddev.model.vo.CodeGenPreviewVO;
import com.cat.simple.rapiddev.model.vo.GeneratedTreeNodeVO;
import com.cat.simple.rapiddev.model.vo.TableSummaryVO;
import com.cat.simple.rapiddev.service.RapidDevelopmentService;
import freemarker.template.Configuration;
import freemarker.template.Template;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.view.freemarker.FreeMarkerConfigurer;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 代码生成业务实现。
 * <p>
 * 驱动 FreeMarker 模板渲染，顶层拆分为 {@code backendTree} 与 {@code frontendTree}（已折叠纯中间空目录），
 * 预览、接入文档目录树与 ZIP 打包共享同一数据源。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RapidDevelopmentServiceImpl implements RapidDevelopmentService {

    public static final String NODE_TYPE_DIR = "dir";
    public static final String NODE_TYPE_FILE = "file";

    private static final String BACKEND_TPL_PREFIX = "rapiddev/backend/";
    private static final String FRONTEND_TPL_PREFIX = "rapiddev/frontend/";
    private static final String FRONTEND_PATH_PREFIX = "frontend/";

    private static final Comparator<GeneratedTreeNodeVO> TREE_NODE_COMPARATOR = Comparator
            .comparing((GeneratedTreeNodeVO n) -> NODE_TYPE_FILE.equals(n.getType()))
            .thenComparing(GeneratedTreeNodeVO::getName, String.CASE_INSENSITIVE_ORDER);

    private static final List<TemplateSpec> BACKEND_TEMPLATES = List.of(
            new TemplateSpec(BACKEND_TPL_PREFIX + "do.java.ftl",
                    ctx -> ctx.getEntityName() + "DO.java",
                    ctx -> ctx.getJavaSourceRoot() + "/model/entity/" + ctx.getEntityName() + "DO.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "create-dto.java.ftl",
                    ctx -> ctx.getEntityName() + "CreateDTO.java",
                    ctx -> ctx.getJavaSourceRoot() + "/model/dto/" + ctx.getEntityName() + "CreateDTO.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "update-dto.java.ftl",
                    ctx -> ctx.getEntityName() + "UpdateDTO.java",
                    ctx -> ctx.getJavaSourceRoot() + "/model/dto/" + ctx.getEntityName() + "UpdateDTO.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "query-dto.java.ftl",
                    ctx -> ctx.getEntityName() + "QueryDTO.java",
                    ctx -> ctx.getJavaSourceRoot() + "/model/dto/" + ctx.getEntityName() + "QueryDTO.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "vo.java.ftl",
                    ctx -> ctx.getEntityName() + "VO.java",
                    ctx -> ctx.getJavaSourceRoot() + "/model/vo/" + ctx.getEntityName() + "VO.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "convert.java.ftl",
                    ctx -> ctx.getEntityName() + "Convert.java",
                    ctx -> ctx.getJavaSourceRoot() + "/model/convert/" + ctx.getEntityName() + "Convert.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "mapper.java.ftl",
                    ctx -> ctx.getEntityName() + "Mapper.java",
                    ctx -> ctx.getJavaSourceRoot() + "/mapper/" + ctx.getEntityName() + "Mapper.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "mapper.xml.ftl",
                    ctx -> ctx.getEntityName() + "Mapper.xml",
                    ctx -> ctx.getResourceRoot() + "/" + ctx.getMapperXmlDir() + "/" + ctx.getEntityName() + "Mapper.xml",
                    "xml"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "service.java.ftl",
                    ctx -> ctx.getEntityName() + "Service.java",
                    ctx -> ctx.getJavaSourceRoot() + "/service/" + ctx.getEntityName() + "Service.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "service-impl.java.ftl",
                    ctx -> ctx.getEntityName() + "ServiceImpl.java",
                    ctx -> ctx.getJavaSourceRoot() + "/service/impl/" + ctx.getEntityName() + "ServiceImpl.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "controller.java.ftl",
                    ctx -> ctx.getEntityName() + "Controller.java",
                    ctx -> ctx.getJavaSourceRoot() + "/controller/" + ctx.getEntityName() + "Controller.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "readme.md.ftl",
                    ctx -> "README.md",
                    ctx -> ctx.getJavaSourceRoot() + "/README.md",
                    "markdown")
    );

    private static final List<TemplateSpec> TEST_TEMPLATES = List.of(
            new TemplateSpec(BACKEND_TPL_PREFIX + "service-test.java.ftl",
                    ctx -> ctx.getEntityName() + "ServiceImplTest.java",
                    ctx -> ctx.getTestSourceRoot() + "/service/impl/" + ctx.getEntityName() + "ServiceImplTest.java",
                    "java"),
            new TemplateSpec(BACKEND_TPL_PREFIX + "controller-web-test.java.ftl",
                    ctx -> ctx.getEntityName() + "ControllerWebTest.java",
                    ctx -> ctx.getTestSourceRoot() + "/controller/" + ctx.getEntityName() + "ControllerWebTest.java",
                    "java")
    );

    /**
     * 前端标准 CRUD 模板（Next.js App Router + React 19 + shadcn/ui，统一加 {@code frontend/} 顶层前缀）
     */
    private static final List<TemplateSpec> FRONTEND_TEMPLATES = List.of(
            new TemplateSpec(FRONTEND_TPL_PREFIX + "types.ts.ftl",
                    ctx -> ctx.getKebabName() + ".ts",
                    ctx -> FRONTEND_PATH_PREFIX + "types/" + ctx.getKebabName() + ".ts",
                    "ts"),
            new TemplateSpec(FRONTEND_TPL_PREFIX + "api.ts.ftl",
                    ctx -> ctx.getEntityVarName() + ".ts",
                    ctx -> FRONTEND_PATH_PREFIX + "lib/api/" + ctx.getEntityVarName() + ".ts",
                    "ts"),
            new TemplateSpec(FRONTEND_TPL_PREFIX + "use-page.ts.ftl",
                    ctx -> "use" + ctx.getEntityName() + "Page.ts",
                    ctx -> FRONTEND_PATH_PREFIX + "hooks/use" + ctx.getEntityName() + "Page.ts",
                    "ts"),
            new TemplateSpec(FRONTEND_TPL_PREFIX + "form-dialog.tsx.ftl",
                    ctx -> ctx.getEntityName() + "FormDialog.tsx",
                    ctx -> FRONTEND_PATH_PREFIX + "app/console/" + ctx.getKebabName()
                            + "/_components/" + ctx.getEntityName() + "FormDialog.tsx",
                    "tsx"),
            new TemplateSpec(FRONTEND_TPL_PREFIX + "page.tsx.ftl",
                    ctx -> "page.tsx",
                    ctx -> FRONTEND_PATH_PREFIX + "app/console/" + ctx.getKebabName() + "/page.tsx",
                    "tsx")
    );

    private final RapidDevelopmentMapper rapidDevelopmentMapper;
    private final FreeMarkerConfigurer freeMarkerConfigurer;

    @Override
    public List<TableSummaryVO> listTables(String search) {
        String keyword = StringUtils.hasText(search) ? search.trim() : null;
        List<TableMeta> tables = rapidDevelopmentMapper.selectTables(keyword);
        if (CollectionUtils.isEmpty(tables)) {
            return List.of();
        }
        return tables.stream()
                .map(t -> new TableSummaryVO(t.getTableName(), t.getTableComment(), t.getCreateTime()))
                .toList();
    }

    @Override
    public CodeGenPreviewVO generate(CodeGenRequestDTO request) {
        CodeGenContext ctx = loadContext(request);
        List<TemplateSpec> backendSpecs = new ArrayList<>(BACKEND_TEMPLATES);
        if (request.isIncludeTests()) {
            backendSpecs.addAll(TEST_TEMPLATES);
        }
        List<RenderedFile> backendFiles = renderTemplates(backendSpecs, ctx);
        List<RenderedFile> frontendFiles = request.isIncludeFrontend()
                ? renderTemplates(FRONTEND_TEMPLATES, ctx)
                : List.of();

        List<GeneratedTreeNodeVO> backendTree = buildFileTree(backendFiles);
        List<GeneratedTreeNodeVO> frontendTree = buildFileTree(frontendFiles);
        String readme = buildGuideMarkdown(ctx, backendTree, frontendTree);

        return new CodeGenPreviewVO()
                .setTableName(ctx.getTableName())
                .setTableComment(ctx.getTableComment())
                .setDomainPackage(ctx.getDomainPackage())
                .setEntityName(ctx.getEntityName())
                .setReadme(readme)
                .setFileCount(backendFiles.size() + frontendFiles.size())
                .setBackendTree(backendTree)
                .setFrontendTree(frontendTree);
    }

    @Override
    public void downloadZip(CodeGenRequestDTO request, HttpServletResponse response) {
        CodeGenPreviewVO preview = generate(request);
        String zipName = preview.getTableName() + "-code.zip";
        String encodedFileName = URLEncoder.encode(zipName, StandardCharsets.UTF_8).replace("+", "%20");

        response.setContentType("application/zip");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encodedFileName);

        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream(), StandardCharsets.UTF_8)) {
            writeTreeEntries(preview.getBackendTree(), zip);
            writeTreeEntries(preview.getFrontendTree(), zip);
            zip.putNextEntry(new ZipEntry("GEN-GUIDE.md"));
            zip.write(preview.getReadme().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.finish();
        } catch (IOException ex) {
            log.error("[RapidDev] 打包代码 ZIP 失败 tableName={}", preview.getTableName(), ex);
            throw new BaseBusinessException("生成代码压缩包失败: " + ex.getMessage());
        }
    }

    private void writeTreeEntries(List<GeneratedTreeNodeVO> nodes, ZipOutputStream zip) throws IOException {
        for (GeneratedTreeNodeVO node : nodes) {
            if (NODE_TYPE_FILE.equals(node.getType())) {
                zip.putNextEntry(new ZipEntry(node.getPath()));
                zip.write(node.getContent().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            } else {
                writeTreeEntries(node.getChildren(), zip);
            }
        }
    }

    private CodeGenContext loadContext(CodeGenRequestDTO request) {
        if (request == null || !StringUtils.hasText(request.getTableName())) {
            throw new BaseBusinessException("表名不能为空");
        }
        String tableName = request.getTableName().trim();
        TableMeta tableMeta = rapidDevelopmentMapper.selectTableByName(tableName);
        if (tableMeta == null) {
            throw new BaseBusinessException("数据表不存在: " + tableName);
        }
        List<ColumnMeta> columns = rapidDevelopmentMapper.selectColumnsByTableName(tableName);
        if (CollectionUtils.isEmpty(columns)) {
            throw new BaseBusinessException("数据表未定义任何列: " + tableName);
        }
        return CodeGenContext.build(tableMeta, columns, request);
    }

    private List<RenderedFile> renderTemplates(List<TemplateSpec> specs, CodeGenContext ctx) {
        if (CollectionUtils.isEmpty(specs)) {
            return List.of();
        }
        Configuration freemarkerCfg = freeMarkerConfigurer.getConfiguration();
        List<RenderedFile> files = new ArrayList<>(specs.size());
        for (TemplateSpec spec : specs) {
            String rendered = renderTemplate(freemarkerCfg, spec.templatePath(), ctx);
            files.add(new RenderedFile(
                    spec.fileNameFn().apply(ctx),
                    spec.relativePathFn().apply(ctx),
                    spec.language(),
                    rendered
            ));
        }
        return files;
    }

    private String renderTemplate(Configuration configuration, String templatePath, CodeGenContext ctx) {
        try {
            Template template = configuration.getTemplate(templatePath, StandardCharsets.UTF_8.name());
            return FreeMarkerTemplateUtils.processTemplateIntoString(template, ctx);
        } catch (Exception ex) {
            log.error("[RapidDev] FreeMarker 模板渲染失败 template={}, table={}", templatePath, ctx.getTableName(), ex);
            throw new BaseBusinessException("代码模板渲染失败[" + templatePath + "]: " + ex.getMessage());
        }
    }

    /**
     * 将渲染后的平铺文件装配为目录树，并自动折叠纯中间空目录（仅目录与目录合并，绝不将文件并入目录）
     */
    static List<GeneratedTreeNodeVO> buildFileTree(List<RenderedFile> files) {
        if (CollectionUtils.isEmpty(files)) {
            return List.of();
        }
        TreeBuilderNode root = new TreeBuilderNode("", "");
        for (RenderedFile file : files) {
            String[] segments = file.path().split("/");
            TreeBuilderNode current = root;
            StringBuilder accPath = new StringBuilder();
            for (int i = 0; i < segments.length; i++) {
                String seg = segments[i];
                if (!accPath.isEmpty()) {
                    accPath.append('/');
                }
                accPath.append(seg);
                String fullPath = accPath.toString();
                boolean isLast = (i == segments.length - 1);
                if (isLast) {
                    TreeBuilderNode leaf = new TreeBuilderNode(seg, fullPath);
                    leaf.file = file;
                    current.children.put(seg, leaf);
                } else {
                    current = current.children.computeIfAbsent(seg, k -> new TreeBuilderNode(seg, fullPath));
                }
            }
        }
        return root.children.values().stream()
                .map(RapidDevelopmentServiceImpl::toCompactTreeNode)
                .sorted(TREE_NODE_COMPARATOR)
                .toList();
    }

    private static GeneratedTreeNodeVO toCompactTreeNode(TreeBuilderNode node) {
        if (node.file != null) {
            return new GeneratedTreeNodeVO()
                    .setName(node.name)
                    .setPath(node.fullPath)
                    .setType(NODE_TYPE_FILE)
                    .setLanguage(node.file.language())
                    .setContent(node.file.content());
        }
        List<GeneratedTreeNodeVO> children = node.children.values().stream()
                .map(RapidDevelopmentServiceImpl::toCompactTreeNode)
                .sorted(TREE_NODE_COMPARATOR)
                .toList();

        // 仅当当前目录仅有唯一子节点且该子节点同为目录时折叠合并（IDEA Compact Middle Packages 风格）
        if (children.size() == 1 && NODE_TYPE_DIR.equals(children.getFirst().getType())) {
            GeneratedTreeNodeVO onlyDir = children.getFirst();
            return new GeneratedTreeNodeVO()
                    .setName(node.name + "/" + onlyDir.getName())
                    .setPath(onlyDir.getPath())
                    .setType(NODE_TYPE_DIR)
                    .setChildren(onlyDir.getChildren());
        }
        return new GeneratedTreeNodeVO()
                .setName(node.name)
                .setPath(node.fullPath)
                .setType(NODE_TYPE_DIR)
                .setChildren(children);
    }

    private String buildGuideMarkdown(CodeGenContext ctx,
                                      List<GeneratedTreeNodeVO> backendTree,
                                      List<GeneratedTreeNodeVO> frontendTree) {
        List<GeneratedTreeNodeVO> allRoots = new ArrayList<>(backendTree.size() + frontendTree.size());
        allRoots.addAll(backendTree);
        allRoots.addAll(frontendTree);
        String frontendSection = frontendTree.isEmpty() ? "" : """

                ## 前端接入步骤

                1. 将 `frontend/` 内生成的目录拷贝至前端仓库根目录；
                2. 在 `types/index.ts` 末尾手动追加导出（不自动覆写现有索引文件）：
                   ```ts
                   export * from "./%s";
                   ```
                3. 在后台「菜单管理」注册路由 `/console/%s`（权限由 `app/console/layout.tsx` 的 `<RequireAdmin>` 统一守卫，无需页面内重复包裹）。
                """.formatted(ctx.getKebabName(), ctx.getKebabName());
        return """
                # %s 代码生成接入说明

                - **源表名**：`%s`
                - **目标服务模块**：`%s`
                - **业务域包名**：`%s`
                - **推荐路由前缀**：`%s`
                - **推荐 OpenAPI 分组**：在 `application-dev.yaml` 的 `springdoc.group-configs` 中新增 `%s` 扫描包
                %s
                ## 生成目录结构

                ```text
                %s
                ```
                """.formatted(
                ctx.getTableComment(),
                ctx.getTableName(),
                ctx.getServiceModule(),
                ctx.getDomainFullPackage(),
                ctx.getRoutePath(),
                ctx.getDomainFullPackage(),
                frontendSection,
                renderTreeText(allRoots)
        );
    }

    static String renderTreeText(List<GeneratedTreeNodeVO> fileTree) {
        StringBuilder sb = new StringBuilder();
        renderTreeNodes(fileTree, sb, "");
        return sb.toString().stripTrailing();
    }

    private static void renderTreeNodes(List<GeneratedTreeNodeVO> nodes, StringBuilder sb, String prefix) {
        for (int i = 0; i < nodes.size(); i++) {
            GeneratedTreeNodeVO node = nodes.get(i);
            boolean last = (i == nodes.size() - 1);
            sb.append(prefix).append(last ? "└── " : "├── ").append(node.getName()).append('\n');
            if (NODE_TYPE_DIR.equals(node.getType())) {
                renderTreeNodes(node.getChildren(), sb, prefix + (last ? "    " : "│   "));
            }
        }
    }

    private record TemplateSpec(
            String templatePath,
            Function<CodeGenContext, String> fileNameFn,
            Function<CodeGenContext, String> relativePathFn,
            String language
    ) {
    }

    record RenderedFile(
            String name,
            String path,
            String language,
            String content
    ) {
    }

    private static final class TreeBuilderNode {
        private final String name;
        private final String fullPath;
        private final Map<String, TreeBuilderNode> children = new LinkedHashMap<>();
        private RenderedFile file;

        TreeBuilderNode(String name, String fullPath) {
            this.name = name;
            this.fullPath = fullPath;
        }
    }

}
