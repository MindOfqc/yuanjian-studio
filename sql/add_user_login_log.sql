CREATE TABLE IF NOT EXISTS user_login_log (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    userId     BIGINT NOT NULL,
    loginTime  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    ipAddress  VARCHAR(45) NOT NULL,
    userAgent  VARCHAR(512) NULL,
    INDEX idx_user_login_time (userId, loginTime)
) COMMENT '用户成功登录记录' COLLATE = utf8mb4_unicode_ci;
