package com.cat.simple.task;

import com.cat.simple.log.mapper.WebLogMapper;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.mapper.UserMapper;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.task.config.TaskProperties;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("WebLogBakTask 与 InitSystemTask 单元测试")
class TaskUnitTest {

    @Mock
    private WebLogMapper webLogMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private ObjectProvider<LockProvider> lockProviderProvider;
    @Mock
    private LockProvider lockProvider;

    @Test
    @DisplayName("WebLogBakTask 应按保留天数归档至备份表并清理主表过期记录")
    void webLogBakTaskShouldArchiveAndDeleteExpiredLogs() {
        TaskProperties props = new TaskProperties();
        props.setWebLogRetainDays(3);
        WebLogBakTask task = new WebLogBakTask(webLogMapper, props);

        String expectedCutoff = LocalDate.now().minusDays(3).format(DateTimeFormatter.ISO_LOCAL_DATE);
        when(webLogMapper.archiveBefore(expectedCutoff)).thenReturn(12);
        when(webLogMapper.delete(any())).thenReturn(12);

        task.bak();

        verify(webLogMapper).archiveBefore(expectedCutoff);
        verify(webLogMapper).delete(any());
    }

    @Test
    @DisplayName("InitSystemTask 在未抢到分布式锁时应安全跳过，抢到锁时应幂等补齐超管、基础角色并释放锁")
    void initSystemTaskShouldRespectDistributedLockAndBeIdempotent() {
        InitSystemTask task = new InitSystemTask(
                userMapper, roleMapper, passwordEncoder, lockProviderProvider, null);

        // 1. 分布式锁已被其他节点持有 -> 直接跳过
        when(lockProviderProvider.getIfAvailable()).thenReturn(lockProvider);
        when(lockProvider.lock(any(LockConfiguration.class))).thenReturn(Optional.empty());
        task.run(new DefaultApplicationArguments());
        verifyNoInteractions(userMapper, roleMapper);

        // 2. 抢到锁且库内为空 -> 初始化超管、两个角色、两条绑定并解锁
        SimpleLock heldLock = mock(SimpleLock.class);
        when(lockProvider.lock(any(LockConfiguration.class))).thenReturn(Optional.of(heldLock));
        when(userMapper.selectById(UserConstants.SUPER_ADMIN_USER_ID)).thenReturn(null);
        when(roleMapper.selectById(RoleConstants.ROLE_ADMIN_ID)).thenReturn(null);
        when(roleMapper.selectById(RoleConstants.ROLE_DEFAULT_ID)).thenReturn(null);
        when(roleMapper.getRolesByUserId(UserConstants.SUPER_ADMIN_USER_ID)).thenReturn(List.of());
        when(passwordEncoder.encode(UserConstants.DEFAULT_PASSWORD)).thenReturn("ENC_PWD");

        task.initAuth();

        ArgumentCaptor<UserDO> userCaptor = ArgumentCaptor.forClass(UserDO.class);
        verify(userMapper).insert(userCaptor.capture());
        assertThat(userCaptor.getValue().getUsername()).isEqualTo("admin");
        assertThat(userCaptor.getValue().getPassword()).isEqualTo("ENC_PWD");

        verify(roleMapper, times(2)).insert(any(RoleDO.class));
        verify(userMapper).insertUserAndRole(eq(UserConstants.SUPER_ADMIN_USER_ID), eq(RoleConstants.ROLE_ADMIN_ID), any());
        verify(userMapper).insertUserAndRole(eq(UserConstants.SUPER_ADMIN_USER_ID), eq(RoleConstants.ROLE_DEFAULT_ID), any());
        verify(heldLock).unlock();

        // 3. 已初始化完毕时再次运行 -> 幂等不重复写入
        when(lockProviderProvider.getIfAvailable()).thenReturn(null);
        when(userMapper.selectById(UserConstants.SUPER_ADMIN_USER_ID)).thenReturn(new UserDO());
        RoleDO adminRole = new RoleDO();
        adminRole.setId(RoleConstants.ROLE_ADMIN_ID);
        RoleDO defaultRole = new RoleDO();
        defaultRole.setId(RoleConstants.ROLE_DEFAULT_ID);
        when(roleMapper.selectById(RoleConstants.ROLE_ADMIN_ID)).thenReturn(adminRole);
        when(roleMapper.selectById(RoleConstants.ROLE_DEFAULT_ID)).thenReturn(defaultRole);
        when(roleMapper.getRolesByUserId(UserConstants.SUPER_ADMIN_USER_ID)).thenReturn(List.of(adminRole, defaultRole));

        task.initAuth();
        verify(userMapper, times(1)).insert(any(UserDO.class));
        verify(roleMapper, times(2)).insert(any(RoleDO.class));
    }

}
