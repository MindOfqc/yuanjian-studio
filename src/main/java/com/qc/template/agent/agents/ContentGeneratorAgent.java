package com.qc.template.agent.agents;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.qc.template.agent.context.StreamHandlerContext;
import com.qc.template.constant.PromptConstant;
import com.qc.template.annotation.AgentExecution;
import com.qc.template.model.dto.article.ArticleState;
import com.qc.template.model.enums.ArticleStyleEnum;
import com.qc.template.model.enums.SseMessageTypeEnum;
import com.qc.template.utils.GsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * 正文生成 Agent
 * 根据大纲生成文章正文内容（支持流式输出）
 *
 * @author YuanJian Studio
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ContentGeneratorAgent implements NodeAction {

    private final DashScopeChatModel chatModel;

    @Value("${article.agent.content.max-parallel-sections:3}")
    private int maxParallelSections = 3;

    public static final String INPUT_MAIN_TITLE = "mainTitle";
    public static final String INPUT_SUB_TITLE = "subTitle";
    public static final String INPUT_OUTLINE = "outline";
    public static final String INPUT_STYLE = "style";
    public static final String INPUT_REFERENCE_SUMMARY = "referenceSummary";
    public static final String OUTPUT_CONTENT = "content";

    @Override
    @AgentExecution(value = "agent3_generate_content", description = "生成文章正文")
    public Map<String, Object> apply(OverAllState state) throws Exception {
        String mainTitle = state.value(INPUT_MAIN_TITLE)
                .map(Object::toString)
                .orElseThrow(() -> new IllegalArgumentException("缺少主标题参数"));
        
        String subTitle = state.value(INPUT_SUB_TITLE)
                .map(Object::toString)
                .orElse("");
        
        @SuppressWarnings("unchecked")
        ArticleState.OutlineResult outline = state.value(INPUT_OUTLINE)
                .map(v -> {
                    if (v instanceof ArticleState.OutlineResult) {
                        return (ArticleState.OutlineResult) v;
                    }
                    return GsonUtils.fromJson(GsonUtils.toJson(v), ArticleState.OutlineResult.class);
                })
                .orElseThrow(() -> new IllegalArgumentException("缺少大纲参数"));
        
        String style = state.value(INPUT_STYLE)
                .map(Object::toString)
                .orElse(null);
        String referenceSummary = state.value(INPUT_REFERENCE_SUMMARY)
                .map(Object::toString)
                .orElse(null);
        
        log.info("ContentGeneratorAgent 开始执行: mainTitle={}", mainTitle);
        
        // 单章节沿用原有提示词；多章节并发生成，再按大纲顺序输出。
        String outlineText = GsonUtils.toJson(outline.getSections());
        String extraPrompt = referenceSection(referenceSummary) + getStylePrompt(style);
        String taskId = state.value("taskId").map(Object::toString).orElse(null);
        Consumer<String> streamHandler = StreamHandlerContext.get(taskId);
        String userDescription = state.value("userDescription").map(Object::toString).orElse("无");
        List<ArticleState.OutlineSection> sections = outline.getSections();
        Flux<String> contentStream;
        if (sections != null && sections.size() > 1 && sections.stream().allMatch(java.util.Objects::nonNull)) {
            contentStream = generateSections(mainTitle, subTitle, userDescription, outlineText, sections, extraPrompt);
        } else {
            String prompt = PromptConstant.AGENT3_CONTENT_PROMPT
                    .replace("{mainTitle}", mainTitle)
                    .replace("{subTitle}", subTitle)
                    .replace("{outline}", outlineText)
                    + extraPrompt;
            contentStream = streamText(prompt);
        }
        String content = callLlmWithStreaming(contentStream, streamHandler);
        
        log.info("ContentGeneratorAgent 执行完成: 正文长度={}", content.length());
        StreamHandlerContext.send(taskId, SseMessageTypeEnum.AGENT3_COMPLETE.getValue());
        
        return Map.of(OUTPUT_CONTENT, content);
    }

    private Flux<String> generateSections(String mainTitle, String subTitle, String userDescription, String outlineText,
                                          List<ArticleState.OutlineSection> sections, String extraPrompt) {
        List<Flux<String>> streams = IntStream.range(0, sections.size())
                .mapToObj(index -> {
                    String prompt = PromptConstant.AGENT3_SECTION_PROMPT
                            .replace("{mainTitle}", mainTitle)
                            .replace("{subTitle}", subTitle)
                            .replace("{userDescription}", userDescription)
                            .replace("{outline}", outlineText)
                            .replace("{sectionNumber}", Integer.toString(index + 1))
                            .replace("{totalSections}", Integer.toString(sections.size()))
                            .replace("{section}", GsonUtils.toJson(sections.get(index)))
                            + extraPrompt;
                    Flux<String> section = streamText(prompt)
                            .switchIfEmpty(Flux.error(new IllegalStateException("章节 " + (index + 1) + " 生成内容为空")))
                            .subscribeOn(Schedulers.boundedElastic());
                    return index == 0 ? section : Flux.concat(Flux.just("\n\n"), section);
                })
                .toList();
        // mergeSequential 同时订阅多个章节，缓冲后续章节，确保流式内容和最终正文顺序一致。
        int concurrency = Math.max(1, Math.min(maxParallelSections, 8));
        return Flux.mergeSequential(streams, concurrency, 32);
    }

    private Flux<String> streamText(String prompt) {
        return Flux.defer(() -> chatModel.stream(new Prompt(new UserMessage(prompt))))
                .<String>handle((response, sink) -> {
                    String chunk = response.getResult().getOutput().getText();
                    if (chunk != null && !chunk.isEmpty()) {
                        sink.next(chunk);
                    }
                });
    }

    private String referenceSection(String referenceSummary) {
        if (referenceSummary == null || referenceSummary.isBlank()) {
            return "";
        }
        return PromptConstant.REFERENCE_SUMMARY_SECTION.replace("{referenceSummary}", referenceSummary);
    }

    /**
     * 调用 LLM（流式输出）
     */
    private String callLlmWithStreaming(Flux<String> streamResponse, Consumer<String> streamHandler) {
        StringBuilder contentBuilder = new StringBuilder();

        streamResponse
                .doOnNext(chunk -> {
                    contentBuilder.append(chunk);
                    if (streamHandler != null) {
                        streamHandler.accept(SseMessageTypeEnum.AGENT3_STREAMING.getStreamingPrefix() + chunk);
                    }
                })
                .doOnError(error -> log.error("ContentGeneratorAgent 流式调用失败", error))
                .blockLast();
        
        return contentBuilder.toString();
    }

    /**
     * 根据风格获取对应的 Prompt 附加内容
     */
    private String getStylePrompt(String style) {
        if (style == null || style.isEmpty()) {
            return "";
        }
        
        ArticleStyleEnum styleEnum = ArticleStyleEnum.getEnumByValue(style);
        if (styleEnum == null) {
            return "";
        }
        
        return switch (styleEnum) {
            case TECH -> PromptConstant.STYLE_TECH_PROMPT;
            case EMOTIONAL -> PromptConstant.STYLE_EMOTIONAL_PROMPT;
            case EDUCATIONAL -> PromptConstant.STYLE_EDUCATIONAL_PROMPT;
            case HUMOROUS -> PromptConstant.STYLE_HUMOROUS_PROMPT;
        };
    }
}
