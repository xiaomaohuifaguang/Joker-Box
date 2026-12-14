package com.cat.simple.website.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.simple.website.mapper.WebsiteMapper;
import com.cat.simple.website.model.dto.WebsiteCreateDTO;
import com.cat.simple.website.model.dto.WebsiteQueryDTO;
import com.cat.simple.website.model.dto.WebsiteUpdateDTO;
import com.cat.simple.website.model.entity.WebsiteDO;
import com.cat.simple.website.model.vo.WebsiteGroupVO;
import com.cat.simple.website.model.vo.WebsiteVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("WebsiteServiceImpl 单元测试")
class WebsiteServiceImplTest {

    @Mock
    private WebsiteMapper websiteMapper;

    private WebsiteServiceImpl service;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, WebsiteDO.class);
    }

    @BeforeEach
    void setUp() {
        service = new WebsiteServiceImpl(websiteMapper);
    }

    @Test
    @DisplayName("add：空白分组自动归入“默认”，并修剪标题与地址前后空格")
    void addDefaultsBlankGroupNameAndTrimsFields() {
        WebsiteCreateDTO dto = new WebsiteCreateDTO()
                .setGroupName("   ")
                .setTitle("  GitHub  ")
                .setUrl("  https://github.com  ")
                .setDescription("代码托管");

        doAnswer(inv -> {
            WebsiteDO entity = inv.getArgument(0);
            entity.setId(42);
            return 1;
        }).when(websiteMapper).insert(any(WebsiteDO.class));

        Integer id = service.add(dto);
        assertEquals(42, id);

        ArgumentCaptor<WebsiteDO> captor = ArgumentCaptor.forClass(WebsiteDO.class);
        verify(websiteMapper).insert(captor.capture());
        WebsiteDO saved = captor.getValue();
        assertEquals("默认", saved.getGroupName());
        assertEquals("GitHub", saved.getTitle());
        assertEquals("https://github.com", saved.getUrl());
        assertNotNull(saved.getCreateTime());
        assertNotNull(saved.getUpdateTime());
    }

    @Test
    @DisplayName("groups：按首次出现顺序聚合分组，空白分组归入“默认”")
    void groupsAggregatesInInsertionOrderWithDefaultFallback() {
        when(websiteMapper.selectList(any())).thenReturn(List.of(
                new WebsiteDO().setId(1).setGroupName("开发工具").setTitle("GitHub").setUrl("https://github.com"),
                new WebsiteDO().setId(2).setGroupName(null).setTitle("文档").setUrl("https://docs.example.com"),
                new WebsiteDO().setId(3).setGroupName("开发工具").setTitle("Maven").setUrl("https://maven.apache.org"),
                new WebsiteDO().setId(4).setGroupName("  ").setTitle("笔记").setUrl("https://notes.example.com")
        ));

        List<WebsiteGroupVO> groups = service.groups();
        assertEquals(2, groups.size());
        assertEquals("开发工具", groups.get(0).getGroupName());
        assertEquals(2, groups.get(0).getChild().size());
        assertEquals("默认", groups.get(1).getGroupName());
        assertEquals(2, groups.get(1).getChild().size());
        assertEquals("默认", groups.get(1).getChild().get(0).getGroupName());
    }

    @Test
    @DisplayName("queryPage：入参为 null 时使用默认分页并正确转换 VO")
    void queryPageSupportsNullParam() {
        Page<WebsiteDO> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(new WebsiteDO().setId(1).setTitle("Spring").setUrl("https://spring.io").setGroupName("文档")));
        when(websiteMapper.selectWebsitePage(any(), any(WebsiteQueryDTO.class))).thenReturn(mpPage);

        PageResult<WebsiteVO> result = service.queryPage(null);
        assertEquals(1L, result.getTotal());
        assertEquals(1, result.getRecords().size());
        assertEquals("Spring", result.getRecords().get(0).getTitle());
    }

    @Test
    @DisplayName("update / delete / info：记录不存在时统一抛出业务异常")
    void missingRecordThrowsBusinessException() {
        when(websiteMapper.selectById(99)).thenReturn(null);
        when(websiteMapper.deleteById(99)).thenReturn(0);

        WebsiteUpdateDTO updateDTO = new WebsiteUpdateDTO()
                .setId(99).setTitle("A").setUrl("https://a.com");
        assertThrows(BaseBusinessException.class, () -> service.update(updateDTO));
        assertThrows(BaseBusinessException.class, () -> service.delete(99));
        assertThrows(BaseBusinessException.class, () -> service.info(99));
    }

    @Test
    @DisplayName("update：更新已存在记录并规范化字段")
    void updatePersistsNormalizedFields() {
        WebsiteDO existing = new WebsiteDO().setId(5).setTitle("旧标题").setUrl("https://old.com").setGroupName("默认");
        when(websiteMapper.selectById(5)).thenReturn(existing);

        service.update(new WebsiteUpdateDTO()
                .setId(5).setTitle(" 新标题 ").setUrl(" https://new.com ").setGroupName(" 工具 ").setDescription("更新简介"));

        ArgumentCaptor<WebsiteDO> captor = ArgumentCaptor.forClass(WebsiteDO.class);
        verify(websiteMapper).updateById(captor.capture());
        assertEquals("新标题", captor.getValue().getTitle());
        assertEquals("https://new.com", captor.getValue().getUrl());
        assertEquals("工具", captor.getValue().getGroupName());
        assertEquals("更新简介", captor.getValue().getDescription());
        assertNotNull(captor.getValue().getUpdateTime());
    }

}
