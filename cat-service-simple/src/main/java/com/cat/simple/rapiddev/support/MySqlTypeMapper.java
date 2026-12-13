package com.cat.simple.rapiddev.support;

import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 轻量级 MySQL 列类型至 Java / TypeScript 类型映射与命名转换工具（无 {@code mybatis-plus-generator} 重依赖）。
 * <p>
 * 严格遵循《03-实体与模型拆分规范》：{@code BIGINT} 映射为 Java {@code Long} 与 TS {@code string}，
 * 防止前端 JS 超过安全整数精度丢失。
 */
public final class MySqlTypeMapper {

    private static final String DEFAULT_TABLE_PREFIX = "cat_";

    private MySqlTypeMapper() {
    }

    /**
     * 类型映射结果
     *
     * @param javaType   Java 简类名（如 {@code Integer}、{@code Long}、{@code LocalDateTime}）
     * @param javaImport 需要 import 的全限定类名（{@code java.lang.*} 为 {@code null}）
     * @param tsType     TypeScript 类型（如 {@code number}、{@code string}、{@code boolean}）
     */
    public record MappedType(String javaType, String javaImport, String tsType) {
    }

    /**
     * 将 MySQL {@code DATA_TYPE} 与 {@code COLUMN_TYPE} 映射为标准化 Java / TS 类型
     */
    public static MappedType map(String dataType, String columnType) {
        String dt = dataType == null ? "" : dataType.trim().toLowerCase(Locale.ROOT);
        String ct = columnType == null ? "" : columnType.trim().toLowerCase(Locale.ROOT);

        if ("bit".equals(dt) && (ct.startsWith("bit(1)") || "bit".equals(ct))) {
            return new MappedType("Boolean", null, "boolean");
        }
        if ("tinyint".equals(dt) && ct.startsWith("tinyint(1)")) {
            return new MappedType("Boolean", null, "boolean");
        }
        return switch (dt) {
            case "tinyint", "smallint", "mediumint", "int", "integer", "year" ->
                    new MappedType("Integer", null, "number");
            case "bigint" ->
                    new MappedType("Long", null, "string");
            case "decimal", "numeric" ->
                    new MappedType("BigDecimal", "java.math.BigDecimal", "number");
            case "double" ->
                    new MappedType("Double", null, "number");
            case "float" ->
                    new MappedType("Float", null, "number");
            case "boolean", "bool" ->
                    new MappedType("Boolean", null, "boolean");
            case "date" ->
                    new MappedType("LocalDate", "java.time.LocalDate", "string");
            case "time" ->
                    new MappedType("LocalTime", "java.time.LocalTime", "string");
            case "datetime", "timestamp" ->
                    new MappedType("LocalDateTime", "java.time.LocalDateTime", "string");
            default ->
                    new MappedType("String", null, "string");
        };
    }

    /**
     * 去除标准前缀 {@code cat_} 后转为大驼峰实体名（如 {@code cat_code_table -> CodeTable}）
     */
    public static String tableToEntityName(String tableName) {
        return toUpperCamel(stripTablePrefix(tableName));
    }

    /**
     * 去除标准前缀 {@code cat_} 后转为小驼峰变量/路由名（如 {@code cat_code_table -> codeTable}）
     */
    public static String tableToEntityVarName(String tableName) {
        return toLowerCamel(stripTablePrefix(tableName));
    }

    /**
     * 去除标准前缀 {@code cat_} 后转为全小写业务域包名（如 {@code cat_code_table -> codetable}）
     */
    public static String tableToDomainPackage(String tableName) {
        String stripped = stripTablePrefix(tableName);
        String normalized = stripped.replace("_", "").toLowerCase(Locale.ROOT);
        return StringUtils.hasText(normalized) ? normalized : "module";
    }

    /**
     * 去除标准前缀 {@code cat_} 后转为短横线命名（如 {@code cat_code_table -> code-table}），供前端路由与文件名使用
     */
    public static String tableToKebabName(String tableName) {
        String stripped = stripTablePrefix(tableName);
        if (!StringUtils.hasText(stripped)) {
            return "module";
        }
        String normalized = stripped.trim()
                .replaceAll("[_\\s]+", "-")
                .replaceAll("-+", "-")
                .replaceAll("^-|-$", "")
                .toLowerCase(Locale.ROOT);
        return StringUtils.hasText(normalized) ? normalized : "module";
    }

    /**
     * 下划线列名转小驼峰属性名（如 {@code create_time -> createTime}）
     */
    public static String toLowerCamel(String name) {
        String upper = toUpperCamel(name);
        if (upper.isEmpty()) {
            return "";
        }
        return Character.toLowerCase(upper.charAt(0)) + upper.substring(1);
    }

    /**
     * 下划线名称转大驼峰（如 {@code code_table -> CodeTable}）
     */
    public static String toUpperCamel(String name) {
        if (!StringUtils.hasText(name)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        boolean capitalizeNext = true;
        for (char c : name.trim().toCharArray()) {
            if (c == '_' || c == '-' || c == ' ') {
                capitalizeNext = true;
            } else if (capitalizeNext) {
                sb.append(Character.toUpperCase(c));
                capitalizeNext = false;
            } else {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    private static String stripTablePrefix(String tableName) {
        if (!StringUtils.hasText(tableName)) {
            return "";
        }
        String trimmed = tableName.trim();
        if (trimmed.toLowerCase(Locale.ROOT).startsWith(DEFAULT_TABLE_PREFIX)
                && trimmed.length() > DEFAULT_TABLE_PREFIX.length()) {
            return trimmed.substring(DEFAULT_TABLE_PREFIX.length());
        }
        return trimmed;
    }

}
