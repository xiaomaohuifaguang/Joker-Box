package com.cat.simple.codetable.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.codetable.constant.CodeTableConstants;
import com.cat.simple.codetable.mapper.CodeItemMapper;
import com.cat.simple.codetable.mapper.CodeTableMapper;
import com.cat.simple.codetable.model.dto.CodeItemCreateDTO;
import com.cat.simple.codetable.model.dto.CodeItemQueryDTO;
import com.cat.simple.codetable.model.dto.CodeItemUpdateDTO;
import com.cat.simple.codetable.model.dto.CodeTableCreateDTO;
import com.cat.simple.codetable.model.dto.CodeTableQueryDTO;
import com.cat.simple.codetable.model.dto.CodeTableUpdateDTO;
import com.cat.simple.codetable.model.entity.CodeItemDO;
import com.cat.simple.codetable.model.entity.CodeTableDO;
import com.cat.simple.codetable.model.vo.CodeItemVO;
import com.cat.simple.codetable.model.vo.CodeOptionVO;
import com.cat.simple.codetable.model.vo.CodeTableVO;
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

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CodeTableServiceImpl L1 纯单元测试：覆盖码表/码表项 CRUD、树形防成环与级联删除、选项缓存与提交后清缓存。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CodeTableServiceImpl 数据字典服务单元测试")
class CodeTableServiceImplTest {

    @Mock
    private CodeTableMapper codeTableMapper;
    @Mock
    private CodeItemMapper codeItemMapper;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private CodeTableServiceImpl codeTableService;

