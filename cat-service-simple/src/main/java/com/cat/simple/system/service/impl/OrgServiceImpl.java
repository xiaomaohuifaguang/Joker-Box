package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.mapper.OrgMapper;
import com.cat.simple.system.model.convert.OrgConvert;
import com.cat.simple.system.model.dto.OrgCreateDTO;
import com.cat.simple.system.model.dto.OrgQueryDTO;
import com.cat.simple.system.model.dto.OrgUpdateDTO;
import com.cat.simple.system.model.entity.OrgDO;
import com.cat.simple.system.model.vo.OrgDisplayVO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.service.OrgService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 组织机构服务实现
 */
@Service
@RequiredArgsConstructor
public class OrgServiceImpl implements OrgService {

    private final OrgMapper orgMapper;
    private final CacheService cacheService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(OrgCreateDTO dto) {
        Integer parentId = dto.getParentId() == null ? OrgConstants.ROOT_PARENT_ID : dto.getParentId();
        String name = dto.getName().trim();
        validateParentExists(parentId);
        validateNameUnique(parentId, name, null);

        OrgDO entity = OrgConvert.INSTANCE.toDO(dto);
        entity.setParentId(parentId);
        entity.setName(name);

        orgMapper.insert(entity);
        evictOrgTreeCacheAfterCommit();
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Integer id) {
        OrgDO existing = orgMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("组织机构不存在");
        }
        Long childCount = orgMapper.selectCount(
                Wrappers.<OrgDO>lambdaQuery().eq(OrgDO::getParentId, id));
        if (childCount != null && childCount > 0) {
            throw new BaseBusinessException("该机构下仍存在子机构，请先删除子机构");
        }
        if (orgMapper.countActiveUsersByOrgId(id) > 0) {
            throw new BaseBusinessException("该机构下仍存在关联用户，无法删除");
        }
        orgMapper.deleteById(id);
        evictOrgTreeCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(OrgUpdateDTO dto) {
        OrgDO existing = orgMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BaseBusinessException("组织机构不存在");
        }
        if (dto.getParentId() != null) {
            validateNewParent(dto.getId(), dto.getParentId());
        }

        Integer targetParentId = dto.getParentId() != null ? dto.getParentId() : existing.getParentId();
        String targetName = dto.getName().trim();
        validateNameUnique(targetParentId, targetName, dto.getId());

