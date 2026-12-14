package com.cat.simple.systemprompt.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.UserService;
import com.cat.simple.systemprompt.mapper.SystemPromptMapper;
import com.cat.simple.systemprompt.model.dto.SystemPromptCreateDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptQueryDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptUpdateDTO;
import com.cat.simple.systemprompt.model.entity.SystemPromptDO;
import com.cat.simple.systemprompt.model.vo.SystemPromptVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("SystemPromptServiceImpl 单元测试")
class SystemPromptServiceImplTest {

    @Mock
    private SystemPromptMapper systemPromptMapper;
    @Mock
    private UserService userService;

    private SystemPromptServiceImpl service;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SystemPromptDO.class);
    }

    @BeforeEach
    void setUp() {
        service = new SystemPromptServiceImpl(systemPromptMapper, userService);
        LoginUser loginUser = new LoginUser().setUserId(1).setUsername("admin").setAdmin(true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("add：写入当前登录人 createBy、deleted='0' 并返回新主键")
    void addSetsCreatorAndReturnsId() {
        LocalDateTime deadTime = LocalDateTime.now().plusDays(3);
        doAnswer(inv -> {
            SystemPromptDO entity = inv.getArgument(0);
            entity.setId(88);
            return 1;
        }).when(systemPromptMapper).insert(any(SystemPromptDO.class));

        Integer id = service.add(new SystemPromptCreateDTO().setPrompt("  系统维护通知  ").setDeadTime(deadTime));
        assertEquals(88, id);

        ArgumentCaptor<SystemPromptDO> captor = ArgumentCaptor.forClass(SystemPromptDO.class);
        verify(systemPromptMapper).insert(captor.capture());
        assertEquals("系统维护通知", captor.getValue().getPrompt());
        assertEquals("1", captor.getValue().getCreateBy());
        assertEquals("0", captor.getValue().getDeleted());
        assertEquals(deadTime, captor.getValue().getDeadTime());
        assertNotNull(captor.getValue().getCreateTime());
    }

    @Test
    @DisplayName("queryPage：批量解析创建人昵称，对已删除用户或非数字账号安全兜底不 NPE")
    void queryPageBatchResolvesCreatorNamesSafely() {
        Page<SystemPromptDO> mpPage = new Page<>(1, 10, 3);
        mpPage.setRecords(List.of(
                new SystemPromptDO().setId(1).setPrompt("公告 A").setCreateBy("1"),
                new SystemPromptDO().setId(2).setPrompt("公告 B").setCreateBy("999"),
                new SystemPromptDO().setId(3).setPrompt("公告 C").setCreateBy("system")
        ));
        when(systemPromptMapper.selectSystemPromptPage(any(), any(SystemPromptQueryDTO.class), any(LocalDateTime.class)))
                .thenReturn(mpPage);
        UserSelectorVO admin = new UserSelectorVO();
        admin.setId(1);
        admin.setUsername("admin");
        admin.setNickname("超级管理员");
        when(userService.selectorInitByIds(List.of(1, 999))).thenReturn(List.of(admin));

        PageResult<SystemPromptVO> page = service.queryPage(null);
        assertEquals(3L, page.getTotal());
        assertEquals("超级管理员", page.getRecords().get(0).getCreateByName());
        assertEquals("999", page.getRecords().get(1).getCreateByName());
        assertEquals("system", page.getRecords().get(2).getCreateByName());
        verify(userService, times(1)).selectorInitByIds(any());
    }

    @Test
    @DisplayName("listActive：查询生效中提示并转换为 VO 列表")
    void listActiveReturnsActivePrompts() {
        LocalDateTime future = LocalDateTime.now().plusHours(6);
        when(systemPromptMapper.selectList(any())).thenReturn(List.of(
                new SystemPromptDO().setId(10).setPrompt("今晚 23 点发版").setDeadTime(future)
        ));

        List<SystemPromptVO> active = service.listActive();
        assertEquals(1, active.size());
        assertEquals("今晚 23 点发版", active.get(0).getPrompt());
        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("update / remove / info：记录不存在时抛出业务异常")
    void missingRecordThrowsBusinessException() {
        when(systemPromptMapper.selectById(77)).thenReturn(null);
        when(systemPromptMapper.deleteById(77)).thenReturn(0);

        SystemPromptUpdateDTO updateDTO = new SystemPromptUpdateDTO()
                .setId(77).setPrompt("更新").setDeadTime(LocalDateTime.now().plusDays(1));
        assertThrows(BaseBusinessException.class, () -> service.update(updateDTO));
        assertThrows(BaseBusinessException.class, () -> service.remove(77));
        assertThrows(BaseBusinessException.class, () -> service.info(77));
    }

}