    @BeforeAll
    static void initLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, CodeTableDO.class);
        TableInfoHelper.initTableInfo(assistant, CodeItemDO.class);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("分页查询码表应兼容空条件与多条件组合过滤")
    void pageShouldSupportNullAndFilteredQueries() {
        // given
        CodeTableDO entity = buildTable("t1", "user_status", "用户状态", "0", "1");
        Page<CodeTableDO> mockPage = new Page<>(1, 10, 1);
        mockPage.setRecords(List.of(entity));
        when(codeTableMapper.selectPage(any(), any())).thenReturn(mockPage);

        // when: null 入参
        PageResult<CodeTableVO> emptyQueryResult = codeTableService.page(null);
        // when: 带全部筛选与关键字
        CodeTableQueryDTO query = new CodeTableQueryDTO();
        query.setCode("user");
        query.setName("状态");
        query.setTree("0");
        query.setStatus("1");
        query.setSearch("status");
        PageResult<CodeTableVO> filteredResult = codeTableService.page(query);

        // then
        assertThat(emptyQueryResult.getTotal()).isEqualTo(1L);
        assertThat(filteredResult.getRecords()).extracting(CodeTableVO::getCode).containsExactly("user_status");
    }

    @Test
    @DisplayName("新增码表应自动填充创建人、校验唯一性并在提交后清理选项缓存")
    void addTableShouldValidateInsertAndEvictCache() {
        // given
        LoginUser loginUser = new LoginUser();
        loginUser.setUserId(42);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, List.of()));

        CodeTableCreateDTO dto = new CodeTableCreateDTO();
        dto.setCode("  order_status  ");
        dto.setName("  订单状态  ");
        dto.setTree("0");
        dto.setStatus("1");
        dto.setRemark("订单流转状态");

        when(codeTableMapper.selectOne(any())).thenReturn(null);
        when(codeTableMapper.insert(any(CodeTableDO.class))).thenAnswer(inv -> {
            CodeTableDO arg = inv.getArgument(0);
            arg.setId("t-new");
            return 1;
        });

        // when
        CodeTableVO vo = codeTableService.addTable(dto);

        // then
        assertThat(vo.getId()).isEqualTo("t-new");
        assertThat(vo.getCode()).isEqualTo("order_status");
        assertThat(vo.getName()).isEqualTo("订单状态");
        assertThat(vo.getCreateBy()).isEqualTo("42");
        verify(cacheService).delete(CodeTableConstants.CODE_OPTIONS, "order_status");
    }

    @Test
    @DisplayName("新增码表遇到非法编码、非法开关或编码重复应拒绝")
    void addTableShouldRejectInvalidInputAndDuplicateCode() {
        assertThatThrownBy(() -> codeTableService.addTable(null))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表不能为空");

        CodeTableCreateDTO badCode = new CodeTableCreateDTO();
        badCode.setCode("123invalid");
        badCode.setName("名称");
        badCode.setTree("0");
        badCode.setStatus("1");
        assertThatThrownBy(() -> codeTableService.addTable(badCode))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表编码格式不正确");

        CodeTableCreateDTO badFlag = new CodeTableCreateDTO();
        badFlag.setCode("valid_code");
        badFlag.setName("名称");
        badFlag.setTree("2");
        badFlag.setStatus("1");
        assertThatThrownBy(() -> codeTableService.addTable(badFlag))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("是否树形只能为0或1");

        CodeTableCreateDTO dupDto = new CodeTableCreateDTO();
        dupDto.setCode("exist_code");
        dupDto.setName("名称");
        dupDto.setTree("0");
        dupDto.setStatus("1");
        when(codeTableMapper.selectOne(any())).thenReturn(buildTable("t1", "exist_code", "已存在", "0", "1"));
        assertThatThrownBy(() -> codeTableService.addTable(dupDto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表编码已存在");
    }

    @Test
    @DisplayName("更新码表修改编码时应校验唯一性并同时清理新旧两个编码缓存")
    void updateTableShouldEvictBothOldAndNewCodes() {
        // given
        CodeTableDO existing = buildTable("t1", "old_code", "旧名称", "0", "1");
        when(codeTableMapper.selectById("t1")).thenReturn(existing);
        when(codeTableMapper.selectOne(any())).thenReturn(null);

        CodeTableUpdateDTO dto = new CodeTableUpdateDTO();
        dto.setId("t1");
        dto.setCode("new_code");
        dto.setName("新名称");
        dto.setTree("1");
        dto.setStatus("1");
        dto.setRemark(null);

        // when
        CodeTableVO result = codeTableService.updateTable(dto);

        // then
        assertThat(result.getCode()).isEqualTo("new_code");
        assertThat(result.getName()).isEqualTo("新名称");
        verify(codeTableMapper).update(eq(null), any());
        verify(cacheService).delete(CodeTableConstants.CODE_OPTIONS, "old_code");
        verify(cacheService).delete(CodeTableConstants.CODE_OPTIONS, "new_code");
    }

    @Test
    @DisplayName("更新码表与其他码表编码冲突应报错")
    void updateTableShouldRejectDuplicateCodeOfAnotherTable() {
        when(codeTableMapper.selectById("t1")).thenReturn(buildTable("t1", "c1", "n1", "0", "1"));
        when(codeTableMapper.selectOne(any())).thenReturn(buildTable("t2", "c2", "n2", "0", "1"));

        CodeTableUpdateDTO dto = new CodeTableUpdateDTO();
        dto.setId("t1");
        dto.setCode("c2");
        dto.setName("n1");
        dto.setTree("0");
        dto.setStatus("1");

        assertThatThrownBy(() -> codeTableService.updateTable(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表编码已存在");
    }

    @Test
    @DisplayName("删除码表应级联逻辑删除其下全部码表项并清理选项缓存")
    void deleteTableShouldCascadeDeleteItemsAndEvictCache() {
        // given
        when(codeTableMapper.selectById("t1")).thenReturn(buildTable("t1", "gender", "性别", "0", "1"));

        // when
        codeTableService.deleteTable("t1");

        // then
        verify(codeTableMapper).update(eq(null), any());
        verify(codeItemMapper).update(eq(null), any());
        verify(cacheService).delete(CodeTableConstants.CODE_OPTIONS, "gender");
    }

    @Test
    @DisplayName("码表详情在存在时返回 VO，不存在或空 ID 时抛业务异常")
    void detailTableShouldReturnOrThrow() {
        when(codeTableMapper.selectById("t1")).thenReturn(buildTable("t1", "gender", "性别", "0", "1"));
        assertThat(codeTableService.detailTable("t1").getName()).isEqualTo("性别");

        when(codeTableMapper.selectById("missing")).thenReturn(null);
        assertThatThrownBy(() -> codeTableService.detailTable("missing"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表不存在");
        assertThatThrownBy(() -> codeTableService.detailTable("  "))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表id不能为空");
    }

    @Test
    @DisplayName("查询平铺与树形码表选项应走缓存回源并正确构建结构，停用或不存在应抛异常")
    @SuppressWarnings("unchecked")
    void optionsShouldLoadFlatTreeAndValidateTableStatus() {
        when(cacheService.getListOrLoad(any(String.class), eq(CodeOptionVO.class), any(Duration.class), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<List<CodeOptionVO>>) inv.getArgument(3)).get());

        // 平铺码表
        CodeTableDO flatTable = buildTable("t-flat", "gender", "性别", "0", "1");
        when(codeTableMapper.selectOne(any())).thenReturn(flatTable);
        when(codeItemMapper.selectList(any())).thenReturn(List.of(
                buildItem("i1", "t-flat", null, "男", "1", 1, "1"),
                buildItem("i2", "t-flat", null, "女", "2", 2, "1")
        ));

        List<CodeOptionVO> flatOptions = codeTableService.options(" gender ");
        assertThat(flatOptions).extracting(CodeOptionVO::getValue).containsExactly("1", "2");
        assertThat(flatOptions.get(0).getChildren()).isNull();

        // 树形码表
        CodeTableDO treeTable = buildTable("t-tree", "region", "区域", "1", "1");
        when(codeTableMapper.selectOne(any())).thenReturn(treeTable);
        when(codeItemMapper.selectList(any())).thenReturn(List.of(
                buildItem("r1", "t-tree", null, "华东", "east", 1, "1"),
                buildItem("r2", "t-tree", "r1", "上海", "sh", 1, "1"),
                buildItem("r3", "t-tree", "r1", "停用项", "off", 2, "0")
        ));

        List<CodeOptionVO> treeOptions = codeTableService.options("region");
        assertThat(treeOptions).hasSize(1);
        assertThat(treeOptions.get(0).getChildren()).extracting(CodeOptionVO::getValue).containsExactly("sh");

        // 停用码表
        when(codeTableMapper.selectOne(any())).thenReturn(buildTable("t-off", "off_code", "停用", "0", "0"));
        assertThatThrownBy(() -> codeTableService.options("off_code"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表已停用: off_code");

        // 不存在码表与空编码
        when(codeTableMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> codeTableService.options("unknown"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表不存在: unknown");
        assertThatThrownBy(() -> codeTableService.options(" "))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表编码不能为空");
    }

    @Test
    @DisplayName("新增码表项应校验非树形禁设父级、值唯一、默认排序 0 并清理缓存")
    void addItemShouldValidateRulesInsertAndEvictCache() {
        // 非树形码表禁止指定 parentId
        CodeTableDO flatTable = buildTable("t1", "gender", "性别", "0", "1");
        when(codeTableMapper.selectById("t1")).thenReturn(flatTable);

        CodeItemCreateDTO badParent = new CodeItemCreateDTO();
        badParent.setTableId("t1");
        badParent.setParentId("p1");
        badParent.setLabel("男");
        badParent.setValue("1");
        badParent.setStatus("1");
        assertThatThrownBy(() -> codeTableService.addItem(badParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("非树形码表项不能设置父级");

        // 合法新增（sort 为空默认 0）
        CodeItemCreateDTO valid = new CodeItemCreateDTO();
        valid.setTableId("t1");
        valid.setLabel(" 男 ");
        valid.setValue(" 1 ");
        valid.setStatus("1");
        when(codeItemMapper.selectOne(any())).thenReturn(null);
        when(codeItemMapper.insert(any(CodeItemDO.class))).thenAnswer(inv -> {
            CodeItemDO arg = inv.getArgument(0);
            arg.setId("i-new");
            return 1;
        });

        CodeItemVO vo = codeTableService.addItem(valid);
        assertThat(vo.getId()).isEqualTo("i-new");
        assertThat(vo.getLabel()).isEqualTo("男");
        assertThat(vo.getValue()).isEqualTo("1");
        assertThat(vo.getSort()).isEqualTo(0);
        verify(cacheService).delete(CodeTableConstants.CODE_OPTIONS, "gender");

        // 同码表值重复
        when(codeItemMapper.selectOne(any())).thenReturn(buildItem("i-dup", "t1", null, "男", "1", 0, "1"));
        assertThatThrownBy(() -> codeTableService.addItem(valid))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("码表项值已存在");
    }

    @Test
    @DisplayName("更新码表项应禁止跨码表迁移、防自引用与防成环，并支持清空父级升为顶级")
    void updateItemShouldPreventCrossTableCycleAndSupportPromoteToRoot() {
        CodeTableDO treeTable = buildTable("t-tree", "region", "区域", "1", "1");
        CodeItemDO nodeA = buildItem("a", "t-tree", null, "A", "va", 1, "1");
        CodeItemDO nodeB = buildItem("b", "t-tree", "a", "B", "vb", 1, "1");
        CodeItemDO nodeC = buildItem("c", "t-tree", "b", "C", "vc", 1, "1");

        // 跨表拒绝
        when(codeItemMapper.selectById("a")).thenReturn(nodeA);
        CodeItemUpdateDTO crossTable = buildItemUpdate("a", "other-table", null, "A", "va", "1");
        assertThatThrownBy(() -> codeTableService.updateItem(crossTable))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("不允许修改码表项所属码表");

        // 自引用拒绝
        when(codeTableMapper.selectById("t-tree")).thenReturn(treeTable);
        CodeItemUpdateDTO selfParent = buildItemUpdate("a", "t-tree", "a", "A", "va", "1");
        assertThatThrownBy(() -> codeTableService.updateItem(selfParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级不能是自己");

        // 父级不存在拒绝
        when(codeItemMapper.selectById("ghost")).thenReturn(null);
        CodeItemUpdateDTO missingParent = buildItemUpdate("a", "t-tree", "ghost", "A", "va", "1");
        assertThatThrownBy(() -> codeTableService.updateItem(missingParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级码表项不存在");

        // 挂到子孙节点成环拒绝（a -> c，而 a -> b -> c）
        when(codeItemMapper.selectById("c")).thenReturn(nodeC);
        when(codeItemMapper.selectList(any())).thenReturn(List.of(nodeA, nodeB, nodeC));
        CodeItemUpdateDTO cycleParent = buildItemUpdate("a", "t-tree", "c", "A", "va", "1");
        assertThatThrownBy(() -> codeTableService.updateItem(cycleParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级不能是当前项的子孙");

        // 正常更新：将 b 的 parentId 清空升为顶级
        when(codeItemMapper.selectById("b")).thenReturn(nodeB);
        when(codeItemMapper.selectOne(any())).thenReturn(nodeB);
        CodeItemUpdateDTO promote = buildItemUpdate("b", "t-tree", "  ", "B-新", "vb", "1");

        CodeItemVO updated = codeTableService.updateItem(promote);
        assertThat(updated.getParentId()).isNull();
        assertThat(updated.getLabel()).isEqualTo("B-新");
        verify(codeItemMapper).update(eq(null), any());
        verify(cacheService).delete(CodeTableConstants.CODE_OPTIONS, "region");
    }

    @Test
    @DisplayName("删除树形码表项应级联删除所有子孙节点，删除平铺项仅删除自身，并清理缓存")
    void deleteItemShouldCascadeForTreeTableAndEvictCache() {
        // 树形级联删除
        CodeTableDO treeTable = buildTable("t-tree", "region", "区域", "1", "1");
        CodeItemDO root = buildItem("r1", "t-tree", null, "华东", "east", 1, "1");
        CodeItemDO child = buildItem("r2", "t-tree", "r1", "江苏", "js", 1, "1");
        CodeItemDO grandChild = buildItem("r3", "t-tree", "r2", "南京", "nj", 1, "1");

        when(codeItemMapper.selectById("r1")).thenReturn(root);
        when(codeTableMapper.selectById("t-tree")).thenReturn(treeTable);
        when(codeItemMapper.selectList(any())).thenReturn(List.of(root, child, grandChild));

        codeTableService.deleteItem("r1");

        verify(codeItemMapper).update(eq(null), any());
        verify(cacheService).delete(CodeTableConstants.CODE_OPTIONS, "region");

        // 列表与树查询
        CodeItemQueryDTO query = new CodeItemQueryDTO();
        query.setTableId("t-tree");
        assertThat(codeTableService.listItems(query)).hasSize(3);
        List<CodeOptionVO> tree = codeTableService.treeItems(query);
        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).getChildren().get(0).getChildren())
                .extracting(CodeOptionVO::getValue)
                .containsExactly("nj");
    }

    private CodeTableDO buildTable(String id, String code, String name, String tree, String status) {
        CodeTableDO entity = new CodeTableDO();
        entity.setId(id);
        entity.setCode(code);
        entity.setName(name);
        entity.setTree(tree);
        entity.setStatus(status);
        entity.setDeleted(CodeTableConstants.DELETED_FALSE);
        return entity;
    }

    private CodeItemDO buildItem(String id, String tableId, String parentId, String label, String value, Integer sort, String status) {
        CodeItemDO entity = new CodeItemDO();
        entity.setId(id);
        entity.setTableId(tableId);
        entity.setParentId(parentId);
        entity.setLabel(label);
        entity.setValue(value);
        entity.setSort(sort);
        entity.setStatus(status);
        entity.setDeleted(CodeTableConstants.DELETED_FALSE);
        return entity;
    }

    private CodeItemUpdateDTO buildItemUpdate(String id, String tableId, String parentId, String label, String value, String status) {
        CodeItemUpdateDTO dto = new CodeItemUpdateDTO();
        dto.setId(id);
        dto.setTableId(tableId);
        dto.setParentId(parentId);
        dto.setLabel(label);
        dto.setValue(value);
        dto.setStatus(status);
        return dto;
    }

}
