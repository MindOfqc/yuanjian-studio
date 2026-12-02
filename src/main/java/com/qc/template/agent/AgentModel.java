package com.qc.template.agent;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import com.qc.template.model.dto.article.ArticleState;
import com.qc.template.model.enums.SseMessageTypeEnum;
import com.qc.template.utils.GsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.stereotype.Component;

import java.lang.reflect.Type;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

@Component
@RequiredArgsConstructor
@Slf4j
public class AgentModel {

    private static final int MAX_ATTEMPTS = 3;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private static final Type TITLE_LIST = new TypeToken<List<ArticleState.TitleOption>>() {}.getType();

    private final DashScopeChatModel chatModel;

    public List<ArticleState.TitleOption> titles(String prompt, Consumer<String> handler) {
        return generate("生成标题", prompt, streaming(SseMessageTypeEnum.AGENT1_STREAMING, handler),
                jsonDecoder(TITLE_LIST, (List<ArticleState.TitleOption> titles) ->
                        titles.size() >= 3 && titles.size() <= 5 && titles.stream().allMatch(title ->
                                title != null && hasText(title.getMainTitle()) && hasText(title.getSubTitle()))),
                reset(SseMessageTypeEnum.AGENT1_STREAMING, handler));
    }

    public ArticleState.OutlineResult outline(String prompt, Consumer<String> handler) {
        return generate("生成大纲", prompt, streaming(SseMessageTypeEnum.AGENT2_STREAMING, handler),
                jsonDecoder(ArticleState.OutlineResult.class, AgentModel::validOutline),
                reset(SseMessageTypeEnum.AGENT2_STREAMING, handler));
    }

    public ArticleState.OutlineResult reviseOutline(String prompt) {
        return json("修改大纲", prompt, ArticleState.OutlineResult.class, AgentModel::validOutline);
    }

    public String content(String prompt, Consumer<String> handler) {
        return generate("生成正文", prompt, streaming(SseMessageTypeEnum.AGENT3_STREAMING, handler),
                Function.identity(), reset(SseMessageTypeEnum.AGENT3_STREAMING, handler));
    }

    public String text(String name, String prompt) {
        return generate(name, prompt, this::call, Function.identity(), () -> {});
    }

    public <T> T json(String name, String prompt, Type type, Predicate<T> valid) {
        return generate(name, prompt, this::call, jsonDecoder(type, valid), () -> {});
    }

    private <T> T generate(String name, String prompt, Function<String, String> request,
                           Function<String, T> decode, Runnable onRetry) {
        String nextPrompt = prompt;
        for (int attempt = 1; ; attempt++) {
            try {
                String output = request.apply(nextPrompt);
                if (!hasText(output)) {
                    throw new InvalidOutput("模型未返回内容");
                }
                return decode.apply(output);
            } catch (CancellationException e) {
                throw e;
            } catch (NonTransientAiException e) {
                throw new GenerationException(name + "失败，模型服务拒绝了请求", e);
            } catch (RuntimeException e) {
                if (Thread.currentThread().isInterrupted() || attempt >= MAX_ATTEMPTS) {
                    throw new GenerationException(name + "失败，模型未返回可用结果", e);
                }
                log.warn("{}第 {} 次调用失败，将重新调用模型，原因类型={}",
                        name, attempt, e.getClass().getSimpleName());
                if (e instanceof InvalidOutput) {
                    nextPrompt = prompt + "\n上一次输出不符合格式。严格按上方要求完整输出，确保字段、类型和条目齐全。";
                }
                onRetry.run();
            }
        }
    }

    private String call(String prompt) {
        return responseText(chatModel.call(new Prompt(new UserMessage(prompt))));
    }

    private Function<String, String> streaming(SseMessageTypeEnum type, Consumer<String> handler) {
        return prompt -> {
            StringBuilder content = new StringBuilder();
            chatModel.stream(new Prompt(new UserMessage(prompt))).doOnNext(response -> {
                String chunk = responseText(response);
                if (chunk != null && !chunk.isEmpty()) {
                    content.append(chunk);
                    if (handler != null) {
                        handler.accept(type.getStreamingPrefix() + chunk);
                    }
                }
            }).blockLast();
            return content.toString();
        };
    }

    private Runnable reset(SseMessageTypeEnum type, Consumer<String> handler) {
        return () -> {
            if (handler != null) {
                handler.accept(SseMessageTypeEnum.AGENT_RETRY.getStreamingPrefix() + type.getValue());
            }
        };
    }

    private static String responseText(ChatResponse response) {
        return response == null || response.getResult() == null ? null : response.getResult().getOutput().getText();
    }

    private static <T> Function<String, T> jsonDecoder(Type type, Predicate<T> valid) {
        return text -> {
            try {
                String json = text.strip();
                if (json.startsWith("```") && json.endsWith("\n```") && json.indexOf('\n') > 0) {
                    json = json.substring(json.indexOf('\n') + 1, json.length() - 3);
                }
                JsonNode root = JSON.readTree(json);
                if (root != null && root.isTextual()) {
                    root = JSON.readTree(root.textValue());
                }
                if (root == null || !(root.isObject() || root.isArray())) {
                    throw new InvalidOutput("模型未返回 JSON 对象或数组");
                }
                T value = GsonUtils.fromJson(root.toString(), type);
                if (value == null || !valid.test(value)) {
                    throw new InvalidOutput("模型输出缺少有效字段");
                }
                return value;
            } catch (JsonProcessingException | JsonSyntaxException e) {
                throw new InvalidOutput("模型返回的 JSON 无效");
            }
        };
    }

    private static boolean validOutline(ArticleState.OutlineResult outline) {
        return outline.getSections() != null && !outline.getSections().isEmpty()
                && outline.getSections().stream().allMatch(section -> section != null
                && section.getSection() != null && section.getSection() > 0 && hasText(section.getTitle())
                && section.getPoints() != null && !section.getPoints().isEmpty()
                && section.getPoints().stream().allMatch(AgentModel::hasText));
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    private static final class InvalidOutput extends RuntimeException {
        private InvalidOutput(String message) {
            super(message);
        }
    }

    public static final class GenerationException extends RuntimeException {
        private GenerationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
