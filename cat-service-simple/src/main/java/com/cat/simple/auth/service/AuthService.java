package com.cat.simple.auth.service;

import com.cat.common.security.model.LoginUser;
import com.cat.simple.auth.model.dto.ChangePasswordDTO;
import com.cat.simple.auth.model.dto.LoginDTO;
import com.cat.simple.auth.model.dto.ProfileUpdateDTO;
import com.cat.simple.auth.model.dto.RegisterDTO;
import com.cat.simple.auth.model.vo.CurrentUserVO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

/**
 * 认证鉴权核心服务接口
 */
public interface AuthService {

    /**
     * 账号密码登录并签发 JWT
     */
    String login(LoginDTO dto);

    /**
     * 发送注册邮箱验证码
     */
    void sendMailCode(String mail);

    /**
     * 账号注册（校验邮箱验证码并绑定默认角色）
     */
    void register(RegisterDTO dto);

    /**
     * 退出当前设备登录态
     */
    void logout(String authorizationHeader);

    /**
     * 校验令牌并返回当前登录用户（无效或已失效时返回 null）
     */
    LoginUser verifyToken(String token);

    /**
     * 获取当前登录用户完整信息（角色、机构、扩展信息、菜单路由权限）
     */
    CurrentUserVO currentUserInfo();

    /**
     * 修改当前用户密码（成功后使全部已签发令牌失效）
     */
    void changePassword(ChangePasswordDTO dto);

    /**
     * 更新当前用户个人资料
     */
    void updateProfile(ProfileUpdateDTO dto);

    /**
     * 上传当前用户头像
     */
    void uploadAvatar(MultipartFile uploadFile);

    /**
     * 下载指定用户头像
     */
    void downloadAvatar(Integer userId, HttpServletResponse response);

}
