package com.cat.simple.mail.service;

/**
 * 邮件发送业务接口
 */
public interface MailService {

    /**
     * 发送邮箱验证码（带冷却防刷与缓存有效期）
     *
     * @param email 收件人邮箱
     */
    void sendCode(String email);

    /**
     * 校验邮箱验证码是否匹配（仅校验不消费，便于在业务事务提交后再消费）
     */
    boolean verifyCode(String email, String code);

    /**
     * 消费并作废已使用的邮箱验证码
     */
    void consumeCode(String email);

    /**
     * 发送通用 HTML 通知邮件
     *
     * @param email    收件人邮箱
     * @param nickname 收件人昵称
     * @param content  通知正文
     */
    void sendNotification(String email, String nickname, String content);

}
