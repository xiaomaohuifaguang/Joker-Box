package com.cat.simple.system.controller;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.model.dto.UserQueryDTO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 用户模块 Controller 层完整 Web 切片测试样板（L1）：
 * 验证全部接口路由、鉴权 401、参数校验、全局异常处理、TraceId 透传及 Jackson 时间/Long 序列化规则。
 */
@CatWebMvcTest(controllers = UserController.class)
@DisplayName("UserController Web 切片测试")
class UserControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    @DisplayName("未登录访问受保护接口应返回 401 统一 JSON 并自动生成 X-Trace-Id")
    void userInfoShouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/user/userInfo").param("userId", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(TraceIdFilter.HEADER_NAME))
                .andExpect(jsonPath("$.code").value(401));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("已登录查询用户详情应正确透传 TraceId，且按规范序列化 LocalDateTime 与包装类型 Long")
    void userInfoShouldSerializeDateTimeAndBoxedLongAsExpected() throws Exception {
        // given
        UserExtendVO extend = new UserExtendVO();
        extend.setUserId(1);
        extend.setSex("男");
        extend.setMail("admin@example.com");
        extend.setPhone(13800138000L);

        UserVO vo = new UserVO();
        vo.setId(1);
        vo.setUsername("admin");
        vo.setNickname("系统管理员");
        vo.setCreateTime(LocalDateTime.of(2025, 6, 1, 12, 30, 45));
        vo.setUserExtend(extend);

        when(userService.getUserInfo(1)).thenReturn(vo);

        // when & then
        mockMvc.perform(get("/user/userInfo")
                        .param("userId", "1")
                        .header(TraceIdFilter.HEADER_NAME, "req-trace-001")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(header().string(TraceIdFilter.HEADER_NAME, "req-trace-001"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.timestamp").isNumber())
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.createTime").value("2025-06-01 12:30:45"))
                .andExpect(jsonPath("$.data.userExtend.phone").isString())
                .andExpect(jsonPath("$.data.userExtend.phone").value("13800138000"));
    }

    @Test
    @DisplayName("缺少必填 Query 参数应由 GlobalExceptionHandler 返回 400")
    void userInfoShouldReturn400WhenRequiredParamMissing() throws Exception {
        mockMvc.perform(get("/user/userInfo")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg", containsString("userId")));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("Service 抛出业务异常时应统一包装为 HttpResult 错误响应")
    void userInfoShouldHandleBaseBusinessException() throws Exception {
        when(userService.getUserInfo(999)).thenThrow(new BaseBusinessException("用户不存在"));

        mockMvc.perform(get("/user/userInfo")
                        .param("userId", "999")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value((int) HttpResultStatus.ERROR.code()))
                .andExpect(jsonPath("$.msg").value("用户不存在"));
    }

    @Test
    @DisplayName("分页查询用户应支持 JSON 请求体与空请求体，并正确返回 PageResult 结构")
    void queryPageShouldReturnPageResultWithJsonOrEmptyBody() throws Exception {
        UserVO item = new UserVO();
        item.setId(10);
        item.setUsername("alice");
        item.setCreateTime(LocalDateTime.of(2025, 6, 1, 8, 0, 0));
        when(userService.queryPage(any())).thenReturn(PageResult.of(List.of(item), 1L, 1L, 10L));

        // 带 JSON 查询体
        mockMvc.perform(post("/user/queryPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"current": 1, "size": 10, "search": "alice", "roleId": 2}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].username").value("alice"))
                .andExpect(jsonPath("$.data.records[0].createTime").value("2025-06-01 08:00:00"));

        // 空请求体（@RequestBody(required = false)）
        mockMvc.perform(post("/user/queryPage")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(userService).queryPage(any(UserQueryDTO.class));
        verify(userService).queryPage(isNull());
    }

    @Test
    @DisplayName("查询用户已绑定角色与机构列表应正确路由并返回列表")
    void rolesAndOrgsShouldReturnBoundLists() throws Exception {
        RoleVO role = new RoleVO();
        role.setId(2);
        role.setName("默认角色");
        when(userService.getRolesByUserId(10)).thenReturn(List.of(role));

        OrgVO org = new OrgVO();
        org.setId(20);
        org.setName("总公司/研发部");
        when(userService.getOrgsByUserId(10)).thenReturn(List.of(org));

        mockMvc.perform(get("/user/roles")
                        .param("userId", "10")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(2))
                .andExpect(jsonPath("$.data[0].name").value("默认角色"));

        mockMvc.perform(get("/user/orgs")
                        .param("userId", "10")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(20))
                .andExpect(jsonPath("$.data[0].name").value("总公司/研发部"));
    }

    @Test
    @DisplayName("删除、重置密码与角色/机构绑定解绑 POST 接口应正确解析参数并委派 Service")
    void mutationEndpointsShouldBindQueryParamsAndDelegateToService() throws Exception {
        mockMvc.perform(post("/user/delete").param("userId", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(userService).delete(10);

        mockMvc.perform(post("/user/resetPassword").param("userId", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(userService).resetPassword(10);

        mockMvc.perform(post("/user/addRole").param("userId", "10").param("roleId", "3").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(userService).addRole(10, 3);

        mockMvc.perform(post("/user/deleteRole").param("userId", "10").param("roleId", "3").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(userService).deleteRole(10, 3);

        mockMvc.perform(post("/user/addOrg").param("userId", "10").param("orgId", "20").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(userService).addOrg(10, 20);

        mockMvc.perform(post("/user/deleteOrg").param("userId", "10").param("orgId", "20").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(userService).deleteOrg(10, 20);
    }

    @Test
    @DisplayName("人员选择器传入空串 search 与按 ID 列表回显应正常通过")
    void selectorEndpointsShouldSupportEmptySearchAndIdList() throws Exception {
        UserSelectorVO item = new UserSelectorVO();
        item.setId(1001);
        item.setUsername("alice");
        item.setNickname("爱丽丝");
        when(userService.selectorUserWithInfo("")).thenReturn(List.of(item));
        when(userService.selectorInitByIds(List.of(1001))).thenReturn(List.of(item));
        when(userService.selectorByScope(any())).thenReturn(List.of(item));

        mockMvc.perform(get("/user/selectorUserWithInfo")
                        .param("search", "")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].username").value("alice"));

        mockMvc.perform(post("/user/selectorInitByIds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[1001]")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].id").value(1001));

        mockMvc.perform(post("/user/selectorByScope")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgIds\":[10],\"includeSubOrg\":true,\"limit\":20}")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].id").value(1001));

        verify(userService).selectorUserWithInfo("");
        verify(userService).selectorInitByIds(List.of(1001));
        verify(userService).selectorByScope(any());
    }

}
