# 数据库初始化（基础表结构）
# 与实体类 User / Article / AgentLog / PaymentRecord 对齐，可直接执行建库建表

SET NAMES utf8mb4;
SET CHARACTER SET utf8mb4;

create database if not exists ai_passage_creator CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
use ai_passage_creator;

create table if not exists user
(
    id           bigint auto_increment comment 'id' primary key,
    userAccount  varchar(256)                           not null comment '账号',
    userPassword varchar(512)                           not null comment '密码',
    userName     varchar(256)                           null comment '用户昵称',
    userAvatar   varchar(1024)                          null comment '用户头像',
    userProfile  varchar(512)                           null comment '用户简介',
    userEmail    varchar(128)                           null comment 'QQ 邮箱',
    userPhone    varchar(32)                            null comment '联系电话',
    userBlog     varchar(255)                           null comment '个人博客',
    userGithub   varchar(255)                           null comment 'GitHub 地址',
    userRole     varchar(256) default 'user'            not null comment '用户角色：user/vip/admin',
    quota        int          default 0                 null comment '剩余配额',
    vipTime      datetime                               null comment '成为会员时间',
    editTime     datetime     default CURRENT_TIMESTAMP not null comment '编辑时间',
    createTime   datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete     tinyint      default 0                 not null comment '是否删除',
    UNIQUE KEY uk_userAccount (userAccount),
    INDEX idx_userName (userName)
) comment '用户' collate = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS user_login_log (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    userId     BIGINT NOT NULL,
    loginTime  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    ipAddress  VARCHAR(45) NOT NULL,
    userAgent  VARCHAR(512) NULL,
    INDEX idx_user_login_time (userId, loginTime)
) COMMENT '用户成功登录记录' COLLATE = utf8mb4_unicode_ci;

create table if not exists article
(
    id                  bigint auto_increment comment 'id' primary key,
    taskId              varchar(64)                          not null comment '任务ID',
    userId              bigint                               not null comment '用户ID',
    topic               varchar(500)                         not null comment '选题',
    userDescription     text                                 null comment '用户补充描述',
    referenceSummary    text                                 null comment '参考文档摘要',
    enabledImageMethods text                                 null comment '允许的配图方式 JSON',
    style               varchar(32)                          null comment '文章风格',
    mainTitle           varchar(200)                         null comment '主标题',
    subTitle            varchar(300)                         null comment '副标题',
    titleOptions        text                                 null comment '标题方案 JSON',
    outline             mediumtext                           null comment '大纲 JSON',
    content             mediumtext                           null comment '正文 Markdown',
    fullContent         mediumtext                           null comment '完整图文 Markdown',
    coverImage          varchar(512)                         null comment '封面图片 URL',
    images              mediumtext                           null comment '配图列表 JSON',
    status              varchar(20) default 'PENDING'        not null comment '状态',
    phase               varchar(50)                          null comment '当前阶段',
    errorMessage        text                                 null comment '错误信息',
    createTime          datetime    default CURRENT_TIMESTAMP not null comment '创建时间',
    completedTime       datetime                             null comment '完成时间',
    updateTime          datetime    default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete            tinyint     default 0                not null comment '是否删除',
    UNIQUE KEY uk_taskId (taskId),
    INDEX idx_userId (userId),
    INDEX idx_status (status),
    INDEX idx_createTime (createTime),
    INDEX idx_userId_status (userId, status)
) comment '文章表' collate = utf8mb4_unicode_ci;

create table if not exists agent_log
(
    id           bigint auto_increment comment 'id' primary key,
    taskId       varchar(64)                          not null comment '任务ID',
    agentName    varchar(50)                          not null comment '智能体名称',
    startTime    datetime                             not null comment '开始时间',
    endTime      datetime                             null comment '结束时间',
    durationMs   int                                  null comment '耗时（毫秒）',
    status       varchar(20)                          not null comment '状态',
    errorMessage text                                 null comment '错误信息',
    prompt       mediumtext                           null comment 'Prompt',
    inputData    mediumtext                           null comment '输入 JSON',
    outputData   mediumtext                           null comment '输出 JSON',
    createTime   datetime    default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime    default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete     tinyint     default 0                not null comment '是否删除',
    INDEX idx_taskId (taskId),
    INDEX idx_agentName (agentName),
    INDEX idx_status (status),
    INDEX idx_createTime (createTime)
) comment '智能体执行日志表' collate = utf8mb4_unicode_ci;

create table if not exists payment_record
(
    id                    bigint auto_increment comment 'id' primary key,
    userId                bigint                                 not null comment '用户ID',
    stripeSessionId       varchar(255)                           null comment 'Stripe Session ID',
    stripePaymentIntentId varchar(255)                           null comment 'Stripe PaymentIntent ID',
    amount                decimal(10, 2)                         null comment '金额',
    currency              varchar(16) default 'usd'              null comment '货币',
    status                varchar(32)                            null comment '状态',
    productType           varchar(64)                            null comment '产品类型',
    description           varchar(512)                           null comment '描述',
    refundTime            datetime                               null comment '退款时间',
    refundReason          varchar(512)                           null comment '退款原因',
    createTime            datetime    default CURRENT_TIMESTAMP  not null comment '创建时间',
    updateTime            datetime    default CURRENT_TIMESTAMP  not null on update CURRENT_TIMESTAMP comment '更新时间',
    INDEX idx_userId (userId),
    INDEX idx_status (status)
) comment '支付记录' collate = utf8mb4_unicode_ci;
