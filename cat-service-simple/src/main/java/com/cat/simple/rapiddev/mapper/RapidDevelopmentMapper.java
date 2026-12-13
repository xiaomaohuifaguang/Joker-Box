package com.cat.simple.rapiddev.mapper;

import com.cat.simple.rapiddev.model.entity.ColumnMeta;
import com.cat.simple.rapiddev.model.entity.TableMeta;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 代码生成器数据库元数据只读查询 Mapper（基于 {@code information_schema} 预编译查询，杜绝 {@code ${}} 注入）
 */
@Mapper
public interface RapidDevelopmentMapper {

    /**
     * 查询当前数据库全部表摘要（支持按表名/表注释模糊筛选）
     */
    List<TableMeta> selectTables(@Param("search") String search);

    /**
     * 查询单张表的基础元数据
     */
    TableMeta selectTableByName(@Param("tableName") String tableName);

    /**
     * 按列定义顺序查询单张表的全部列元数据
     */
    List<ColumnMeta> selectColumnsByTableName(@Param("tableName") String tableName);

}
