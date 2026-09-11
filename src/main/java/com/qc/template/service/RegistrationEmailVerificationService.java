package com.qc.template.service;

/**
 * 注册邮箱验证码服务
 */
public interface RegistrationEmailVerificationService {

    /**
     * 发送注册验证码到指定 QQ 邮箱
     *
     * @param email 用户邮箱
     */
    void sendVerificationCode(String email);

    /**
     * 校验并消费验证码（一次性）
     *
     * @param email 用户邮箱
     * @param code  验证码
     */
    void verifyAndConsume(String email, String code);
}
