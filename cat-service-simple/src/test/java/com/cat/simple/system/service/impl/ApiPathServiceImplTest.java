package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.Cascade;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.model.dto.ApiPathSaveDTO;
import com.cat.simple.system.model.dto.ApiPathUpdateDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.vo.ApiPathVO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * ApiPathServiceImpl L1 纯单元测试：覆盖全量同步 upsert/保留白名单/清失效关联、单条更新清缓存、查询与级联。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ApiPathServiceImpl API路径服务单元测试")
class ApiPathServiceImplTest {

    @Mock
    private ApiPathMapper apiPathMapper;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private ApiPathServiceImpl apiPathService;

    @BeforeAll
    static void initLambdaCache() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ApiPathDO.class);
    }

    @Test
    @DisplayName("全量保存空服务名应报错，空列表应安全短路")
    void saveBatchShouldValidateServerAndShortCircuitEmptyList() {
        assertThatThrownBy(() -> apiPathService.saveBatch("  ", List.of()))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("服务名称不能为空");

        apiPathService.saveBatch("joker-box", Collections.emptyList());
        verifyNoInteractions(apiPathMapper, cacheService);
    }

    @Test
    @DisplayName("全量保存应区分新增与更新、清理失效路径及关联关系，并在提交后清理鉴权缓存")
    void saveBatchShouldUpsertPruneStaleAndEvictAuthCache() {
        ApiPathSaveDTO fresh = new ApiPathSaveDTO();
        fresh.setPath("/user/newApi");
        fresh.setName("新接口");
        fresh.setGroupName("用户管理");
        fresh.setWhiteList("1");

        ApiPathSaveDTO existingDto = new ApiPathSaveDTO();
        existingDto.setPath("/user/userInfo");
        existingDto.setName("用户详情");
        existingDto.setGroupName("用户管理");
        existingDto.setWhiteList("0");

        ApiPathDO existingDo = new ApiPathDO();
        existingDo.setServer("joker-box");
        existingDo.setPath("/user/userInfo");
        existingDo.setWhiteList("1");

        when(apiPathMapper.selectOne(any())).thenReturn(null, existingDo);

        apiPathService.saveBatch(" joker-box ", List.of(fresh, existingDto));

        verify(apiPathMapper).insert(any(ApiPathDO.class));
        verify(apiPathMapper).update(eq(null), any());
        verify(apiPathMapper).deleteStaleRoleApi("joker-box", List.of("/user/newApi", "/user/userInfo"));
        verify(apiPathMapper).deleteStalePermissionApi("joker-box", List.of("/user/newApi", "/user/userInfo"));
        verify(apiPathMapper).delete(any());
        verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
    }

    @Test
    @DisplayName("更新白名单不存在应报错；存在时应更新并删除鉴权 Hash 中对应 field")
    void updateShouldValidateExistenceAndDeleteHashField() {
        ApiPathUpdateDTO dto = new ApiPathUpdateDTO();
        dto.setServer("joker-box");
        dto.setPath("/user/userInfo");
        dto.setWhiteList("1");

        when(apiPathMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> apiPathService.update(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("API路径不存在");

        ApiPathDO existing = new ApiPathDO();
        existing.setServer("joker-box");
        existing.setPath("/user/userInfo");
        when(apiPathMapper.selectOne(any())).thenReturn(existing);

        apiPathService.update(dto);

        verify(apiPathMapper).update(eq(null), any());
        verify(cacheService).hDelete(RoleConstants.API_PATH_AUTH.prefix(), "joker-box:/user/userInfo");
    }

    @Test
    @DisplayName("分页、详情、选择器与级联查询应正确组装数据")
    void queryInfoSelectorAndCascadeShouldWork() {
        ApiPathVO vo = new ApiPathVO();
        vo.setServer("joker-box");
        vo.setPath("/user/userInfo");
        Page<ApiPathVO> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(vo));
        when(apiPathMapper.selectApiPathPage(any(IPage.class), any())).thenReturn(mpPage);

        PageResult<ApiPathVO> page = apiPathService.queryPage(null);
        assertThat(page.getTotal()).isEqualTo(1L);

        ApiPathDO entity = new ApiPathDO();
        entity.setServer("joker-box");
        entity.setPath("/user/userInfo");
        entity.setWhiteList("1");
        when(apiPathMapper.selectOne(any())).thenReturn(entity);
        assertThat(apiPathService.info("joker-box", "/user/userInfo").getWhiteList()).isEqualTo("1");

        when(apiPathMapper.selectServers()).thenReturn(List.of("joker-box"));
        when(apiPathMapper.selectGroups("joker-box")).thenReturn(List.of("用户管理"));

        List<SelectOption> servers = apiPathService.selector(null);
        List<SelectOption> groups = apiPathService.selector("joker-box");
        List<Cascade> cascade = apiPathService.cascadeServerGroup();

        assertThat(servers).extracting(SelectOption::getValue).containsExactly("joker-box");
        assertThat(groups).extracting(SelectOption::getValue).containsExactly("用户管理");
        assertThat(cascade).hasSize(1);
        assertThat(cascade.get(0).getChildren()).extracting(Cascade::getLabel).containsExactly("用户管理");
    }

}
