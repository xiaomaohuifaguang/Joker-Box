package com.cat.simple.mail.service.impl;

import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.mail.config.MailProperties;
import com.cat.simple.mail.constant.MailConstants;
import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.service.MailInfoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import freemarker.cache.StringTemplateLoader;
import freemarker.template.Configuration;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.servlet.view.freemarker.FreeMarkerConfigurer;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * MailServiceImpl L1 纯单元测试：覆盖 60s 防刷冷却、邮箱校验、模板渲染异步发信与验证码校验消费。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MailServiceImpl 邮件服务单元测试")
class MailServiceImplTest {

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;
    @Mock
    private JavaMailSender mailSender;
    @Mock
    private FreeMarkerConfigurer freeMarkerConfigurer;
    @Mock
    private CacheService cacheService;
    @Mock
    private MailInfoService mailInfoService;

    private MailProperties mailProperties;
    private MailServiceImpl mailService;

    @BeforeEach
    void setUp() {
        mailProperties = new MailProperties();
        mailService = new MailServiceImpl(
                mailSenderProvider,
                freeMarkerConfigurer,
                cacheService,
                mailInfoService,
                mailProperties,
                new ObjectMapper(),
                Runnable::run,
                "noreply@example.com"
        );
    }

    @Test
    @DisplayName("同邮箱处于冷却期内时应拒绝发送验证码")
    void sendCodeShouldRejectDuringCooldown() {
        String cooldownKey = MailConstants.MAIL_CODE_COOLDOWN.key("alice@example.com");
        when(cacheService.hasKey(cooldownKey)).thenReturn(true);

        assertThatThrownBy(() -> mailService.sendCode("  Alice@Example.com "))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("验证码发送过于频繁，请稍后再试");

        verifyNoInteractions(mailSenderProvider, mailInfoService);
    }

    @Test
    @DisplayName("非法邮箱或未配置 JavaMailSender 时应抛出明确业务异常")
    void sendCodeShouldValidateEmailAndMailSenderAvailability() {
        assertThatThrownBy(() -> mailService.sendCode("  "))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("邮箱不能为空");

        assertThatThrownBy(() -> mailService.sendCode("not-an-email"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("邮箱格式不正确");

        when(cacheService.hasKey(MailConstants.MAIL_CODE_COOLDOWN.key("alice@example.com"))).thenReturn(false);
        when(mailSenderProvider.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> mailService.sendCode("alice@example.com"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("邮件服务未配置，请联系管理员");
    }

    @Test
    @DisplayName("发送验证码应渲染模板、异步发信落库，并写入验证码缓存与 60s 冷却锁")
    void sendCodeShouldRenderSendPersistAndCacheCodeWithCooldown() {
        // given: 使用内存 FreeMarker 模板避免依赖磁盘
        StringTemplateLoader loader = new StringTemplateLoader();
        loader.putTemplate("mail/code.ftl", "验证码：${code} (${nowYear})");
        Configuration fmConfig = new Configuration(Configuration.DEFAULT_INCOMPATIBLE_IMPROVEMENTS);
        fmConfig.setTemplateLoader(loader);

        when(cacheService.hasKey(MailConstants.MAIL_CODE_COOLDOWN.key("alice@example.com"))).thenReturn(false);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        when(freeMarkerConfigurer.getConfiguration()).thenReturn(fmConfig);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        // when
        mailService.sendCode("  Alice@Example.com ");

        // then
        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(cacheService).set(
                eq(MailConstants.MAIL_CODE.key("alice@example.com")),
                codeCaptor.capture(),
                eq(Duration.ofSeconds(mailProperties.getCodeExpireSeconds()))
        );
        String code = codeCaptor.getValue();
        assertThat(code).matches("^\\d{6}$");

        verify(cacheService).set(
                MailConstants.MAIL_CODE_COOLDOWN.key("alice@example.com"),
                "1",
                Duration.ofSeconds(mailProperties.getCodeCooldownSeconds())
        );
        verify(mailSender).send(any(MimeMessage.class));

        ArgumentCaptor<MailInfoDO> mailInfoCaptor = ArgumentCaptor.forClass(MailInfoDO.class);
        verify(mailInfoService).save(mailInfoCaptor.capture());
        assertThat(mailInfoCaptor.getValue().getToMail()).isEqualTo("alice@example.com");
        assertThat(mailInfoCaptor.getValue().getContent()).contains(code);
    }

    @Test
    @DisplayName("验证码校验与消费应规范化邮箱大小写与空白并安全处理空入参")
    void verifyAndConsumeCodeShouldNormalizeEmailAndHandleBlankInputs() {
        assertThat(mailService.verifyCode("", "123456")).isFalse();
        assertThat(mailService.verifyCode("alice@example.com", "  ")).isFalse();

        when(cacheService.get(MailConstants.MAIL_CODE, String.class, "alice@example.com")).thenReturn("654321");
        assertThat(mailService.verifyCode(" Alice@Example.com ", " 654321 ")).isTrue();
        assertThat(mailService.verifyCode("alice@example.com", "000000")).isFalse();

        mailService.consumeCode("  Alice@Example.com ");
        verify(cacheService).delete(MailConstants.MAIL_CODE, "alice@example.com");
    }

    @Test
    @DisplayName("发送通知邮件应渲染 notification.ftl、默认空昵称为用户并异步投递落库")
    void sendNotificationShouldRenderAndSendAsync() {
        StringTemplateLoader loader = new StringTemplateLoader();
        loader.putTemplate("mail/notification.ftl", "Hi ${nickname}: ${content}");
        Configuration fmConfig = new Configuration(Configuration.DEFAULT_INCOMPATIBLE_IMPROVEMENTS);
        fmConfig.setTemplateLoader(loader);

        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        when(freeMarkerConfigurer.getConfiguration()).thenReturn(fmConfig);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        mailService.sendNotification("Alice@Example.com", "", "系统通知内容");

        verify(mailSender).send(any(MimeMessage.class));
        ArgumentCaptor<MailInfoDO> captor = ArgumentCaptor.forClass(MailInfoDO.class);
        verify(mailInfoService).save(captor.capture());
        assertThat(captor.getValue().getContent()).isEqualTo("Hi 用户: 系统通知内容");
    }

}
