package com.cat.simple.codetable.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.codetable.constant.CodeTableConstants;
import com.cat.simple.codetable.mapper.CodeItemMapper;
import com.cat.simple.codetable.mapper.CodeTableMapper;
import com.cat.simple.codetable.model.convert.CodeTableConvert;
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
import com.cat.simple.codetable.service.CodeTableService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 数据字典（码表与码表项）服务实现
 */
@Service
@RequiredArgsConstructor
public class CodeTableServiceImpl implements CodeTableService {

    private final CodeTableMapper codeTableMapper;
    private final CodeItemMapper codeItemMapper;
    private final CacheService cacheService;

    @Override
    public PageResult<CodeTableVO> page(CodeTableQueryDTO query) {
        LambdaQueryWrapper<CodeTableDO> wrapper = new LambdaQueryWrapper<>();
        if (query != null) {
            wrapper.like(isNotBlank(query.getCode()), CodeTableDO::getCode, trim(query.getCode()))
                    .like(isNotBlank(query.getName()), CodeTableDO::getName, trim(query.getName()))
                    .eq(isNotBlank(query.getTree()), CodeTableDO::getTree, trim(query.getTree()))
                    .eq(isNotBlank(query.getStatus()), CodeTableDO::getStatus, trim(query.getStatus()));
            if (isNotBlank(query.getSearch())) {
                String keyword = trim(query.getSearch());
                // 用 and(...) 包裹 OR 条件，避免与 @TableLogic 的 deleted='0' 结合出现运算符优先级偏差
                wrapper.and(w -> w.like(CodeTableDO::getCode, keyword).or().like(CodeTableDO::getName, keyword));
            }
        }
        wrapper.orderByDesc(CodeTableDO::getCreateTime);
        Page<CodeTableDO> page = codeTableMapper.selectPage(PageUtils.toPage(query), wrapper);
        return PageUtils.toPageResult(page, CodeTableConvert.INSTANCE::toTableVO);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CodeTableVO addTable(CodeTableCreateDTO dto) {
        requireNonNull(dto, "码表不能为空");
        String code = validateCode(dto.getCode());
        String name = validateName(dto.getName());
        validateFlag(dto.getTree(), "是否树形只能为0或1");
        validateFlag(dto.getStatus(), "状态只能为0或1");
        if (findTableByCode(code) != null) {
            throw new BaseBusinessException("码表编码已存在");
        }

        LocalDateTime now = LocalDateTime.now();
        CodeTableDO entity = CodeTableConvert.INSTANCE.toTableDO(dto);
        entity.setCode(code);
        entity.setName(name);
        entity.setCreateBy(currentUserIdOrNull());
        entity.setDeleted(CodeTableConstants.DELETED_FALSE);
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        codeTableMapper.insert(entity);

        evictOptionsCacheAfterCommit(code);
        return CodeTableConvert.INSTANCE.toTableVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CodeTableVO updateTable(CodeTableUpdateDTO dto) {
        requireNonNull(dto, "码表不能为空");
        String id = requireId(dto.getId(), "码表id不能为空");
        CodeTableDO existing = requireTable(id);
        String oldCode = existing.getCode();

        String code = validateCode(dto.getCode());
        String name = validateName(dto.getName());
        validateFlag(dto.getTree(), "是否树形只能为0或1");
        validateFlag(dto.getStatus(), "状态只能为0或1");

        CodeTableDO duplicate = findTableByCode(code);
        if (duplicate != null && !Objects.equals(duplicate.getId(), id)) {
            throw new BaseBusinessException("码表编码已存在");
        }

        LocalDateTime now = LocalDateTime.now();
        // 使用 LambdaUpdateWrapper 显式更新可置空字段（如 remark），同时保护 createBy/createTime/deleted
        codeTableMapper.update(null, new LambdaUpdateWrapper<CodeTableDO>()
                .eq(CodeTableDO::getId, id)
                .set(CodeTableDO::getCode, code)
                .set(CodeTableDO::getName, name)
                .set(CodeTableDO::getTree, dto.getTree())
                .set(CodeTableDO::getStatus, dto.getStatus())
                .set(CodeTableDO::getRemark, dto.getRemark())
                .set(CodeTableDO::getUpdateTime, now));

        existing.setCode(code);
        existing.setName(name);
        existing.setTree(dto.getTree());
        existing.setStatus(dto.getStatus());
        existing.setRemark(dto.getRemark());
        existing.setUpdateTime(now);

        evictOptionsCacheAfterCommit(oldCode, code);
        return CodeTableConvert.INSTANCE.toTableVO(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTable(String id) {
        String tableId = requireId(id, "码表id不能为空");
        CodeTableDO existing = requireTable(tableId);
        LocalDateTime now = LocalDateTime.now();
        logicDeleteTable(tableId, now);
        codeItemMapper.update(null, new LambdaUpdateWrapper<CodeItemDO>()
                .set(CodeItemDO::getDeleted, CodeTableConstants.DELETED_TRUE)
                .set(CodeItemDO::getUpdateTime, now)
                .eq(CodeItemDO::getTableId, tableId));
        evictOptionsCacheAfterCommit(existing.getCode());
    }

    @Override
    public CodeTableVO detailTable(String id) {
        CodeTableDO entity = requireTable(requireId(id, "码表id不能为空"));
        return CodeTableConvert.INSTANCE.toTableVO(entity);
    }

    @Override
    public List<CodeOptionVO> options(String code) {
        if (isBlank(code)) {
            throw new BaseBusinessException("码表编码不能为空");
        }
        String normalizedCode = trim(code);
        List<CodeOptionVO> result = cacheService.getListOrLoad(
                CodeTableConstants.CODE_OPTIONS.key(normalizedCode),
                CodeOptionVO.class,
                CodeTableConstants.CODE_OPTIONS.ttl(),
                () -> loadOptionsFromDb(normalizedCode)
        );
        return result == null ? Collections.emptyList() : result;
    }

    @Override
    public List<CodeItemVO> listItems(CodeItemQueryDTO query) {
        return CodeTableConvert.INSTANCE.toItemVOList(queryItemEntities(query));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CodeItemVO addItem(CodeItemCreateDTO dto) {
        requireNonNull(dto, "码表项不能为空");
        String tableId = requireId(dto.getTableId(), "码表id不能为空");
        CodeTableDO table = requireTable(tableId);

        String label = validateLabel(dto.getLabel());
        String value = validateValue(dto.getValue());
        validateFlag(dto.getStatus(), "状态只能为0或1");
        Integer sort = dto.getSort() == null ? 0 : dto.getSort();
        String parentId = resolveAndValidateParent(dto.getParentId(), table, null);

        if (findItemByTableAndValue(tableId, value) != null) {
            throw new BaseBusinessException("码表项值已存在");
        }

        LocalDateTime now = LocalDateTime.now();
        CodeItemDO entity = CodeTableConvert.INSTANCE.toItemDO(dto);
        entity.setTableId(tableId);
        entity.setParentId(parentId);
        entity.setLabel(label);
        entity.setValue(value);
        entity.setSort(sort);
        entity.setCreateBy(currentUserIdOrNull());
        entity.setDeleted(CodeTableConstants.DELETED_FALSE);
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        codeItemMapper.insert(entity);

        evictOptionsCacheAfterCommit(table.getCode());
        return CodeTableConvert.INSTANCE.toItemVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CodeItemVO updateItem(CodeItemUpdateDTO dto) {
        requireNonNull(dto, "码表项不能为空");
        String id = requireId(dto.getId(), "码表项id不能为空");
        CodeItemDO existing = requireItem(id);

        String tableId = requireId(dto.getTableId(), "码表id不能为空");
        if (!Objects.equals(existing.getTableId(), tableId)) {
            throw new BaseBusinessException("不允许修改码表项所属码表");
        }
        CodeTableDO table = requireTable(tableId);

        String label = validateLabel(dto.getLabel());
        String value = validateValue(dto.getValue());
        validateFlag(dto.getStatus(), "状态只能为0或1");
        Integer sort = dto.getSort() == null ? 0 : dto.getSort();
        String parentId = resolveAndValidateParent(dto.getParentId(), table, id);

        CodeItemDO duplicate = findItemByTableAndValue(tableId, value);
        if (duplicate != null && !Objects.equals(duplicate.getId(), id)) {
            throw new BaseBusinessException("码表项值已存在");
        }

        LocalDateTime now = LocalDateTime.now();
        // 使用 LambdaUpdateWrapper 显式落库 parentId/remark，避免 updateById 忽略 null 导致树节点无法升为顶级
        codeItemMapper.update(null, new LambdaUpdateWrapper<CodeItemDO>()
                .eq(CodeItemDO::getId, id)
                .set(CodeItemDO::getParentId, parentId)
                .set(CodeItemDO::getLabel, label)
                .set(CodeItemDO::getValue, value)
                .set(CodeItemDO::getSort, sort)
                .set(CodeItemDO::getStatus, dto.getStatus())
                .set(CodeItemDO::getRemark, dto.getRemark())
                .set(CodeItemDO::getUpdateTime, now));

        existing.setParentId(parentId);
        existing.setLabel(label);
        existing.setValue(value);
        existing.setSort(sort);
        existing.setStatus(dto.getStatus());
        existing.setRemark(dto.getRemark());
        existing.setUpdateTime(now);

        evictOptionsCacheAfterCommit(table.getCode());
        return CodeTableConvert.INSTANCE.toItemVO(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteItem(String id) {
        CodeItemDO item = requireItem(requireId(id, "码表项id不能为空"));
        CodeTableDO table = requireTable(item.getTableId());
        LocalDateTime now = LocalDateTime.now();

        Set<String> deleteIds = new HashSet<>();
        if (CodeTableConstants.TREE_TRUE.equals(table.getTree())) {
            List<CodeItemDO> allItems = codeItemMapper.selectList(new LambdaQueryWrapper<CodeItemDO>()
                    .eq(CodeItemDO::getTableId, item.getTableId()));
            deleteIds.addAll(collectDescendantIds(item.getId(), safeList(allItems)));
        }
        deleteIds.add(item.getId());
        logicDeleteItems(deleteIds, now);
        evictOptionsCacheAfterCommit(table.getCode());
    }

    @Override
    public List<CodeOptionVO> treeItems(CodeItemQueryDTO query) {
        return buildTreeOptions(queryItemEntities(query));
    }

    private List<CodeOptionVO> loadOptionsFromDb(String code) {
        CodeTableDO table = findTableByCode(code);
        if (table == null) {
            throw new BaseBusinessException("码表不存在: " + code);
        }
        if (CodeTableConstants.STATUS_DISABLED.equals(table.getStatus())) {
            throw new BaseBusinessException("码表已停用: " + code);
        }
        List<CodeItemDO> items = codeItemMapper.selectList(new LambdaQueryWrapper<CodeItemDO>()
                .eq(CodeItemDO::getTableId, table.getId())
                .eq(CodeItemDO::getStatus, CodeTableConstants.STATUS_ENABLED)
                .orderByAsc(CodeItemDO::getSort)
                .orderByAsc(CodeItemDO::getCreateTime));
        List<CodeItemDO> enabledItems = safeList(items).stream()
                .filter(item -> CodeTableConstants.STATUS_ENABLED.equals(item.getStatus()))
                .toList();
        if (CodeTableConstants.TREE_TRUE.equals(table.getTree())) {
            return buildTreeOptions(enabledItems);
        }
        return enabledItems.stream().map(this::toOption).toList();
    }

    private List<CodeItemDO> queryItemEntities(CodeItemQueryDTO query) {
        requireNonNull(query, "码表项查询参数不能为空");
        String tableId = requireId(query.getTableId(), "码表id不能为空");
        List<CodeItemDO> items = codeItemMapper.selectList(new LambdaQueryWrapper<CodeItemDO>()
                .eq(CodeItemDO::getTableId, tableId)
                .eq(query.getParentId() != null, CodeItemDO::getParentId, query.getParentId())
                .like(isNotBlank(query.getLabel()), CodeItemDO::getLabel, trim(query.getLabel()))
                .like(isNotBlank(query.getValue()), CodeItemDO::getValue, trim(query.getValue()))
                .eq(isNotBlank(query.getStatus()), CodeItemDO::getStatus, trim(query.getStatus()))
                .orderByAsc(CodeItemDO::getSort)
                .orderByAsc(CodeItemDO::getCreateTime));
        return safeList(items);
    }

    private void logicDeleteTable(String tableId, LocalDateTime updateTime) {
        codeTableMapper.update(null, new LambdaUpdateWrapper<CodeTableDO>()
                .set(CodeTableDO::getDeleted, CodeTableConstants.DELETED_TRUE)
                .set(CodeTableDO::getUpdateTime, updateTime)
                .eq(CodeTableDO::getId, tableId));
    }

    private void logicDeleteItems(Set<String> itemIds, LocalDateTime updateTime) {
        if (itemIds.isEmpty()) {
            return;
        }
        codeItemMapper.update(null, new LambdaUpdateWrapper<CodeItemDO>()
                .set(CodeItemDO::getDeleted, CodeTableConstants.DELETED_TRUE)
                .set(CodeItemDO::getUpdateTime, updateTime)
                .in(CodeItemDO::getId, itemIds));
    }

    private void evictOptionsCacheAfterCommit(String... codes) {
        Set<String> distinctCodes = new HashSet<>();
        for (String code : codes) {
            if (isNotBlank(code)) {
                distinctCodes.add(trim(code));
            }
        }
        if (distinctCodes.isEmpty()) {
            return;
        }
        TransactionUtils.afterCommit(() -> {
            for (String code : distinctCodes) {
                cacheService.delete(CodeTableConstants.CODE_OPTIONS, code);
            }
        });
    }

    private String validateCode(String rawCode) {
        if (isBlank(rawCode)) {
            throw new BaseBusinessException("码表编码不能为空");
        }
        String code = trim(rawCode);
        if (code.length() > 64 || !CodeTableConstants.CODE_PATTERN.matcher(code).matches()) {
            throw new BaseBusinessException("码表编码格式不正确");
        }
        return code;
    }

    private String validateName(String rawName) {
        if (isBlank(rawName)) {
            throw new BaseBusinessException("码表名称不能为空");
        }
        String name = trim(rawName);
        if (name.length() > 64) {
            throw new BaseBusinessException("码表名称长度不能超过64");
        }
        return name;
    }

    private String validateLabel(String rawLabel) {
        if (isBlank(rawLabel)) {
            throw new BaseBusinessException("码表项标签不能为空");
        }
        String label = trim(rawLabel);
        if (label.length() > 128) {
            throw new BaseBusinessException("码表项标签长度不能超过128");
        }
        return label;
    }

    private String validateValue(String rawValue) {
        if (isBlank(rawValue)) {
            throw new BaseBusinessException("码表项值不能为空");
        }
        String value = trim(rawValue);
        if (value.length() > 128) {
            throw new BaseBusinessException("码表项值长度不能超过128");
        }
        return value;
    }

    private String resolveAndValidateParent(String rawParentId, CodeTableDO table, String currentItemId) {
        if (CodeTableConstants.TREE_FALSE.equals(table.getTree())) {
            if (isNotBlank(rawParentId)) {
                throw new BaseBusinessException("非树形码表项不能设置父级");
            }
            return null;
        }
        if (isBlank(rawParentId)) {
            return null;
        }
        String parentId = trim(rawParentId);
        if (Objects.equals(parentId, currentItemId)) {
            throw new BaseBusinessException("父级不能是自己");
        }
        CodeItemDO parent = codeItemMapper.selectById(parentId);
        if (parent == null || !Objects.equals(parent.getTableId(), table.getId())) {
            throw new BaseBusinessException("父级码表项不存在");
        }
        if (currentItemId != null && isDescendant(currentItemId, parentId, table.getId())) {
            throw new BaseBusinessException("父级不能是当前项的子孙");
        }
        return parentId;
    }

    private boolean isDescendant(String currentItemId, String parentId, String tableId) {
        List<CodeItemDO> allItems = codeItemMapper.selectList(new LambdaQueryWrapper<CodeItemDO>()
                .eq(CodeItemDO::getTableId, tableId));
        return collectDescendantIds(currentItemId, safeList(allItems)).contains(parentId);
    }

    private Set<String> collectDescendantIds(String id, List<CodeItemDO> items) {
        Map<String, List<CodeItemDO>> childrenByParentId = items.stream()
                .filter(item -> item.getParentId() != null)
                .collect(Collectors.groupingBy(CodeItemDO::getParentId, LinkedHashMap::new, Collectors.toList()));
        Set<String> ids = new HashSet<>();
        collectDescendantIds(id, childrenByParentId, ids);
        return ids;
    }

    private void collectDescendantIds(String parentId, Map<String, List<CodeItemDO>> childrenByParentId, Set<String> ids) {
        for (CodeItemDO child : childrenByParentId.getOrDefault(parentId, List.of())) {
            if (ids.add(child.getId())) {
                collectDescendantIds(child.getId(), childrenByParentId, ids);
            }
        }
    }

    private List<CodeOptionVO> buildTreeOptions(List<CodeItemDO> items) {
        Map<String, List<CodeItemDO>> childrenByParentId = new LinkedHashMap<>();
        List<CodeItemDO> roots = new ArrayList<>();
        for (CodeItemDO item : safeList(items)) {
            if (isBlank(item.getParentId())) {
                roots.add(item);
            } else {
                childrenByParentId.computeIfAbsent(item.getParentId(), key -> new ArrayList<>()).add(item);
            }
        }
        return roots.stream()
                .map(item -> toTreeOption(item, childrenByParentId))
                .toList();
    }

    private CodeOptionVO toTreeOption(CodeItemDO item, Map<String, List<CodeItemDO>> childrenByParentId) {
        CodeOptionVO option = toOption(item);
        List<CodeOptionVO> children = childrenByParentId.getOrDefault(item.getId(), List.of()).stream()
                .map(child -> toTreeOption(child, childrenByParentId))
                .toList();
        if (!children.isEmpty()) {
            option.setChildren(children);
        }
        return option;
    }

    private CodeOptionVO toOption(CodeItemDO item) {
        return new CodeOptionVO()
                .setLabel(item.getLabel())
                .setValue(item.getValue());
    }

    private CodeTableDO findTableByCode(String code) {
        return codeTableMapper.selectOne(new LambdaQueryWrapper<CodeTableDO>()
                .eq(CodeTableDO::getCode, trim(code)));
    }

    private CodeItemDO findItemByTableAndValue(String tableId, String value) {
        return codeItemMapper.selectOne(new LambdaQueryWrapper<CodeItemDO>()
                .eq(CodeItemDO::getTableId, tableId)
                .eq(CodeItemDO::getValue, trim(value)));
    }

    private CodeTableDO requireTable(String id) {
        CodeTableDO table = codeTableMapper.selectById(id);
        if (table == null) {
            throw new BaseBusinessException("码表不存在");
        }
        return table;
    }

    private CodeItemDO requireItem(String id) {
        CodeItemDO item = codeItemMapper.selectById(id);
        if (item == null) {
            throw new BaseBusinessException("码表项不存在");
        }
        return item;
    }

    private void validateFlag(String value, String message) {
        if (!CodeTableConstants.STATUS_DISABLED.equals(value) && !CodeTableConstants.STATUS_ENABLED.equals(value)) {
            throw new BaseBusinessException(message);
        }
    }

    private String requireId(String id, String message) {
        if (isBlank(id)) {
            throw new BaseBusinessException(message);
        }
        return trim(id);
    }

    private void requireNonNull(Object value, String message) {
        if (value == null) {
            throw new BaseBusinessException(message);
        }
    }

    private String currentUserIdOrNull() {
        Integer userId = SecurityUtils.getUserIdOrNull();
        return userId == null ? null : String.valueOf(userId);
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private boolean isNotBlank(String value) {
        return !isBlank(value);
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private List<CodeItemDO> safeList(List<CodeItemDO> items) {
        return items == null ? List.of() : items;
    }

}
