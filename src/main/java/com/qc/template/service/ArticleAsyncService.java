package com.qc.template.service;

/**
 * 文章异步任务服务
 *
 * 支持两种执行模式：
 * 1. 多智能体编排模式（通过 article.agent.orchestrator.enabled=true 启用）
 * 2. 原有模式（默认或 article.agent.orchestrator.enabled=false）
 *
 * @author <a href="https://codefather.cn">编程导航学习圈</a>
 */
public interface ArticleAsyncService {

    /**
     * 阶段1：异步生成标题方案
     *
     * @param taskId 任务ID
     * @param topic  选题
     * @param style  文章风格（可为空）
     * @param referenceSummary 上传文档生成的参考摘要（可为空）
     */
    void executePhase1(String taskId, String topic, String style, String referenceSummary);

    /**
     * 阶段2：异步生成大纲（用户确认标题后调用）
     *
     * @param taskId 任务ID
     */
    void executePhase2(String taskId);

    /**
     * 阶段3：异步生成正文+配图（用户确认大纲后调用）
     *
     * @param taskId 任务ID
     */
    void executePhase3(String taskId);
}
