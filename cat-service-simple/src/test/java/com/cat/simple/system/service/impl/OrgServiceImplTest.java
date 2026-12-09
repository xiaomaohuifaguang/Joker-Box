package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.mapper.OrgMapper;
import com.cat.simple.system.model.dto.OrgCreateDTO;
import com.cat.simple.system.model.dto.OrgUpdateDTO;
import com.cat.simple.system.model.entity.OrgDO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.OrgVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * OrgServiceImpl L1 纯单元测试：覆盖防成环、同级重名校验、子机构/活跃用户删前保护与机构树缓存清理。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OrgServiceImpl 组织机构服务单元测试")
class OrgServiceImplTest {

    @Mock
    private OrgMapper orgMapper;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private OrgServiceImpl orgService;

    @Test
    @DisplayName("新增机构未传 parentId 时应默认挂载根节点 -1，校验同级不重名并清理机构树缓存")
    void addShouldDefaultToRootAndEvictOrgTreeCache() {
        OrgCreateDTO dto = new OrgCreateDTO();
        dto.setName("  研发部  ");

        when(orgMapper.selectCount(any())).thenReturn(0L);

        orgService.add(dto);

        ArgumentCaptor<OrgDO> captor = ArgumentCaptor.forClass(OrgDO.class);
        verify(orgMapper).insert(captor.capture());
        assertThat(captor.getValue().getParentId()).isEqualTo(OrgConstants.ROOT_PARENT_ID);
        assertThat(captor.getValue().getName()).isEqualTo("研发部");
        verify(cacheService).delete(OrgConstants.ORG_TREE);
    }

    @Test
    @DisplayName("新增机构同级存在重名时应抛出业务异常")
    void addShouldRejectDuplicateSiblingName() {
        OrgCreateDTO dto = new OrgCreateDTO();
        dto.setParentId(OrgConstants.ROOT_PARENT_ID);
        dto.setName("研发部");
        when(orgMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> orgService.add(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("同级下已存在同名机构");

        verify(orgMapper, never()).insert(any(OrgDO.class));
        verifyNoInteractions(cacheService);
    }

    @Test
    @DisplayName("删除机构时存在子机构或关联用户应拒绝；均无关联时应删除并清理机构树缓存")
    void removeShouldGuardChildrenAndActiveUsers() {
        when(orgMapper.selectById(10)).thenReturn(buildOrg(10, -1, "研发部"));

        // 有子机构
        when(orgMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> orgService.remove(10))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("该机构下仍存在子机构，请先删除子机构");

        // 无子机构但有活跃用户
        when(orgMapper.selectCount(any())).thenReturn(0L);
        when(orgMapper.countActiveUsersByOrgId(10)).thenReturn(3L);
        assertThatThrownBy(() -> orgService.remove(10))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("该机构下仍存在关联用户，无法删除");

        verify(orgMapper, never()).deleteById(any(Integer.class));

        // 清理干净后删除成功
        when(orgMapper.countActiveUsersByOrgId(10)).thenReturn(0L);
        orgService.remove(10);

        verify(orgMapper).deleteById(10);
        verify(cacheService).delete(OrgConstants.ORG_TREE);
    }

    @Test
    @DisplayName("修改机构父级为自身或下级子机构时应拦截防成环")
    void updateShouldRejectSelfOrDescendantAsParent() {
        when(orgMapper.selectById(10)).thenReturn(buildOrg(10, -1, "总公司"));
        when(orgMapper.selectById(20)).thenReturn(buildOrg(20, 10, "研发部"));
        when(orgMapper.selectById(30)).thenReturn(buildOrg(30, 20, "后端组"));

        OrgUpdateDTO selfParent = new OrgUpdateDTO();
        selfParent.setId(10);
        selfParent.setParentId(10);
        selfParent.setName("总公司");

        assertThatThrownBy(() -> orgService.update(selfParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级机构不能为自身");

        OrgUpdateDTO descendantParent = new OrgUpdateDTO();
        descendantParent.setId(10);
        descendantParent.setParentId(30);
        descendantParent.setName("总公司");

        assertThatThrownBy(() -> orgService.update(descendantParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("不能将父级机构设置为自身的下级机构");

        verify(orgMapper, never()).updateById(any(OrgDO.class));
        verifyNoInteractions(cacheService);
    }

    @Test
    @DisplayName("查询机构详情应正确解析虚拟根节点名称与普通父节点名称")
    void infoShouldResolveRootAndParentNames() {
        when(orgMapper.selectById(10)).thenReturn(buildOrg(10, OrgConstants.ROOT_PARENT_ID, "总公司"));
        when(orgMapper.selectById(20)).thenReturn(buildOrg(20, 10, "研发部"));

        OrgVO topVo = orgService.info(10);
        OrgVO childVo = orgService.info(20);

        assertThat(topVo.getParentName()).isEqualTo(OrgConstants.ROOT_ORG_NAME);
        assertThat(childVo.getParentName()).isEqualTo("总公司");
    }

    @Test
    @DisplayName("修改机构成功、分页默认查根节点与递归构建机构树应正常工作")
    void updateSuccessQueryPageAndGetOrgTreeShouldWork() {
        // 1. 修改机构成功
        when(orgMapper.selectById(20)).thenReturn(buildOrg(20, 10, "研发部"));
        when(orgMapper.selectById(10)).thenReturn(buildOrg(10, -1, "总公司"));
        when(orgMapper.selectCount(any())).thenReturn(0L);

        OrgUpdateDTO updateDto = new OrgUpdateDTO();
        updateDto.setId(20);
        updateDto.setParentId(10);
        updateDto.setName("  技术研发部  ");
        orgService.update(updateDto);

        verify(orgMapper).updateById(any(OrgDO.class));
        verify(cacheService).delete(OrgConstants.ORG_TREE);

        // 2. 分页默认 parentId = -1
        OrgVO vo = new OrgVO();
        vo.setId(10);
        Page<OrgVO> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(vo));
        when(orgMapper.selectOrgPage(any(IPage.class), any())).thenReturn(mpPage);
        assertThat(orgService.queryPage(null).getTotal()).isEqualTo(1L);

        // 3. 递归构建组织机构树（通过 getOrLoad 回源）
        when(orgMapper.selectList(any())).thenReturn(List.of(
                buildOrg(10, OrgConstants.ROOT_PARENT_ID, "总公司"),
                buildOrg(20, 10, "研发部")
        ));
        when(cacheService.getOrLoad(eq(OrgConstants.ORG_TREE), eq(OrgTreeVO.class), any()))
                .thenAnswer(inv -> {
                    Supplier<OrgTreeVO> loader = inv.getArgument(2);
                    return loader.get();
                });

        OrgTreeVO tree = orgService.getOrgTree();
        assertThat(tree.getId()).isEqualTo(OrgConstants.ROOT_PARENT_ID);
        assertThat(tree.getChildren()).hasSize(1);
        assertThat(tree.getChildren().get(0).getChildren()).extracting(OrgTreeVO::getName).containsExactly("研发部");
    }

    private static OrgDO buildOrg(Integer id, Integer parentId, String name) {
        OrgDO org = new OrgDO();
        org.setId(id);
        org.setParentId(parentId);
        org.setName(name);
        return org;
    }

}
