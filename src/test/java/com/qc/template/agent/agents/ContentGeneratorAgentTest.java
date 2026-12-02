package com.qc.template.agent.agents;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.qc.template.agent.AgentModel;
import com.qc.template.agent.context.StreamHandlerContext;
import com.qc.template.model.dto.article.ArticleState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ContentGeneratorAgentTest {
    private static final String TASK_ID = "parallel-sections-test";

    @AfterEach
    void cleanup() {
        StreamHandlerContext.clear(TASK_ID);
    }

    @Test
    void generatesSectionsConcurrentlyAndStreamsThemInOutlineOrder() throws Exception {
        DashScopeChatModel model = mock(DashScopeChatModel.class);
        CountDownLatch firstTwoStarted = new CountDownLatch(2);
        List<String> prompts = Collections.synchronizedList(new ArrayList<>());
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> {
            String prompt = invocation.<Prompt>getArgument(0).getContents();
            prompts.add(prompt);
            int section = prompt.contains("第 1 / 3") ? 1 : prompt.contains("第 2 / 3") ? 2 : 3;
            return Flux.defer(() -> {
                firstTwoStarted.countDown();
                try {
                    if (!firstTwoStarted.await(3, TimeUnit.SECONDS)) {
                        return Flux.error(new IllegalStateException("sections were not concurrent"));
                    }
                    if (section == 1) {
                        Thread.sleep(100);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return Flux.error(e);
                }
                return Flux.just(response("章节" + section), response("正文" + section));
            });
        });
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        StreamHandlerContext.set(TASK_ID, events::add);

        Map<String, Object> result = agent(model).apply(state(3));

        String expected = "章节1正文1\n\n章节2正文2\n\n章节3正文3";
        assertEquals(expected, result.get(ContentGeneratorAgent.OUTPUT_CONTENT));
        assertEquals(expected, events.stream().filter(event -> event.startsWith("AGENT3_STREAMING:"))
                .map(event -> event.substring("AGENT3_STREAMING:".length())).reduce("", String::concat));
        assertEquals("AGENT3_COMPLETE", events.get(events.size() - 1));
        assertEquals(3, prompts.size());
        assertTrue(prompts.stream().allMatch(prompt -> prompt.contains("参考材料内容")
                && prompt.contains("补充要求内容") && prompt.contains("章节3")));
    }

    @Test
    void respectsThePerArticleConcurrencyLimit() throws Exception {
        DashScopeChatModel model = mock(DashScopeChatModel.class);
        CountDownLatch twoStarted = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger started = new AtomicInteger();
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> Flux.defer(() -> {
            started.incrementAndGet();
            twoStarted.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    return Flux.error(new IllegalStateException("test timed out"));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Flux.error(e);
            }
            return Flux.just(response("正文"));
        }));
        ContentGeneratorAgent agent = agent(model);
        ReflectionTestUtils.setField(agent, "maxParallelSections", 2);
        CompletableFuture<Map<String, Object>> result = CompletableFuture.supplyAsync(() -> {
            try {
                return agent.apply(state(3));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        try {
            assertTrue(twoStarted.await(3, TimeUnit.SECONDS));
            assertEquals(2, started.get());
        } finally {
            release.countDown();
        }
        assertEquals("正文\n\n正文\n\n正文", result.get(5, TimeUnit.SECONDS).get("content"));
        assertEquals(3, started.get());
    }

    @Test
    void streamsTheFirstSectionWhileAnotherIsStillGenerating() throws Exception {
        DashScopeChatModel model = mock(DashScopeChatModel.class);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch firstStreamed = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> {
            String prompt = invocation.<Prompt>getArgument(0).getContents();
            if (prompt.contains("第 1 / 2")) {
                return Flux.just(response("第一章"));
            }
            return Flux.defer(() -> {
                secondStarted.countDown();
                try {
                    if (!releaseSecond.await(5, TimeUnit.SECONDS)) {
                        return Flux.error(new IllegalStateException("test timed out"));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return Flux.error(e);
                }
                return Flux.just(response("第二章"));
            });
        });
        StreamHandlerContext.set(TASK_ID, event -> {
            if (event.equals("AGENT3_STREAMING:第一章")) {
                firstStreamed.countDown();
            }
        });
        CompletableFuture<Map<String, Object>> result = CompletableFuture.supplyAsync(() -> {
            try {
                return agent(model).apply(state(2));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        try {
            assertTrue(secondStarted.await(3, TimeUnit.SECONDS));
            assertTrue(firstStreamed.await(3, TimeUnit.SECONDS));
            assertFalse(result.isDone());
        } finally {
            releaseSecond.countDown();
        }
        assertEquals("第一章\n\n第二章", result.get(5, TimeUnit.SECONDS).get("content"));
    }

    @Test
    void propagatesSectionFailureWithoutReportingCompletion() {
        DashScopeChatModel model = mock(DashScopeChatModel.class);
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> {
            String prompt = invocation.<Prompt>getArgument(0).getContents();
            return prompt.contains("第 2 / 2")
                    ? Flux.error(new IllegalStateException("provider failed"))
                    : Flux.just(response("第一章"));
        });
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        StreamHandlerContext.set(TASK_ID, events::add);

        assertThrows(RuntimeException.class, () -> agent(model).apply(state(2)));
        assertFalse(events.contains("AGENT3_COMPLETE"));
    }

    @Test
    void retriesOnlyTheFailedSectionAndRestoresTheEarlierPreview() throws Exception {
        DashScopeChatModel model = mock(DashScopeChatModel.class);
        AtomicInteger firstCalls = new AtomicInteger();
        AtomicInteger secondCalls = new AtomicInteger();
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> {
            String prompt = invocation.<Prompt>getArgument(0).getContents();
            if (prompt.contains("第 1 / 2")) {
                firstCalls.incrementAndGet();
                return Flux.just(response("第一章"));
            }
            return secondCalls.incrementAndGet() == 1
                    ? Flux.concat(Flux.just(response("未完成的第二章")), Flux.error(new IllegalStateException("provider failed")))
                    : Flux.just(response("第二章"));
        });
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        StreamHandlerContext.set(TASK_ID, events::add);

        assertEquals("第一章\n\n第二章", agent(model).apply(state(2)).get("content"));

        assertEquals(1, firstCalls.get());
        assertEquals(2, secondCalls.get());
        assertEquals(List.of("AGENT3_STREAMING:第一章", "AGENT3_STREAMING:\n\n", "AGENT3_STREAMING:未完成的第二章",
                "AGENT_RETRY:AGENT3_STREAMING", "AGENT3_STREAMING:第一章\n\n", "AGENT3_STREAMING:第二章",
                "AGENT3_COMPLETE"), events);
    }

    @Test
    void rejectsAnEmptySection() {
        DashScopeChatModel model = mock(DashScopeChatModel.class);
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> {
            String prompt = invocation.<Prompt>getArgument(0).getContents();
            return prompt.contains("第 2 / 2") ? Flux.empty() : Flux.just(response("第一章"));
        });
        assertThrows(RuntimeException.class, () -> agent(model).apply(state(2)));
    }

    @Test
    void usesTheExistingSingleArticlePromptForOneSection() throws Exception {
        DashScopeChatModel model = mock(DashScopeChatModel.class);
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> {
            assertTrue(invocation.<Prompt>getArgument(0).getContents().contains("根据以下大纲创作文章正文"));
            return Flux.just(response("单章节正文"));
        });
        assertEquals("单章节正文", agent(model).apply(state(1)).get("content"));
        verify(model, times(1)).stream(any(Prompt.class));
    }

    private OverAllState state(int count) {
        List<ArticleState.OutlineSection> sections = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            ArticleState.OutlineSection section = new ArticleState.OutlineSection();
            section.setSection(i);
            section.setTitle("章节" + i);
            section.setPoints(List.of("要点" + i));
            sections.add(section);
        }
        ArticleState.OutlineResult outline = new ArticleState.OutlineResult();
        outline.setSections(sections);
        return new OverAllState(Map.of("taskId", TASK_ID, "mainTitle", "标题", "subTitle", "副标题",
                "outline", outline, "referenceSummary", "参考材料内容", "userDescription", "补充要求内容"));
    }

    private ContentGeneratorAgent agent(DashScopeChatModel model) {
        return new ContentGeneratorAgent(new AgentModel(model));
    }

    private ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
