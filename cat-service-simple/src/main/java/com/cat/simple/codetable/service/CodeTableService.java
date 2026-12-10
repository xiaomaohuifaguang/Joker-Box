package com.cat.simple.codetable.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.codetable.model.dto.CodeItemCreateDTO;
import com.cat.simple.codetable.model.dto.CodeItemQueryDTO;
import com.cat.simple.codetable.model.dto.CodeItemUpdateDTO;
import com.cat.simple.codetable.model.dto.CodeTableCreateDTO;
import com.cat.simple.codetable.model.dto.CodeTableQueryDTO;
import com.cat.simple.codetable.model.dto.CodeTableUpdateDTO;
import com.cat.simple.codetable.model.vo.CodeItemVO;
import com.cat.simple.codetable.model.vo.CodeOptionVO;
import com.cat.simple.codetable.model.vo.CodeTableVO;

import java.util.List;

/**
 * 数据字典（码表与码表项）服务接口
 */
public interface CodeTableService {

    /**
     * 分页查询码表列表
     */
    PageResult<CodeTableVO> page(CodeTableQueryDTO query);

    /**
     * 新增码表（校验编码全局唯一；事务提交后清理该编码的选项缓存）
     */
    CodeTableVO addTable(CodeTableCreateDTO dto);

    /**
     * 更新码表（校验编码全局唯一；事务提交后同步清理新旧编码对应的选项缓存）
     */
    CodeTableVO updateTable(CodeTableUpdateDTO dto);

    /**
     * 逻辑删除码表并级联删除其下全部码表项（事务提交后清理选项缓存）
     */
    void deleteTable(String id);

    /**
     * 查询码表详情（不存在时抛出业务异常）
     */
    CodeTableVO detailTable(String id);

    /**
     * 按编码查询启用态码表选项（树形码表返回级联树，结果经由 Redis 缓存回源）
     */
    List<CodeOptionVO> options(String code);

    /**
     * 条件查询指定码表下的码表项列表（按 sort、createTime 升序）
     */
    List<CodeItemVO> listItems(CodeItemQueryDTO query);

    /**
     * 新增码表项（树形码表校验父级归属，非树形码表禁止指定父级；同码表内值唯一；提交后清选项缓存）
     */
    CodeItemVO addItem(CodeItemCreateDTO dto);

    /**
     * 更新码表项（禁止跨码表迁移，树形码表校验防自引用与防成环，支持清空 parentId 升为顶级；提交后清选项缓存）
     */
    CodeItemVO updateItem(CodeItemUpdateDTO dto);

    /**
     * 逻辑删除码表项（树形码表同步级联删除全部子孙节点；提交后清选项缓存）
     */
    void deleteItem(String id);

    /**
     * 按条件查询指定码表下的码表项并构建选项树
     */
    List<CodeOptionVO> treeItems(CodeItemQueryDTO query);

}
