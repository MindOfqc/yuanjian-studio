package com.qc.template.agent;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.qc.template.agent.agents.ContentGeneratorAgent;
import com.qc.template.agent.agents.ContentMergerAgent;
import com.qc.template.agent.agents.ContentReviewerAgent;
import com.qc.template.agent.agents.ImageAnalyzerAgent;
import com.qc.template.agent.agents.OutlineGeneratorAgent;
import com.qc.template.agent.agents.TitleGeneratorAgent;
import com.qc.template.agent.config.AgentConfig;
import com.qc.template.agent.parallel.ParallelImageGenerator;
import com.qc.template.agent.tools.ImageGenerationTool;
import com.qc.template.model.dto.article.ArticleState;
import com.qc.template.service.impl.ArticleAgentServiceImpl;
import com.qc.template.utils.GsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ArticleAgentRecoveryTest {

    private static final String PASSING_SECTION = "## 保留原节\n\n示例：\n\n```markdown\n## 代码中的标题\n```\n\n";
    private static final String DRAFT = PASSING_SECTION + "## 需要修改\n\n未经证实的结论。";
    private static final String REVIEW = """
            {"sections":[{"id":1,"score":85,"replacement":""},
                         {"id":2,"score":68,"replacement":"改写后的正文。"}]}
            """;
    private static final String IMAGE_PLAN = "{\"imageRequirements\":[]}";

    private final DashScopeChatModel chat = mock(DashScopeChatModel.class);
    private final AgentModel model = new AgentModel(chat);
    private final ContentReviewerAgent reviewer = new ContentReviewerAgent(model);
    private final ImageAnalyzerAgent imageAnalyzer = new ImageAnalyzerAgent(model);

    @Test
    void regeneratesMalformedTitlesAndResetsThePartialStream() {
        String first = "[{\"mainTitle\":";
        String valid = """
                [{"mainTitle":"原理","subTitle":"从机制入门"},
                 {"mainTitle":"步骤","subTitle":"动手练习"},
                 {"mainTitle":"案例","subTitle":"拆解一个例子"}]
                """;
        when(chat.stream(any(Prompt.class))).thenReturn(Flux.just(response(first)), Flux.just(response(valid)));
        List<String> events = new ArrayList<>();

        var titles = model.titles("标题提示词", events::add);

        assertEquals(3, titles.size());
        assertEquals(List.of("AGENT1_STREAMING:" + first, "AGENT_RETRY:AGENT1_STREAMING", "AGENT1_STREAMING:" + valid), events);
        verify(chat).stream(argThat((Prompt prompt) -> prompt.getInstructions().getFirst().getText().contains("上一次输出不符合格式")));
    }

    @Test
    void retriesInvalidImagePlansAndAcceptsWrappedJsonWithoutReplacingTheDraft() {
        when(chat.call(any(Prompt.class))).thenReturn(response("{}"), response("{\"imageRequirements\":[null]}"),
                response("```json\n" + GsonUtils.toJson(IMAGE_PLAN) + "\n```"));

        var plan = imageAnalyzer.analyze("标题", DRAFT, List.of("PEXELS"), null);

        assertTrue(plan.getImageRequirements().isEmpty());
        assertEquals(DRAFT, plan.getContentWithPlaceholders());
        verify(chat, times(3)).call(any(Prompt.class));
    }

    @Test
    void usesOnlyAllowedImageMethodsAndKeepsTheDraftWhenPlanningExhaustsRetries() {
        when(chat.call(any(Prompt.class))).thenReturn(response("""
                {"imageRequirements":[{"position":1,"imageSource":"NANO_BANANA"}]}
                """));

        var plan = imageAnalyzer.analyze("标题", DRAFT, List.of("ICONIFY"), null);

        assertEquals(DRAFT, plan.getContentWithPlaceholders());
        assertTrue(plan.getImageRequirements().isEmpty());
        verify(chat, times(3)).call(argThat((Prompt prompt) -> {
            String text = prompt.getContents();
            return text.contains("\"imageSource\": \"ICONIFY\"") && !text.contains("NANO_BANANA");
        }));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void bothWorkflowsAnalyzeTheReviewedDraftInOrder(boolean graphEnabled) {
        when(chat.stream(any(Prompt.class))).thenReturn(Flux.concat(
                        Flux.just(response("本次尝试中断")), Flux.error(new IllegalStateException("模型连接中断"))),
                Flux.just(response(DRAFT)));
        when(chat.call(any(Prompt.class))).thenReturn(response(REVIEW), response(IMAGE_PLAN));
        ArticleState state = articleState();
        List<String> events = new ArrayList<>();

        if (graphEnabled) {
            ArticleAgentOrchestrator flow = new ArticleAgentOrchestrator(new AgentConfig(), new TitleGeneratorAgent(model),
                    new OutlineGeneratorAgent(model), new ContentGeneratorAgent(model), reviewer, imageAnalyzer,
                    new ParallelImageGenerator(mock(ImageGenerationTool.class)), new ContentMergerAgent());
            flow.executePhase3_GenerateContent(state, events::add);
        } else {
            new ArticleAgentServiceImpl(model, reviewer, imageAnalyzer, null)
                    .executePhase3_GenerateContent(state, events::add);
        }

        assertEquals(PASSING_SECTION + "## 需要修改\n\n改写后的正文。", state.getFullContent());
        assertTrue(events.contains("AGENT_RETRY:AGENT3_STREAMING"));
        int reviewCompleted = 0;
        while (reviewCompleted < events.size() && !events.get(reviewCompleted).startsWith("REVIEW_COMPLETE:")) {
            reviewCompleted++;
        }
        assertTrue(reviewCompleted > events.indexOf("REVIEW_START"));
        assertTrue(events.indexOf("AGENT4_START") > reviewCompleted);
        verify(chat).call(argThat((Prompt prompt) -> {
            String text = prompt.getInstructions().getFirst().getText();
            return text.contains("改写后的正文。") && text.contains("配图需求 JSON") && !text.contains("未经证实的结论");
        }));
    }

    @Test
    void keepsTheDraftAfterThreeInvalidReviews() {
        when(chat.call(any(Prompt.class))).thenReturn(response("{\"sections\":[]}"));
        ArticleState state = articleState();
        state.setContent(DRAFT);
        List<String> events = new ArrayList<>();

        reviewer.review(state, events::add);

        assertEquals(DRAFT, state.getContent());
        assertEquals(List.of("REVIEW_START", "REVIEW_SKIPPED"), events);
        verify(chat, times(3)).call(any(Prompt.class));
    }

    private static ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    private static ArticleState articleState() {
        ArticleState state = new ArticleState();
        state.setTaskId("article-recovery-test");
        ArticleState.TitleResult title = new ArticleState.TitleResult();
        title.setMainTitle("测试标题");
        title.setSubTitle("测试副标题");
        state.setTitle(title);
        ArticleState.OutlineResult outline = new ArticleState.OutlineResult();
        outline.setSections(List.of());
        state.setOutline(outline);
        return state;
    }
}
