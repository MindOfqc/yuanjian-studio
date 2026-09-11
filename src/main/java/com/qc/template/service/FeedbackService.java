package com.qc.template.service;

import com.qc.template.model.entity.User;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 用户反馈建议服务
 */
public interface FeedbackService {

    /**
     * 发送用户反馈到指定邮箱
     *
     * @param currentUser 当前登录用户
     * @param content     反馈内容
     * @param images      反馈截图（可为空）
     */
    void sendFeedback(User currentUser, String content, List<MultipartFile> images);
}
