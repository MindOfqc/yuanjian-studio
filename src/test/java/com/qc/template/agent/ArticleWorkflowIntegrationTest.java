package com.qc.template.agent;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.qc.template.agent.agents.*;
import com.qc.template.agent.config.AgentConfig;
import com.qc.template.agent.context.StreamHandlerContext;
import com.qc.template.agent.parallel.ParallelImageGenerator;
import com.qc.template.agent.tools.ImageGenerationTool;
import com.qc.template.model.dto.article.ArticleState;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ArticleWorkflowIntegrationTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void generatesReviewsPlansAndMergesWithTheActualGraph(int imageCount) {
        DashScopeChatModel chat = mock(DashScopeChatModel.class);
        ImageGenerationTool tool = mock(ImageGenerationTool.class);
        CountDownLatch concurrent = new CountDownLatch(2);
        when(chat.stream(any(Prompt.class))).thenAnswer(invocation -> {
            String prompt = invocation.<Prompt>getArgument(0).getContents();
            int index = prompt.contains("第 1 / 3") ? 1 : prompt.contains("第 2 / 3") ? 2 : 3;
            return Flux.defer(() -> {
                concurrent.countDown();
                try {
                    if (!concurrent.await(3, TimeUnit.SECONDS)) return Flux.error(new IllegalStateException("章节未并发"));
                    if (index == 1) Thread.sleep(80);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return Flux.error(e);
                }
                return Flux.just(response("## 章节" + index + "\n\n正文" + index + "。"));
            });
        });
        String review = """
                {"sections":[{"id":1,"score":90,"replacement":""},
                {"id":2,"score":70,"replacement":"第二章修订后的正文。"},
                {"id":3,"score":90,"replacement":""}]}
                """;
        String plan = switch (imageCount) {
            case 0 -> "{\"imageRequirements\":[]}";
            case 1 -> """
                    {"imageRequirements":[{"position":2,"type":"section","sectionTitle":"章节2",
                    "imageSource":"PEXELS","keywords":"chapter 2","placeholderId":"{{IMAGE_PLACEHOLDER_1}}"}]}
                    """;
            default -> """
                    {"imageRequirements":[
                    {"position":1,"type":"cover","imageSource":"PEXELS","keywords":"cover"},
                    {"position":2,"type":"section","sectionTitle":"章节2","imageSource":"PEXELS",
                     "keywords":"chapter 2","placeholderId":"{{IMAGE_PLACEHOLDER_1}}"},
                    {"position":3,"type":"section","sectionTitle":"章节3","imageSource":"PEXELS",
                     "keywords":"chapter 3","placeholderId":"{{IMAGE_PLACEHOLDER_2}}"}]}
                    """;
        };
        when(chat.call(any(Prompt.class))).thenReturn(response(review), response(plan));
        when(tool.generateImageDirect(any(), any(), any(), any(), any(), any(), any())).thenAnswer(invocation -> {
            int position = invocation.getArgument(3);
            ImageGenerationTool.ImageGenerationResult image = new ImageGenerationTool.ImageGenerationResult();
            image.setPosition(position);
            image.setMethod("PEXELS");
            image.setSectionTitle(invocation.getArgument(5));
            image.setPlaceholderId(invocation.getArgument(6));
            image.setSuccess(position != 3);
            if (position == 3) image.setError("模拟配图失败");
            else image.setUrl("https://example.com/image-" + position + ".png");
            return image;
        });
        AgentModel model = new AgentModel(chat);
        ArticleAgentOrchestrator flow = new ArticleAgentOrchestrator(new AgentConfig(), new TitleGeneratorAgent(model),
                new OutlineGeneratorAgent(model), new ContentGeneratorAgent(model), new ContentReviewerAgent(model),
                new ImageAnalyzerAgent(model), new ParallelImageGenerator(tool), new ContentMergerAgent());
        ArticleState state = article(imageCount);
        List<String> events = Collections.synchronizedList(new ArrayList<>());

        flow.executePhase3_GenerateContent(state, events::add);

        String merged = state.getFullContent();
        assertTrue(merged.indexOf("## 章节1") < merged.indexOf("## 章节2"));
        assertTrue(merged.indexOf("## 章节2") < merged.indexOf("## 章节3"));
        assertTrue(merged.contains("第二章修订后的正文。"));
        assertFalse(merged.contains("IMAGE_PLACEHOLDER"));
        assertEquals(imageCount, state.getImages().size());
        assertTrue(events.indexOf("AGENT3_COMPLETE") < events.indexOf("REVIEW_START"));
        assertTrue(events.indexOf("REVIEW_START") < events.indexOf("AGENT4_START"));
        assertTrue(events.stream().anyMatch(e -> e.startsWith("MERGE_COMPLETE:")));
        assertNull(StreamHandlerContext.get(state.getTaskId()));
        if (imageCount == 0) {
            verifyNoInteractions(tool);
            assertTrue(events.contains("AGENT5_COMPLETE:[]"));
        } else {
            verify(tool, times(imageCount)).generateImageDirect(any(), any(), any(), any(), any(), any(), any());
            assertTrue(merged.contains("https://example.com/image-2.png"));
        }
        if (imageCount == 3) {
            assertTrue(events.stream().anyMatch(e -> e.startsWith("IMAGE_FAILED:")));
            assertFalse(merged.contains("https://example.com/image-1.png"));
        }
        verify(chat).call(argThat((Prompt p) -> p.getContents().contains("第二章修订后的正文。")
                && p.getContents().contains("配图需求 JSON")));
    }

    private static ArticleState article(int imageCount) {
        ArticleState state = new ArticleState();
        state.setTaskId("full-graph-check-" + imageCount);
        ArticleState.TitleResult title = new ArticleState.TitleResult();
        title.setMainTitle("测试标题");
        title.setSubTitle("测试副标题");
        state.setTitle(title);
        ArticleState.OutlineResult outline = new ArticleState.OutlineResult();
        List<ArticleState.OutlineSection> sections = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            ArticleState.OutlineSection section = new ArticleState.OutlineSection();
            section.setSection(i);
            section.setTitle("章节" + i);
            section.setPoints(List.of("要点" + i));
            sections.add(section);
        }
        outline.setSections(sections);
        state.setOutline(outline);
        state.setEnabledImageMethods(List.of("PEXELS"));
        return state;
    }

    private static ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
