package com.cat.simple.codetable.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.cat.simple.codetable.constant.CodeTableConstants;
import com.cat.simple.codetable.model.entity.CodeItemDO;
import com.cat.simple.codetable.model.entity.CodeTableDO;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CodeTableMapper 与 CodeItemMapper L2 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("CodeTableMapper 与 CodeItemMapper 联调测试")
class CodeTableMapperIT {

    @Autowired
    private CodeTableMapper codeTableMapper;

    @Autowired
    private CodeItemMapper codeItemMapper;

    @Test
    @DisplayName("码表与码表项的写入、查询、清空父级与逻辑删除应与表结构完全兼容")
    void codeTableAndItemCrudShouldMatchDatabaseSchema() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        CodeTableDO table = new CodeTableDO();
        table.setCode("it_code_" + suffix);
        table.setName("联调码表_" + suffix);
        table.setTree(CodeTableConstants.TREE_TRUE);
        table.setStatus(CodeTableConstants.STATUS_ENABLED);
        table.setRemark("联调测试临时数据");
        codeTableMapper.insert(table);
        assertThat(table.getId()).isNotBlank();

        CodeItemDO parent = new CodeItemDO();
        parent.setTableId(table.getId());
        parent.setLabel("顶级项");
        parent.setValue("root_" + suffix);
        parent.setSort(1);
        parent.setStatus(CodeTableConstants.STATUS_ENABLED);
        codeItemMapper.insert(parent);

        CodeItemDO child = new CodeItemDO();
        child.setTableId(table.getId());
        child.setParentId(parent.getId());
        child.setLabel("子级项");
        child.setValue("child_" + suffix);
        child.setSort(2);
        child.setStatus(CodeTableConstants.STATUS_ENABLED);
        codeItemMapper.insert(child);

        // 验证 LambdaUpdateWrapper 可将 parentId 清空为 null
        codeItemMapper.update(null, new LambdaUpdateWrapper<CodeItemDO>()
                .eq(CodeItemDO::getId, child.getId())
                .set(CodeItemDO::getParentId, null)
                .set(CodeItemDO::getUpdateTime, LocalDateTime.now()));
        CodeItemDO promoted = codeItemMapper.selectById(child.getId());
        assertThat(promoted).isNotNull();
        assertThat(promoted.getParentId()).isNull();

        List<CodeItemDO> items = codeItemMapper.selectList(new LambdaQueryWrapper<CodeItemDO>()
                .eq(CodeItemDO::getTableId, table.getId())
                .orderByAsc(CodeItemDO::getSort));
        assertThat(items).hasSize(2);

        // 验证逻辑删除过滤
        codeTableMapper.update(null, new LambdaUpdateWrapper<CodeTableDO>()
                .eq(CodeTableDO::getId, table.getId())
                .set(CodeTableDO::getDeleted, CodeTableConstants.DELETED_TRUE)
                .set(CodeTableDO::getUpdateTime, LocalDateTime.now()));
        assertThat(codeTableMapper.selectById(table.getId())).isNull();
    }

}
