package com.cat.simple.auth.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.auth.model.dto.ChangePasswordDTO;
import com.cat.simple.auth.model.dto.LoginDTO;
import com.cat.simple.auth.model.dto.ProfileUpdateDTO;
import com.cat.simple.auth.model.dto.RegisterDTO;
import com.cat.simple.auth.model.dto.TokenVerifyDTO;
import com.cat.simple.auth.model.vo.CurrentUserVO;
import com.cat.simple.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 认证鉴权接口
 */
@Tag(name = "认证鉴权")
@Validated
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "账号密码登录（获取 Token）")
    @PostMapping("/getToken")
    public HttpResult<String> getToken(@Valid @RequestBody LoginDTO dto) {
        return HttpResult.back(authService.login(dto));
    }

    @Operation(summary = "发送邮箱验证码")
    @PostMapping("/mailCode")
    public HttpResult<Void> mailCode(
            @Parameter(description = "收件人邮箱", required = true)
            @NotBlank(message = "邮箱不能为空") @RequestParam String mail) {
        authService.sendMailCode(mail);
        return HttpResult.back();
    }

    @Operation(summary = "账号注册")
    @PostMapping("/register")
    public HttpResult<Void> register(@Valid @RequestBody RegisterDTO dto) {
        authService.register(dto);
        return HttpResult.back();
    }

    @Operation(summary = "退出登录")
    @PostMapping("/logout")
    public HttpResult<Void> logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        authService.logout(authorization);
        return HttpResult.back();
    }

    @Operation(summary = "校验令牌并获取登录用户")
    @PostMapping("/getLoginUserByToken")
    public HttpResult<LoginUser> getLoginUserByToken(@Valid @RequestBody TokenVerifyDTO dto) {
        LoginUser loginUser = authService.verifyToken(dto.getToken());
        if (loginUser == null) {
            return HttpResult.back(HttpResultStatus.UNAUTHORIZED, null, "令牌无效或已过期");
        }
        return HttpResult.back(loginUser);
    }

    @Operation(summary = "获取当前登录用户信息")
    @GetMapping("/userInfo")
    public HttpResult<CurrentUserVO> userInfo() {
        return HttpResult.back(authService.currentUserInfo());
    }

    @Operation(summary = "修改当前用户密码")
    @PostMapping("/changePassword")
    public HttpResult<Void> changePassword(@Valid @RequestBody ChangePasswordDTO dto) {
        authService.changePassword(dto);
        return HttpResult.back();
    }

    @Operation(summary = "更新当前用户个人资料")
    @PostMapping("/updateUserInfo")
    public HttpResult<Void> updateUserInfo(@Valid @RequestBody ProfileUpdateDTO dto) {
        authService.updateProfile(dto);
        return HttpResult.back();
    }

    @Operation(summary = "上传当前用户头像")
    @PostMapping(value = "/avatarUpload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public HttpResult<Void> avatarUpload(
            @Parameter(description = "头像图片文件", required = true)
            @RequestPart("uploadFile") MultipartFile uploadFile) {
        authService.uploadAvatar(uploadFile);
        return HttpResult.back();
    }

    @Operation(summary = "获取用户头像")
    @GetMapping("/avatar")
    public void avatar(
            @Parameter(description = "用户 ID", required = true)
            @RequestParam Integer userId,
            HttpServletResponse response) {
        authService.downloadAvatar(userId, response);
    }

}
