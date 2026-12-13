package com.cat.simple.rapiddev.mapper;

import com.cat.simple.rapiddev.model.entity.ColumnMeta;
import com.cat.simple.rapiddev.model.entity.TableMeta;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RapidDevelopmentMapper L2 联调测试（读取真实 MySQL information_schema，只读无副作用）
 */
@CatMapperIT
@DisplayName("RapidDevelopmentMapper 联调测试")
class RapidDevelopmentMapperIT {

    @Autowired
    private RapidDevelopmentMapper rapidDevelopmentMapper;

    @Test
    @DisplayName("information_schema 表列表、单表详情与列元数据查询应与现有库结构兼容")
    void shouldReadRealInformationSchemaMetadata() {
        List<TableMeta> tables = rapidDevelopmentMapper.selectTables("cat_user");
        assertThat(tables).isNotEmpty();
        assertThat(tables).anyMatch(t -> "cat_user".equalsIgnoreCase(t.getTableName()));

        TableMeta userTable = rapidDevelopmentMapper.selectTableByName("cat_user");
        assertThat(userTable).isNotNull();
        assertThat(userTable.getTableName()).isEqualToIgnoringCase("cat_user");

        List<ColumnMeta> columns = rapidDevelopmentMapper.selectColumnsByTableName("cat_user");
        assertThat(columns).isNotEmpty();
        assertThat(columns).anyMatch(c -> "PRI".equalsIgnoreCase(c.getColumnKey()));
    }

}