        OrgConvert.INSTANCE.updateDO(dto, existing);
        existing.setName(targetName);
        orgMapper.updateById(existing);
        evictOrgTreeCacheAfterCommit();
    }

    @Override
    public OrgVO info(Integer id) {
        OrgDO entity = orgMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("组织机构不存在");
        }
        OrgVO vo = OrgConvert.INSTANCE.toVO(entity);
        vo.setParentName(resolveParentName(vo.getParentId()));
        return vo;
    }

    @Override
    public PageResult<OrgVO> queryPage(OrgQueryDTO query) {
        OrgQueryDTO param = query == null ? new OrgQueryDTO() : query;
        if (param.getParentId() == null) {
            param.setParentId(OrgConstants.ROOT_PARENT_ID);
        }
        IPage<OrgVO> mpPage = orgMapper.selectOrgPage(PageUtils.toPage(param), param);
        return PageUtils.toPageResult(mpPage);
    }

    @Override
    public OrgTreeVO getOrgTree() {
        return cacheService.getOrLoad(
                OrgConstants.ORG_TREE,
                OrgTreeVO.class,
                this::loadOrgTreeFromDb
        );
    }

    @Override
    public List<OrgDisplayVO> selectorInitByIds(List<Integer> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        OrgTreeVO root = getOrgTree();
        Map<Integer, OrgDisplayVO> indexMap = new HashMap<>();
        if (root != null) {
            indexMap.put(OrgConstants.ROOT_PARENT_ID, new OrgDisplayVO()
                    .setId(OrgConstants.ROOT_PARENT_ID)
                    .setName(OrgConstants.ROOT_ORG_NAME)
                    .setParentId(null)
                    .setFullPath(OrgConstants.ROOT_ORG_NAME)
                    .setDeleted(Boolean.FALSE));
            if (!CollectionUtils.isEmpty(root.getChildren())) {
                for (OrgTreeVO top : root.getChildren()) {
                    indexOrgDisplay(top, "", indexMap);
                }
            }
        }
        Set<Integer> seen = new LinkedHashSet<>();
        List<OrgDisplayVO> result = new ArrayList<>(ids.size());
        for (Integer id : ids) {
            if (id == null || !seen.add(id)) {
                continue;
            }
            OrgDisplayVO existing = indexMap.get(id);
            if (existing != null) {
                result.add(existing);
            } else {
                String fallbackName = "已删除部门(ID:" + id + ")";
                result.add(new OrgDisplayVO()
                        .setId(id)
                        .setName(fallbackName)
                        .setParentId(null)
                        .setFullPath(fallbackName)
                        .setDeleted(Boolean.TRUE));
            }
        }
        return result;
    }

    @Override
    public List<Integer> listSubTreeOrgIds(List<Integer> rootOrgIds) {
        if (CollectionUtils.isEmpty(rootOrgIds)) {
            return Collections.emptyList();
        }
        Map<Integer, List<Integer>> subTreeMap = mapSubTreeOrgIds(rootOrgIds);
        Set<Integer> collected = new LinkedHashSet<>();
        for (Integer rootId : rootOrgIds) {
            if (rootId != null) {
                collected.addAll(subTreeMap.getOrDefault(rootId, List.of(rootId)));
            }
        }
        return new ArrayList<>(collected);
    }

    @Override
    public Map<Integer, List<Integer>> mapSubTreeOrgIds(Collection<Integer> rootOrgIds) {
        if (CollectionUtils.isEmpty(rootOrgIds)) {
            return Collections.emptyMap();
        }
        List<Integer> uniqueRoots = rootOrgIds.stream().filter(Objects::nonNull).distinct().toList();
        if (uniqueRoots.isEmpty()) {
            return Collections.emptyMap();
        }
        OrgTreeVO root = getOrgTree();
        Map<Integer, OrgTreeVO> nodeMap = new HashMap<>();
        if (root != null) {
            indexOrgNode(root, nodeMap);
        }
        Map<Integer, List<Integer>> result = new HashMap<>(uniqueRoots.size());
        for (Integer rootId : uniqueRoots) {
            OrgTreeVO node = nodeMap.get(rootId);
            if (node != null) {
                Set<Integer> subIds = new LinkedHashSet<>();
                collectSubTreeIds(node, subIds);
                result.put(rootId, new ArrayList<>(subIds));
            } else {
                result.put(rootId, List.of(rootId));
            }
        }
        return result;
    }

    private void indexOrgDisplay(OrgTreeVO node, String prefix, Map<Integer, OrgDisplayVO> indexMap) {
        if (node == null || node.getId() == null) {
            return;
        }
        String fullPath = StringUtils.hasText(prefix) ? prefix + "/" + node.getName() : node.getName();
        indexMap.put(node.getId(), new OrgDisplayVO()
                .setId(node.getId())
                .setName(node.getName())
                .setParentId(node.getParentId())
                .setFullPath(fullPath)
                .setDeleted(Boolean.FALSE));
        if (!CollectionUtils.isEmpty(node.getChildren())) {
            for (OrgTreeVO child : node.getChildren()) {
                indexOrgDisplay(child, fullPath, indexMap);
            }
        }
    }

    private void indexOrgNode(OrgTreeVO node, Map<Integer, OrgTreeVO> nodeMap) {
        if (node == null || node.getId() == null) {
            return;
        }
        nodeMap.put(node.getId(), node);
        if (!CollectionUtils.isEmpty(node.getChildren())) {
            for (OrgTreeVO child : node.getChildren()) {
                indexOrgNode(child, nodeMap);
            }
        }
    }

    private void collectSubTreeIds(OrgTreeVO node, Set<Integer> collected) {
        if (node == null || node.getId() == null || !collected.add(node.getId())) {
            return;
        }
        if (!CollectionUtils.isEmpty(node.getChildren())) {
            for (OrgTreeVO child : node.getChildren()) {
                collectSubTreeIds(child, collected);
            }
        }
    }

    private OrgTreeVO loadOrgTreeFromDb() {
        List<OrgDO> allOrgs = orgMapper.selectList(Wrappers.emptyWrapper());
        Map<Integer, List<OrgDO>> childrenMap = allOrgs.stream()
                .filter(org -> org.getParentId() != null)
                .collect(Collectors.groupingBy(OrgDO::getParentId));

        OrgTreeVO root = new OrgTreeVO()
                .setId(OrgConstants.ROOT_PARENT_ID)
                .setName(OrgConstants.ROOT_ORG_NAME);
        Set<Integer> visited = new HashSet<>();
        visited.add(OrgConstants.ROOT_PARENT_ID);
        root.setChildren(buildChildren(root.getId(), root.getName(), childrenMap, visited));
        return root;
    }

    private void validateParentExists(Integer parentId) {
        if (OrgConstants.ROOT_PARENT_ID.equals(parentId)) {
            return;
        }
        if (orgMapper.selectById(parentId) == null) {
            throw new BaseBusinessException("父级机构不存在");
        }
    }

    /**
     * 校验更新后的父级机构：不能为自身、必须存在、且不能是自身的下级机构（防间接成环）
     */
    private void validateNewParent(Integer selfId, Integer newParentId) {
        if (Objects.equals(selfId, newParentId)) {
            throw new BaseBusinessException("父级机构不能为自身");
        }
        if (OrgConstants.ROOT_PARENT_ID.equals(newParentId)) {
            return;
        }
        Set<Integer> visited = new HashSet<>();
        Integer cursor = newParentId;
        boolean first = true;
        while (cursor != null && !OrgConstants.ROOT_PARENT_ID.equals(cursor) && visited.add(cursor)) {
            if (Objects.equals(cursor, selfId)) {
                throw new BaseBusinessException("不能将父级机构设置为自身的下级机构");
            }
            OrgDO ancestor = orgMapper.selectById(cursor);
            if (ancestor == null) {
                if (first) {
                    throw new BaseBusinessException("父级机构不存在");
                }
                break;
            }
            first = false;
            cursor = ancestor.getParentId();
        }
    }

    /**
     * 校验同级机构名称唯一（更新时排除自身）
     */
    private void validateNameUnique(Integer parentId, String name, Integer excludeId) {
        Long count = orgMapper.selectCount(Wrappers.<OrgDO>lambdaQuery()
                .eq(OrgDO::getParentId, parentId)
                .eq(OrgDO::getName, name)
                .ne(excludeId != null, OrgDO::getId, excludeId));
        if (count != null && count > 0) {
            throw new BaseBusinessException("同级下已存在同名机构");
        }
    }

    /**
     * 事务提交后再清理缓存，避免事务未提交时并发读把旧数据回填到缓存，也避免回滚时误删缓存
     */
    private void evictOrgTreeCacheAfterCommit() {
        TransactionUtils.afterCommit(() -> cacheService.delete(OrgConstants.ORG_TREE));
    }

    private String resolveParentName(Integer parentId) {
        if (Objects.equals(parentId, OrgConstants.ROOT_PARENT_ID)) {
            return OrgConstants.ROOT_ORG_NAME;
        }
        if (parentId == null) {
            return null;
        }
        OrgDO parent = orgMapper.selectById(parentId);
        return parent == null ? null : parent.getName();
    }

    private List<OrgTreeVO> buildChildren(Integer parentId,
                                          String parentName,
                                          Map<Integer, List<OrgDO>> childrenMap,
                                          Set<Integer> visited) {
        List<OrgDO> orgs = childrenMap.get(parentId);
        if (CollectionUtils.isEmpty(orgs)) {
            return new ArrayList<>();
        }
        List<OrgTreeVO> result = new ArrayList<>(orgs.size());
        for (OrgDO org : orgs) {
            if (org.getId() == null || !visited.add(org.getId())) {
                continue;
            }
            OrgTreeVO node = new OrgTreeVO()
                    .setId(org.getId())
                    .setName(org.getName())
                    .setParentId(parentId)
                    .setParentName(parentName);
            node.setChildren(buildChildren(org.getId(), org.getName(), childrenMap, visited));
            result.add(node);
        }
        return result;
    }

}
