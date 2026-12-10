package com.cat.simple.task;

import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.mapper.UserMapper;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.entity.UserDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 系统启动基础权限数据幂等初始化器。
 * <p>
 * 应用启动就绪后执行，优先通过 ShedLock {@link LockProvider} 获取短分布式锁防止多实例并发初始化，
 * 校验并按需补齐超级管理员账号（id=1）、超级管理员角色（id=1）、普通用户角色（id=2）及其绑定关系。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "cat.task", name = "init-system-enabled", havingValue = "true", matchIfMissing = true)
public class InitSystemTask implements ApplicationRunner {

    private static final String LOCK_NAME = "InitSystemTask.initAuth";

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<LockProvider> lockProviderProvider;
    private final TransactionTemplate transactionTemplate;

    @Override
    public void run(ApplicationArguments args) {
        initAuth();
    }

    /**
     * 幂等校验并补齐系统必备超管用户与基础角色
     */
    public void initAuth() {
        LockProvider lockProvider = lockProviderProvider.getIfAvailable();
        Optional<SimpleLock> acquiredLock = Optional.empty();
        if (lockProvider != null) {
            LockConfiguration lockConfig = new LockConfiguration(
                    Instant.now(),
                    LOCK_NAME,
                    Duration.ofMinutes(2),
                    Duration.ofSeconds(5)
            );
            acquiredLock = lockProvider.lock(lockConfig);
            if (acquiredLock.isEmpty()) {
                log.info("[InitSystemTask] 其他节点正在执行系统权限初始化，跳过本次执行");
                return;
            }
        }

        try {
            if (transactionTemplate != null) {
                transactionTemplate.executeWithoutResult(status -> doEnsureBaseAuth());
            } else {
                doEnsureBaseAuth();
            }
        } finally {
            acquiredLock.ifPresent(SimpleLock::unlock);
        }
    }

    private void doEnsureBaseAuth() {
        log.info("[InitSystemTask] 开始校验系统必备用户与基础角色");
        LocalDateTime now = LocalDateTime.now();

        UserDO adminUser = userMapper.selectById(UserConstants.SUPER_ADMIN_USER_ID);
        if (adminUser == null) {
            log.info("[InitSystemTask] 超级管理员不存在，自动初始化...");
            UserDO user = new UserDO();
            user.setId(UserConstants.SUPER_ADMIN_USER_ID);
            user.setType(UserConstants.USER_TYPE_NORMAL);
            user.setUsername("admin");
            user.setPassword(passwordEncoder.encode(UserConstants.DEFAULT_PASSWORD));
            user.setNickname("超级管理员");
            user.setDeleted("0");
            user.setCreateTime(now);
            user.setUpdateTime(now);
            userMapper.insert(user);
            log.info("[InitSystemTask] 超级管理员初始化完成");
        }

        RoleDO adminRole = roleMapper.selectById(RoleConstants.ROLE_ADMIN_ID);
        if (adminRole == null) {
            log.info("[InitSystemTask] 超级管理员角色不存在，自动初始化...");
            RoleDO role = new RoleDO();
            role.setId(RoleConstants.ROLE_ADMIN_ID);
            role.setName("超级管理员");
            role.setAdmin("1");
            role.setDeleted("0");
            role.setCreateTime(now);
            role.setUpdateTime(now);
            roleMapper.insert(role);
            log.info("[InitSystemTask] 超级管理员角色初始化完成");
        }

        RoleDO defaultRole = roleMapper.selectById(RoleConstants.ROLE_DEFAULT_ID);
        if (defaultRole == null) {
            log.info("[InitSystemTask] 普通用户角色不存在，自动初始化...");
            RoleDO role = new RoleDO();
            role.setId(RoleConstants.ROLE_DEFAULT_ID);
            role.setName("普通用户");
            role.setAdmin("0");
            role.setDeleted("0");
            role.setCreateTime(now);
            role.setUpdateTime(now);
            roleMapper.insert(role);
            log.info("[InitSystemTask] 普通用户角色初始化完成");
        }

        List<RoleDO> boundRoles = roleMapper.getRolesByUserId(UserConstants.SUPER_ADMIN_USER_ID);
        Set<Integer> boundRoleIds = boundRoles == null
                ? Set.of()
                : boundRoles.stream().map(RoleDO::getId).collect(Collectors.toSet());
        if (!boundRoleIds.contains(RoleConstants.ROLE_ADMIN_ID)) {
            userMapper.insertUserAndRole(UserConstants.SUPER_ADMIN_USER_ID, RoleConstants.ROLE_ADMIN_ID, now);
            log.info("[InitSystemTask] 已为超级管理员补齐超管角色绑定");
        }
        if (!boundRoleIds.contains(RoleConstants.ROLE_DEFAULT_ID)) {
            userMapper.insertUserAndRole(UserConstants.SUPER_ADMIN_USER_ID, RoleConstants.ROLE_DEFAULT_ID, now);
            log.info("[InitSystemTask] 已为超级管理员补齐普通用户角色绑定");
        }
    }

}
