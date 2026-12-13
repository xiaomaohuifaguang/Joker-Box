package com.cat.simple.rapiddev.model;

import com.cat.simple.rapiddev.model.dto.CodeGenRequestDTO;
import com.cat.simple.rapiddev.model.entity.ColumnMeta;
import com.cat.simple.rapiddev.model.entity.TableMeta;
import com.cat.simple.rapiddev.support.MySqlTypeMapper;
import lombok.Data;
import lombok.experimental.Accessors;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 代码生成 FreeMarker 模板渲染上下文（由 {@link TableMeta} + {@link ColumnMeta} + {@link CodeGenRequestDTO} 预编译装配）
 */
@Data
@Accessors(chain = true)
public class CodeGenContext {

    private static final Set<String> AUDIT_COLUMNS = Set.of(
            "deleted", "create_time", "update_time", "create_by", "update_by"
    );

    private static final Set<String> LARGE_TEXT_TYPES = Set.of(
            "text", "mediumtext", "longtext", "json", "blob", "mediumblob", "longblob"
    );

    private String tableName;
    private String tableComment;
    private String entityName;
    private String entityVarName;
    private String serviceModule;
    private String basePackage;
    private String domainPackage;
    private String domainFullPackage;
    private String kebabName;
    private String routePath;
    private String mapperXmlDir;

    private FieldModel primaryKey;
    private FieldModel displayTitleField;
    private boolean hasLogicDelete;
    private boolean hasCreateTime;
    private boolean hasUpdateTime;

    private List<FieldModel> fields = new ArrayList<>();
    private List<FieldModel> createFields = new ArrayList<>();
    private List<FieldModel> updateFields = new ArrayList<>();
    private List<FieldModel> voFields = new ArrayList<>();
    private List<FieldModel> searchableFields = new ArrayList<>();

    private Set<String> doImports = new LinkedHashSet<>();
    private Set<String> createDtoImports = new LinkedHashSet<>();
    private Set<String> updateDtoImports = new LinkedHashSet<>();
    private Set<String> voImports = new LinkedHashSet<>();

    /**
     * 预编译单个表列的模板元数据模型
     */
    @Data
    @Accessors(chain = true)
    public static class FieldModel {
        private String columnName;
        private String fieldName;
        private String fieldNameCap;
        private String dataType;
        private String javaType;
        private String javaImport;
        private String tsType;
        private String comment;
        private boolean primaryKey;
        private boolean autoIncrement;
        private boolean nullable;
        private boolean logicDelete;
        private boolean createTimeField;
        private boolean updateTimeField;
        private boolean sensitive;
        private boolean largeText;
        private Long maxLength;
    }

    /**
     * 基于表与列元数据构建完整模板上下文
     */
    public static CodeGenContext build(TableMeta table, List<ColumnMeta> columns, CodeGenRequestDTO request) {
        CodeGenContext ctx = new CodeGenContext();
        String tableName = table.getTableName();
        String tableComment = StringUtils.hasText(table.getTableComment())
                ? sanitizeComment(table.getTableComment())
                : tableName;

        String serviceModule = StringUtils.hasText(request.getServiceModule())
                ? request.getServiceModule().trim()
                : "cat-service-simple";
        String basePackage = StringUtils.hasText(request.getBasePackage())
                ? request.getBasePackage().trim()
                : "com.cat.simple";
        String domainPackage = StringUtils.hasText(request.getDomainName())
                ? request.getDomainName().trim().toLowerCase(Locale.ROOT)
                : MySqlTypeMapper.tableToDomainPackage(tableName);

        ctx.setTableName(tableName);
        ctx.setTableComment(tableComment);
        ctx.setEntityName(MySqlTypeMapper.tableToEntityName(tableName));
        ctx.setEntityVarName(MySqlTypeMapper.tableToEntityVarName(tableName));
        ctx.setServiceModule(serviceModule);
        ctx.setBasePackage(basePackage);
        ctx.setDomainPackage(domainPackage);
        ctx.setDomainFullPackage(basePackage + "." + domainPackage);
        ctx.setKebabName(MySqlTypeMapper.tableToKebabName(tableName));
        ctx.setRoutePath("/" + ctx.getEntityVarName());
        ctx.setMapperXmlDir("mapper/" + domainPackage);

        for (ColumnMeta col : columns) {
            FieldModel fm = toFieldModel(col);
            ctx.fields.add(fm);

            if (fm.isPrimaryKey() && ctx.primaryKey == null) {
                ctx.primaryKey = fm;
            }
            if (fm.isLogicDelete()) {
                ctx.hasLogicDelete = true;
            }
            if (fm.isCreateTimeField()) {
                ctx.hasCreateTime = true;
            }
            if (fm.isUpdateTimeField()) {
                ctx.hasUpdateTime = true;
            }

            addImport(ctx.doImports, fm.getJavaImport());

            boolean isAudit = AUDIT_COLUMNS.contains(fm.getColumnName().toLowerCase(Locale.ROOT));
            if (!isAudit && !(fm.isPrimaryKey() && fm.isAutoIncrement())) {
                ctx.createFields.add(fm);
                addImport(ctx.createDtoImports, fm.getJavaImport());
            }
            if (!isAudit && !fm.isPrimaryKey()) {
                ctx.updateFields.add(fm);
                addImport(ctx.updateDtoImports, fm.getJavaImport());
            }
            if (!fm.isLogicDelete() && !fm.isSensitive()) {
                ctx.voFields.add(fm);
                addImport(ctx.voImports, fm.getJavaImport());
            }
            if (ctx.searchableFields.size() < 3
                    && "String".equals(fm.getJavaType())
                    && !fm.isPrimaryKey()
                    && !fm.isLogicDelete()
                    && !fm.isSensitive()
                    && !fm.isLargeText()) {
                ctx.searchableFields.add(fm);
            }
        }

        if (ctx.primaryKey == null && !ctx.fields.isEmpty()) {
            FieldModel fallbackPk = ctx.fields.getFirst();
            fallbackPk.setPrimaryKey(true);
            ctx.primaryKey = fallbackPk;
            ctx.updateFields.remove(fallbackPk);
            ctx.searchableFields.remove(fallbackPk);
        }
        if (ctx.primaryKey != null) {
            addImport(ctx.updateDtoImports, ctx.primaryKey.getJavaImport());
        }
        ctx.displayTitleField = !ctx.searchableFields.isEmpty()
                ? ctx.searchableFields.getFirst()
                : ctx.primaryKey;
        return ctx;
    }

