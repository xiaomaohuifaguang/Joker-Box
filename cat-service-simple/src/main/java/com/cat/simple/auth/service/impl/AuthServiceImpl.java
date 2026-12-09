package com.cat.simple.auth.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.auth.config.AuthProperties;
import com.cat.simple.auth.constant.AuthConstants;
import com.cat.simple.auth.model.dto.ChangePasswordDTO;
import com.cat.simple.auth.model.dto.LoginDTO;
import com.cat.simple.auth.model.dto.ProfileUpdateDTO;
import com.cat.simple.auth.model.dto.RegisterDTO;
import com.cat.simple.auth.model.vo.CurrentUserVO;
import com.cat.simple.auth.service.AuthService;
import com.cat.simple.auth.util.JwtTokenProvider;
import com.cat.simple.file.service.FileService;
import com.cat.simple.mail.constant.MailConstants;
import com.cat.simple.mail.service.MailService;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.mapper.UserExtendMapper;
import com.cat.simple.system.mapper.UserMapper;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.entity.UserExtendDO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.service.MenuService;
import com.cat.simple.system.service.RoleService;
import com.cat.simple.system.service.UserService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;

/**
 * 认证鉴权核心服务实现
 */
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserService userService;
    private final RoleService roleService;
    private final MenuService menuService;
    private final MailService mailService;
    private final FileService fileService;
    private final UserMapper userMapper;
    private final UserExtendMapper userExtendMapper;
    private final PasswordEncoder passwordEncoder;
    private final CacheService cacheService;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthProperties authProperties;

    @Override
    public String login(LoginDTO dto) {
        UserDO user = userService.getByUsername(dto.getUsername());
        if (user == null || !passwordEncoder.matches(dto.getPassword(), user.getPassword())) {
            throw new BaseBusinessException(HttpResultStatus.UNAUTHORIZED, "用户名或密码错误");
        }

        long expireSeconds = authProperties.getTokenExpireSeconds();
        JwtTokenProvider.IssuedToken issued = jwtTokenProvider.createToken(user.getId(), user.getUsername(), expireSeconds);

        // 基于每用户独立 ZSet（member=jti, score=过期时间戳）维护多端登录态：
        // 1. 原子清理已过期 jti；2. 按最大设备数 FIFO 淘汰最早令牌；3. 原子写入新 jti 并统一设置过期时间
        Integer userId = user.getId();
        String tokenKey = UserConstants.USER_TOKENS.key(userId);
        long nowMillis = System.currentTimeMillis();
        cacheService.zRemoveRangeByScore(tokenKey, Double.NEGATIVE_INFINITY, nowMillis);

        int maxDevices = Math.max(1, authProperties.getMaxLoginDevices());
        long currentCount = cacheService.zCard(tokenKey);
        if (currentCount >= maxDevices) {
            cacheService.zRemoveRange(tokenKey, 0, currentCount - maxDevices);
        }

        cacheService.zAdd(tokenKey, issued.jti(), issued.expireAtMillis());
        cacheService.expire(tokenKey, Duration.ofSeconds(expireSeconds));

        // 刷新当前用户的标准化 LoginUser 缓存（同时覆盖可能存在的空值短缓存）
        LoginUser loginUser = userService.buildLoginUser(user);
        cacheService.set(
                UserConstants.LOGIN_USER.key(userId),
                loginUser,
                Duration.ofSeconds(authProperties.getTokenExpireSeconds())
        );

        return issued.token();
    }

    @Override
    public void sendMailCode(String mail) {
        mailService.sendCode(mail);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void register(RegisterDTO dto) {
        String username = dto.getUsername().trim();
        String mail = dto.getMail().trim().toLowerCase(Locale.ROOT);
        String code = dto.getCode().trim();

        if (!AuthConstants.ACCOUNT_PATTERN.matcher(username).matches()) {
            throw new BaseBusinessException("账号不符合规范（需字母开头，4~20 位字母、数字或下划线）");
        }
        if (!AuthConstants.PASSWORD_PATTERN.matcher(dto.getPassword()).matches()) {
            throw new BaseBusinessException("密码格式错误（需为 8~20 位可见字符）");
        }
        if (!MailConstants.EMAIL_PATTERN.matcher(mail).matches()) {
            throw new BaseBusinessException("邮箱格式不正确");
        }
        if (userService.getByUsername(username) != null) {
            throw new BaseBusinessException("用户名已存在");
        }
        if (!mailService.verifyCode(mail, code)) {
            throw new BaseBusinessException("验证码不正确或已过期");
        }

        UserDO user = new UserDO();
        user.setType(UserConstants.USER_TYPE_NORMAL);
        user.setUsername(username);
        user.setNickname(StringUtils.hasText(dto.getNickname()) ? dto.getNickname().trim() : username);
        user.setPassword(passwordEncoder.encode(dto.getPassword()));
        userMapper.insert(user);

        UserExtendDO extend = new UserExtendDO();
        extend.setUserId(user.getId());
        extend.setMail(mail);
        extend.setPhone(dto.getPhone());
        String sex = dto.getSex();
        extend.setSex("男".equals(sex) || "女".equals(sex) ? sex : "未知");
        userExtendMapper.insert(extend);

        userMapper.insertUserAndRole(user.getId(), RoleConstants.ROLE_DEFAULT_ID, LocalDateTime.now());

        Integer registeredUserId = user.getId();
        TransactionUtils.afterCommit(() -> {
            mailService.consumeCode(mail);
            cacheService.delete(UserConstants.LOGIN_USER, registeredUserId);
            cacheService.delete(UserConstants.USER_EXTEND, registeredUserId);
        });
    }

    @Override
    public void logout(String authorizationHeader) {
        JwtTokenProvider.JwtPayload payload = jwtTokenProvider.parseToken(authorizationHeader);
        if (payload == null || payload.userId() == null || !StringUtils.hasText(payload.jti())) {
            return;
        }

        Integer userId = payload.userId();
        String tokenKey = UserConstants.USER_TOKENS.key(userId);
        cacheService.zRemove(tokenKey, payload.jti());
        if (cacheService.zCard(tokenKey) == 0L) {
            cacheService.delete(tokenKey);
            cacheService.delete(UserConstants.LOGIN_USER, userId);
        }
    }

    @Override
    public LoginUser verifyToken(String rawToken) {
        JwtTokenProvider.JwtPayload payload = jwtTokenProvider.parseToken(rawToken);
        if (payload == null || payload.userId() == null || !StringUtils.hasText(payload.jti())) {
            return null;
        }

        Integer userId = payload.userId();
        Double expireAt = cacheService.zScore(UserConstants.USER_TOKENS.key(userId), payload.jti());
        if (expireAt == null || expireAt <= System.currentTimeMillis()) {
            return null;
        }

        LoginUser loginUser = cacheService.getOrLoad(
                UserConstants.LOGIN_USER.key(userId),
                LoginUser.class,
                Duration.ofSeconds(authProperties.getTokenExpireSeconds()),
                () -> {
                    UserDO user = userMapper.selectById(userId);
                    return user == null ? null : userService.buildLoginUser(user);
                }
        );

        if (loginUser == null || !Objects.equals(userId, loginUser.getUserId())) {
            return null;
        }
        return loginUser;
    }

    @Override
    public CurrentUserVO currentUserInfo() {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Integer userId = loginUser.getUserId();

        CurrentUserVO vo = new CurrentUserVO();
        vo.setUserId(userId);
        vo.setUsername(loginUser.getUsername());
        vo.setNickname(loginUser.getNickname());
        vo.setAdmin(loginUser.isAdmin());
        vo.setRoles(roleService.listByIds(loginUser.getRoleIds()));
        vo.setOrgs(userService.buildOrgsByIds(loginUser.getOrgIds()));

        UserExtendVO extend = userService.getUserExtendCached(userId);
        if (extend != null) {
            vo.setSex(extend.getSex());
            vo.setMail(extend.getMail());
            vo.setPhone(extend.getPhone());
        }

        vo.setAuthPaths(menuService.queryAllPathByAuth());
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(ChangePasswordDTO dto) {
        Integer userId = SecurityUtils.getUserId();
        UserDO user = userMapper.selectById(userId);
        if (user == null) {
            throw new BaseBusinessException("账号不存在");
        }
        if (!passwordEncoder.matches(dto.getOldPassword(), user.getPassword())) {
            throw new BaseBusinessException("原密码错误");
        }
        if (!AuthConstants.PASSWORD_PATTERN.matcher(dto.getNewPassword()).matches()) {
            throw new BaseBusinessException("新密码格式错误（需为 8~20 位可见字符）");
        }
        if (dto.getOldPassword().equals(dto.getNewPassword())) {
            throw new BaseBusinessException("新密码不能与旧密码相同");
        }

        user.setPassword(passwordEncoder.encode(dto.getNewPassword()));
        userMapper.updateById(user);

        TransactionUtils.afterCommit(() -> {
            cacheService.delete(UserConstants.LOGIN_USER, userId);
            cacheService.delete(UserConstants.USER_TOKENS, userId);
        });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateProfile(ProfileUpdateDTO dto) {
        Integer userId = SecurityUtils.getUserId();
        UserDO user = userMapper.selectById(userId);
        if (user == null) {
            throw new BaseBusinessException("账号不存在");
        }

        String oldUsername = user.getUsername();
        boolean usernameChanged = false;
        if (StringUtils.hasText(dto.getUsername())) {
            String newUsername = dto.getUsername().trim();
            if (!Objects.equals(oldUsername, newUsername)) {
                if (!AuthConstants.ACCOUNT_PATTERN.matcher(newUsername).matches()) {
                    throw new BaseBusinessException("账号不符合规范（需字母开头，4~20 位字母、数字或下划线）");
                }
                Long existsCount = userMapper.selectCount(Wrappers.<UserDO>lambdaQuery()
                        .eq(UserDO::getUsername, newUsername)
                        .ne(UserDO::getId, userId));
                if (existsCount != null && existsCount > 0) {
                    throw new BaseBusinessException("账号已存在");
                }
                user.setUsername(newUsername);
                usernameChanged = true;
            }
        }

        if (dto.getNickname() != null) {
            user.setNickname(dto.getNickname().trim());
        }
        userMapper.updateById(user);

        UserExtendDO extend = userExtendMapper.selectById(userId);
        if (extend == null) {
            extend = new UserExtendDO();
            extend.setUserId(userId);
            extend.setSex(dto.getSex());
            extend.setPhone(dto.getPhone());
            userExtendMapper.insert(extend);
        } else {
            boolean extendChanged = false;
            if (dto.getSex() != null) {
                extend.setSex(dto.getSex());
                extendChanged = true;
            }
            if (dto.getPhone() != null) {
                extend.setPhone(dto.getPhone());
                extendChanged = true;
            }
            if (extendChanged) {
                userExtendMapper.updateById(extend);
            }
        }

        boolean finalUsernameChanged = usernameChanged;
        TransactionUtils.afterCommit(() -> {
            cacheService.delete(UserConstants.LOGIN_USER, userId);
            cacheService.delete(UserConstants.USER_EXTEND, userId);
            if (finalUsernameChanged) {
                cacheService.delete(UserConstants.USER_TOKENS, userId);
            }
        });
    }

    @Override
    public void uploadAvatar(MultipartFile uploadFile) {
        fileService.uploadAvatar(uploadFile);
    }

    @Override
    public void downloadAvatar(Integer userId, HttpServletResponse response) {
        fileService.downloadAvatar(userId, response);
    }

}
