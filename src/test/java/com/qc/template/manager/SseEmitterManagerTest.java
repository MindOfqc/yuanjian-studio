package com.qc.template.manager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

class SseEmitterManagerTest {
    private SseEmitterManager manager;
    private MockMvc mvc;

    @RestController
    static class StreamController {
        private final SseEmitterManager manager;
        StreamController(SseEmitterManager manager) { this.manager = manager; }
        @GetMapping("/stream")
        SseEmitter stream(@RequestParam(required = false) String lastEventId) {
            return manager.createEmitter("task", lastEventId);
        }
    }

    @BeforeEach
    void setup() {
        manager = new SseEmitterManager();
        mvc = MockMvcBuilders.standaloneSetup(new StreamController(manager)).build();
    }

    private MvcResult connect(String cursor) throws Exception {
        var request = get("/stream");
        if (cursor != null) request.param("lastEventId", cursor);
        return mvc.perform(request).andExpect(request().asyncStarted()).andReturn();
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private String cursor(String body) {
        Matcher matcher = Pattern.compile("id:([^\\r\\n]+)").matcher(body);
        assertTrue(matcher.find(), body);
        return matcher.group(1);
    }

    @Test
    void replaysMissedEventsInOrderIncludingTerminal() throws Exception {
        MvcResult first = connect(null);
        String start = cursor(body(first));
        manager.send("task", "{\"type\":\"AGENT3_STREAMING\",\"content\":\"A\"}");
        Matcher ids = Pattern.compile("id:([^\\r\\n]+)").matcher(body(first));
        String lastReceived = null;
        while (ids.find()) lastReceived = ids.group(1);
        assertNotNull(lastReceived);
        assertNotEquals(start, lastReceived);
        manager.complete("task");
        manager.send("task", "{\"type\":\"AGENT3_STREAMING\",\"content\":\"B\"}");
        manager.send("task", "{\"type\":\"AGENT3_STREAMING\",\"content\":\"C\"}");
        manager.send("task", "{\"type\":\"ALL_COMPLETE\"}");
        MvcResult resumed = connect(lastReceived);
        String replay = body(resumed);
        assertFalse(replay.contains("\"content\":\"A\""), replay);
        assertTrue(replay.contains("\"content\":\"B\""), replay);
        assertTrue(replay.contains("\"content\":\"C\""), replay);
        assertTrue(replay.contains("ALL_COMPLETE"), replay);
        assertTrue(replay.indexOf("\"content\":\"B\"") < replay.indexOf("\"content\":\"C\""), replay);
        assertTrue(replay.indexOf("\"content\":\"C\"") < replay.indexOf("ALL_COMPLETE"), replay);
        assertFalse(replay.contains("SSE_RESET"), replay);
    }

    @Test
    void reportsGapForEvictedAndForeignCursors() throws Exception {
        String first = cursor(body(connect(null)));
        manager.complete("task");
        for (int i = 0; i < 4100; i++) manager.send("task", "{\"i\":" + i + "}");
        assertTrue(body(connect(first)).contains("SSE_RESET"));
        assertTrue(body(connect("old-process:1")).contains("SSE_RESET"));
    }

    @Test
    void replayAndConcurrentSendsHaveNoMissingOrDuplicateEvents() throws Exception {
        String first = cursor(body(connect(null)));
        manager.complete("task");
        int count = 200;
        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch start = new CountDownLatch(1);
        for (int i = 0; i < count; i++) {
            final int number = i;
            pool.submit(() -> { start.await(); manager.send("task", "{\"i\":" + number + "}"); return null; });
        }
        start.countDown();
        MvcResult resumed = connect(first);
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        String result = body(resumed);
        for (int i = 0; i < count; i++) {
            String token = "{\"i\":" + i + "}";
            assertEquals(result.indexOf(token), result.lastIndexOf(token), token);
            assertTrue(result.contains(token), token);
        }
        assertFalse(result.contains("SSE_RESET"));
    }
}
