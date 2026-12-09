package com.cat.simple.mail.service.impl;

import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.config.ThreadPoolConfig;
import com.cat.simple.mail.config.MailProperties;
import com.cat.simple.mail.constant.MailConstants;
import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.service.MailInfoService;
import com.cat.simple.mail.service.MailService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import freemarker.template.Template;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.view.freemarker.FreeMarkerConfigurer;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * 邮件发送业务实现（FreeMarker 模板渲染 + 有界线程池异步投递 + 落库审计）
 */
@Slf4j
@Service
public class MailServiceImpl implements MailService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String CODE_DIGITS = "0123456789";

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final FreeMarkerConfigurer freeMarkerConfigurer;
    private final CacheService cacheService;
    private final MailInfoService mailInfoService;
    private final MailProperties mailProperties;
    private final ObjectMapper objectMapper;
    private final Executor mailTaskExecutor;
    private final String mailUsername;

    public MailServiceImpl(ObjectProvider<JavaMailSender> mailSenderProvider,
                           FreeMarkerConfigurer freeMarkerConfigurer,
                           CacheService cacheService,
                           MailInfoService mailInfoService,
                           MailProperties mailProperties,
                           ObjectMapper objectMapper,
                           @Qualifier(ThreadPoolConfig.MAIL_EXECUTOR) Executor mailTaskExecutor,
                           @Value("${spring.mail.username:}") String mailUsername) {
        this.mailSenderProvider = mailSenderProvider;
        this.freeMarkerConfigurer = freeMarkerConfigurer;
        this.cacheService = cacheService;
        this.mailInfoService = mailInfoService;
        this.mailProperties = mailProperties;
        this.objectMapper = objectMapper;
        this.mailTaskExecutor = mailTaskExecutor;
        this.mailUsername = mailUsername;
    }

    @Override
    public void sendCode(String email) {
        String normalizedEmail = validateAndNormalizeEmail(email);

        String cooldownKey = MailConstants.MAIL_CODE_COOLDOWN.key(normalizedEmail);
        if (cacheService.hasKey(cooldownKey)) {
            throw new BaseBusinessException("验证码发送过于频繁，请稍后再试");
        }

        String code = generateNumericCode(Math.max(4, mailProperties.getCodeLength()));
        Map<String, Object> variables = new HashMap<>();
        variables.put("code", code);

        sendTemplateMailAsync("code.ftl", variables, normalizedEmail, "验证码");

        cacheService.set(
                MailConstants.MAIL_CODE.key(normalizedEmail),
                code,
                Duration.ofSeconds(mailProperties.getCodeExpireSeconds())
        );
        if (mailProperties.getCodeCooldownSeconds() > 0) {
            cacheService.set(
                    cooldownKey,
                    "1",
                    Duration.ofSeconds(mailProperties.getCodeCooldownSeconds())
            );
        }
    }

    @Override
    public boolean verifyCode(String email, String code) {
        if (!StringUtils.hasText(email) || !StringUtils.hasText(code)) {
            return false;
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String cachedCode = cacheService.get(MailConstants.MAIL_CODE, String.class, normalizedEmail);
        return StringUtils.hasText(cachedCode) && cachedCode.equalsIgnoreCase(code.trim());
    }

    @Override
    public void consumeCode(String email) {
        if (!StringUtils.hasText(email)) {
            return;
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        cacheService.delete(MailConstants.MAIL_CODE, normalizedEmail);
    }

    @Override
    public void sendNotification(String email, String nickname, String content) {
        String normalizedEmail = validateAndNormalizeEmail(email);
        Map<String, Object> variables = new HashMap<>();
        variables.put("nickname", StringUtils.hasText(nickname) ? nickname : "用户");
        variables.put("content", content == null ? "" : content);

        sendTemplateMailAsync("notification.ftl", variables, normalizedEmail, "通知");
    }

    private void sendTemplateMailAsync(String templateName,
                                       Map<String, Object> variables,
                                       String to,
                                       String subject) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || !StringUtils.hasText(mailUsername)) {
            throw new BaseBusinessException("邮件服务未配置，请联系管理员");
        }

        variables.put("nowYear", LocalDate.now().getYear());
        String htmlText;
        MimeMessage message;
        String variableJson;
        try {
            Template template = freeMarkerConfigurer.getConfiguration().getTemplate("mail/" + templateName);
            htmlText = FreeMarkerTemplateUtils.processTemplateIntoString(template, variables);
            variableJson = serializeVariables(variables);

            message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(mailUsername, mailProperties.getFromName(), StandardCharsets.UTF_8.name()));
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlText, true);
        } catch (Exception e) {
            log.error("构建邮件失败 [template={}, to={}, subject={}]", templateName, to, subject, e);
            throw new BaseBusinessException("邮件发送失败，请稍后重试");
        }

        mailTaskExecutor.execute(() -> {
            try {
                mailSender.send(message);

                MailInfoDO mailInfo = new MailInfoDO();
                mailInfo.setToMail(to);
                mailInfo.setSubject(subject);
                mailInfo.setContent(htmlText);
                mailInfo.setVariable(variableJson);
                mailInfo.setSendTime(LocalDateTime.now());
                mailInfoService.save(mailInfo);
            } catch (Exception e) {
                log.error("异步发送邮件或落库失败 [template={}, to={}, subject={}]", templateName, to, subject, e);
            }
        });
    }

    private String validateAndNormalizeEmail(String email) {
        if (!StringUtils.hasText(email)) {
            throw new BaseBusinessException("邮箱不能为空");
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (!MailConstants.EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new BaseBusinessException("邮箱格式不正确");
        }
        return normalized;
    }

    private String generateNumericCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_DIGITS.charAt(SECURE_RANDOM.nextInt(CODE_DIGITS.length())));
        }
        return sb.toString();
    }

    private String serializeVariables(Map<String, Object> variables) {
        try {
            return objectMapper.writeValueAsString(variables);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

}