    private static FieldModel toFieldModel(ColumnMeta col) {
        String colName = col.getColumnName();
        String lowerCol = colName.toLowerCase(Locale.ROOT);
        String fieldName = MySqlTypeMapper.toLowerCamel(colName);
        String fieldNameCap = MySqlTypeMapper.toUpperCamel(colName);
        MySqlTypeMapper.MappedType mapped = MySqlTypeMapper.map(col.getDataType(), col.getColumnType());
        boolean isPk = "PRI".equalsIgnoreCase(col.getColumnKey());
        boolean isAuto = isPk && col.getExtra() != null && col.getExtra().toLowerCase(Locale.ROOT).contains("auto_increment");
        boolean isNullable = "YES".equalsIgnoreCase(col.getIsNullable());
        boolean isDeleted = "deleted".equals(lowerCol);
        boolean isCreateTime = "create_time".equals(lowerCol);
        boolean isUpdateTime = "update_time".equals(lowerCol);
        boolean isSensitive = isSensitiveColumn(lowerCol);
        String comment = StringUtils.hasText(col.getColumnComment())
                ? sanitizeComment(col.getColumnComment())
                : fieldName;

        String dataType = col.getDataType() == null ? "" : col.getDataType().toLowerCase(Locale.ROOT);
        return new FieldModel()
                .setColumnName(colName)
                .setFieldName(fieldName)
                .setFieldNameCap(fieldNameCap)
                .setDataType(dataType)
                .setJavaType(mapped.javaType())
                .setJavaImport(mapped.javaImport())
                .setTsType(mapped.tsType())
                .setComment(comment)
                .setPrimaryKey(isPk)
                .setAutoIncrement(isAuto)
                .setNullable(isNullable)
                .setLogicDelete(isDeleted)
                .setCreateTimeField(isCreateTime)
                .setUpdateTimeField(isUpdateTime)
                .setSensitive(isSensitive)
                .setLargeText(LARGE_TEXT_TYPES.contains(dataType))
                .setMaxLength(col.getCharacterMaximumLength());
    }

    private static boolean isSensitiveColumn(String lowerCol) {
        return lowerCol.contains("password")
                || lowerCol.contains("secret")
                || lowerCol.contains("api_key")
                || lowerCol.contains("apikey")
                || lowerCol.contains("private_key");
    }

    private static void addImport(Set<String> imports, String fqcn) {
        if (StringUtils.hasText(fqcn)) {
            imports.add(fqcn);
        }
    }

    private static String sanitizeComment(String raw) {
        return raw.replace("\r", " ")
                .replace("\n", " ")
                .replace("\"", "'")
                .trim();
    }

    public String getJavaSourceRoot() {
        return serviceModule + "/src/main/java/" + domainFullPackage.replace('.', '/');
    }

    public String getTestSourceRoot() {
        return serviceModule + "/src/test/java/" + domainFullPackage.replace('.', '/');
    }

    public String getResourceRoot() {
        return serviceModule + "/src/main/resources";
    }

}
