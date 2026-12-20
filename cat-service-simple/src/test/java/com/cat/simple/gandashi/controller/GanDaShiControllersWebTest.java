package com.cat.simple.gandashi.controller;

import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.simple.gandashi.model.vo.GanDaShiCommentVO;
import com.cat.simple.gandashi.model.vo.GanDaShiPostVO;
import com.cat.simple.gandashi.service.GanDaShiCommentService;
import com.cat.simple.gandashi.service.GanDaShiPostService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 干大事论坛主贴与评论控制器 L1 Web 切片测试
 */
@CatWebMvcTest(controllers = {GanDaShiPostController.class, GanDaShiCommentController.class})
@DisplayName("GanDaShi 控制器 Web 切片测试")
class GanDaShiControllersWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GanDaShiPostService ganDaShiPostService;
    @MockitoBean
    private GanDaShiCommentService ganDaShiCommentService;

    @Test
    @DisplayName("未登录访问干大事接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/ganDaShiPost/info").param("id", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(ganDaShiPostService, ganDaShiCommentService);
    }

    @Test
    @DisplayName("主贴与评论全部接口应正确校验入参并路由")
    void postAndCommentEndpointsShouldRouteAndValidateCorrectly() throws Exception {
        // Post add 校验失败
        mockMvc.perform(post("/ganDaShiPost/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());

        GanDaShiPostVO postVO = new GanDaShiPostVO().setId(1).setTitle("测试主贴");
        when(ganDaShiPostService.add(any())).thenReturn(1);
        when(ganDaShiPostService.info(1)).thenReturn(postVO);
        when(ganDaShiPostService.queryPage(any())).thenReturn(PageResult.of(List.of(postVO), 1L, 1L, 10L));
        when(ganDaShiPostService.cursorPage(any())).thenReturn(CursorResult.of(List.of(postVO), true, "cur-post-1", 20));

        mockMvc.perform(post("/ganDaShiPost/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"测试主贴\",\"content\":\"正文\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));

        mockMvc.perform(get("/ganDaShiPost/info").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("测试主贴"));

        mockMvc.perform(post("/ganDaShiPost/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("/ganDaShiPost/cursorPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"size\":20}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].title").value("测试主贴"))
                .andExpect(jsonPath("$.data.hasMore").value(true))
                .andExpect(jsonPath("$.data.nextCursor").value("cur-post-1"));

        mockMvc.perform(post("/ganDaShiPost/remove").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(ganDaShiPostService).delete(1);

        // Comment endpoints
        mockMvc.perform(post("/ganDaShiComment/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postId\":\"1\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());

        GanDaShiCommentVO commentVO = new GanDaShiCommentVO().setId(10).setComment("好帖");
        when(ganDaShiCommentService.add(any())).thenReturn(commentVO);
        when(ganDaShiCommentService.info(10)).thenReturn(commentVO);
        when(ganDaShiCommentService.queryPage(any())).thenReturn(PageResult.of(List.of(commentVO), 1L, 1L, 10L));
        when(ganDaShiCommentService.cursorPage(any())).thenReturn(CursorResult.of(List.of(commentVO), false, null, 20));

        mockMvc.perform(post("/ganDaShiComment/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postId\":\"1\",\"comment\":\"好帖\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(10));

        mockMvc.perform(get("/ganDaShiComment/info").param("id", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.comment").value("好帖"));

        mockMvc.perform(post("/ganDaShiComment/queryPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postId\":\"1\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("/ganDaShiComment/cursorPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postId\":\"1\",\"size\":20}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].comment").value("好帖"))
                .andExpect(jsonPath("$.data.hasMore").value(false));

        mockMvc.perform(post("/ganDaShiComment/remove").param("id", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(ganDaShiCommentService).delete(10);
    }

}
