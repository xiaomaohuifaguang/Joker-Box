package com.cat.simple.website.controller;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.website.model.dto.WebsiteCreateDTO;
import com.cat.simple.website.model.dto.WebsiteQueryDTO;
import com.cat.simple.website.model.dto.WebsiteUpdateDTO;
import com.cat.simple.website.model.vo.WebsiteGroupVO;
import com.cat.simple.website.model.vo.WebsiteVO;
import com.cat.simple.website.service.WebsiteService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@CatWebMvcTest(controllers = WebsiteController.class)
@DisplayName("WebsiteController Web 切片测试")
class WebsiteControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WebsiteService websiteService;

    @Test
    @DisplayName("未登录访问 /website/group 应返回 401")
    void groupShouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/website/group"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(websiteService);
    }

    @Test
    @DisplayName("新增网站收藏缺少必填字段应返回 400")
    void addShouldReturn400WhenRequiredFieldsMissing() throws Exception {
        mockMvc.perform(post("/website/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "", "url": ""}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(websiteService);
    }

    @Test
    @DisplayName("新增、修改、删除、详情、分页与分组接口路由与响应序列化正常")
    void crudAndGroupEndpointsWork() throws Exception {
        WebsiteVO vo = new WebsiteVO()
                .setId(1).setGroupName("开发").setTitle("GitHub").setUrl("https://github.com")
                .setCreateTime(LocalDateTime.of(2025, 6, 1, 10, 0, 0));

        when(websiteService.add(any(WebsiteCreateDTO.class))).thenReturn(1);
        when(websiteService.info(1)).thenReturn(vo);
        when(websiteService.queryPage(any(WebsiteQueryDTO.class))).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(websiteService.groups()).thenReturn(List.of(new WebsiteGroupVO("开发", List.of(vo))));

        mockMvc.perform(post("/website/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "GitHub", "url": "https://github.com", "groupName": "开发"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value(1));

        mockMvc.perform(post("/website/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 1, "title": "GitHub", "url": "https://github.com", "groupName": "开发"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(websiteService).update(any(WebsiteUpdateDTO.class));

        mockMvc.perform(get("/website/info").param("id", "1").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("GitHub"))
                .andExpect(jsonPath("$.data.createTime").value("2025-06-01 10:00:00"));

        mockMvc.perform(post("/website/queryPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"current": 1, "size": 10, "groupName": "开发", "search": "Git"}
                                """)
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(1));

        mockMvc.perform(get("/website/group").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].groupName").value("开发"))
                .andExpect(jsonPath("$.data[0].child[0].title").value("GitHub"));

        mockMvc.perform(post("/website/delete").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(websiteService).delete(1);
    }

    @Test
    @DisplayName("查询不存在记录抛出业务异常时返回统一错误结构")
    void infoNotFoundReturnsBusinessError() throws Exception {
        when(websiteService.info(999)).thenThrow(new BaseBusinessException("网站收藏不存在: 999"));

        mockMvc.perform(get("/website/info").param("id", "999").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value((int) HttpResultStatus.ERROR.code()))
                .andExpect(jsonPath("$.msg").value("网站收藏不存在: 999"));
    }

}
