package com.cat.simple.system.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.system.model.dto.OrgCreateDTO;
import com.cat.simple.system.model.dto.OrgQueryDTO;
import com.cat.simple.system.model.dto.OrgUpdateDTO;
import com.cat.simple.system.model.vo.OrgDisplayVO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.OrgVO;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 组织机构服务接口
 */
public interface OrgService {

    /**
     * 新增组织机构（父节点默认 -1；校验父节点存在与同级重名，事务提交后清理机构树缓存）
     */
    Integer add(OrgCreateDTO dto);

    /**
     * 删除组织机构（存在子机构或关联活跃用户时拒绝删除；事务提交后清理机构树缓存）
     */
    void remove(Integer id);

    /**
     * 修改组织机构（校验新父节点不能为自身或下级防成环，且同级不重名；事务提交后清理机构树缓存）
     */
    void update(OrgUpdateDTO dto);

    /**
     * 查询组织机构详情并填充父级名称（不存在抛出业务异常）
     */
    OrgVO info(Integer id);

    /**
     * 分页查询组织机构（parentId 为空时默认查虚拟根节点 -1 下的直属机构）
     */
    PageResult<OrgVO> queryPage(OrgQueryDTO query);

    /**
     * 获取完整组织机构树（以虚拟节点 -1 为根，基于机构树缓存返回）
     */
    OrgTreeVO getOrgTree();

    /**
     * 按机构 ID 集合批量回显机构信息（基于机构树缓存 0 SQL，保留顺序去重，不存在项返回 {@code deleted=true} 兜底）
     */
    List<OrgDisplayVO> selectorInitByIds(List<Integer> ids);

    /**
     * 从机构树缓存展开指定机构集合及其全部下级子孙机构 ID（0 SQL）
     */
    List<Integer> listSubTreeOrgIds(List<Integer> rootOrgIds);

    /**
     * 批量按根机构 ID 映射其自身及全部子孙机构 ID（单次机构树缓存读取，0 SQL）
     */
    Map<Integer, List<Integer>> mapSubTreeOrgIds(Collection<Integer> rootOrgIds);

}
