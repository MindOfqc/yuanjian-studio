package com.qc.template.agent.agents;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.qc.template.agent.AgentModel;
import com.qc.template.agent.context.StreamHandlerContext;
import com.qc.template.annotation.AgentExecution;
import com.qc.template.constant.PromptConstant;
import com.qc.template.model.dto.article.ArticleState;
import com.qc.template.model.enums.SseMessageTypeEnum;
import com.qc.template.utils.GsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
@Slf4j
public class ContentReviewerAgent implements NodeAction {

    static final int PASS_SCORE = 80;
    private static final Pattern MARKDOWN_BOUNDARIES = Pattern.compile(
            "(?m)^ {0,3}(?:(`{3,}|~{3,})([^\\r\\n]*)|(#{1,2}[\\t ]+[^\\r\\n]+))");

    private final AgentModel model;

    @Override
    @AgentExecution(value = "reviewer_review_content", description = "审核正文")
    public Map<String, Object> apply(OverAllState state) {
        String taskId = value(state, "taskId");
        String reviewed = review(value(state, "mainTitle"), value(state, "subTitle"), state.value("outline").orElse(null),
                value(state, "style"), value(state, "userDescription"), value(state, "referenceSummary"), value(state, "content"),
                StreamHandlerContext.get(taskId));
        return Map.of("content", reviewed);
    }

    @AgentExecution(value = "reviewer_review_content", description = "审核正文")
    public void review(ArticleState state, Consumer<String> handler) {
        state.setContent(review(state.getTitle().getMainTitle(), state.getTitle().getSubTitle(), state.getOutline(),
                state.getStyle(), state.getUserDescription(), state.getReferenceSummary(), state.getContent(), handler));
    }

    private String review(String title, String subtitle, Object outline, String style, String userDescription, String referenceSummary,
                          String draft, Consumer<String> handler) {
        send(handler, SseMessageTypeEnum.REVIEW_START.getValue());
        List<Section> sections = sectionsOf(draft);
        String prompt = PromptConstant.REVIEW_CONTENT_PROMPT.formatted(PASS_SCORE, title, subtitle,
                style, Objects.toString(userDescription, "无"), GsonUtils.toJson(outline), Objects.toString(referenceSummary, "无"),
                GsonUtils.toJson(sections.stream().map(section -> Map.of(
                        "id", section.id(), "heading", section.heading(), "text", section.text())).toList()));
        Review review;
        try {
            review = model.json("审核正文", prompt, Review.class,
                    (Review result) -> validReview(result, sections));
        } catch (AgentModel.GenerationException e) {
            log.warn("正文审核未获得可用结果，继续使用原稿: {}", e.getMessage());
            send(handler, SseMessageTypeEnum.REVIEW_SKIPPED.getValue());
            return draft;
        }

        StringBuilder revised = new StringBuilder(draft);
        int changes = 0;
        for (int i = sections.size() - 1; i >= 0; i--) {
            Assessment assessment = review.sections().get(i);
            if (assessment.score() < PASS_SCORE) {
                Section section = sections.get(i);
                String body = assessment.replacement().strip();
                String before = section.heading().isEmpty() ? "" : "\n\n";
                String after = section.end() < draft.length() ? "\n\n" : "";
                revised.replace(section.start(), section.end(), before + body + after);
                changes++;
            }
        }
        String result = revised.toString();
        Map<String, Object> event = changes == 0 ? Map.of("revisedSections", 0)
                : Map.of("revisedSections", changes, "content", result);
        send(handler, SseMessageTypeEnum.REVIEW_COMPLETE.getStreamingPrefix() + GsonUtils.toJson(event));
        return result;
    }

    private static boolean validReview(Review review, List<Section> sections) {
        if (review.sections() == null || review.sections().size() != sections.size()) {
            return false;
        }
        for (int i = 0; i < sections.size(); i++) {
            Assessment item = review.sections().get(i);
            if (item == null || item.id() == null || item.id() != sections.get(i).id()
                    || item.score() == null || item.score() < 0 || item.score() > 100) {
                return false;
            }
            if (item.score() < PASS_SCORE && (item.replacement() == null || item.replacement().isBlank()
                    || item.replacement().strip().equals(sections.get(i).text().strip())
                    || !headings(item.replacement()).isEmpty())) {
                return false;
            }
        }
        return true;
    }

    private static List<Section> sectionsOf(String draft) {
        List<Section> sections = new ArrayList<>();
        String heading = "";
        int start = 0;
        for (Heading next : headings(draft)) {
            addSection(sections, draft, heading, start, next.start());
            heading = next.text();
            start = next.end();
        }
        addSection(sections, draft, heading, start, draft.length());
        return sections;
    }

    private static void addSection(List<Section> sections, String draft, String heading, int start, int end) {
        String text = draft.substring(start, end);
        if (!heading.isEmpty() || !text.isBlank()) {
            sections.add(new Section(sections.size() + 1, heading, text, start, end));
        }
    }

    private static List<Heading> headings(String markdown) {
        List<Heading> headings = new ArrayList<>();
        Matcher matcher = MARKDOWN_BOUNDARIES.matcher(markdown);
        String fence = null;
        while (matcher.find()) {
            String marker = matcher.group(1);
            if (marker != null) {
                if (fence == null) {
                    fence = marker;
                } else if (marker.startsWith(fence) && matcher.group(2).isBlank()) {
                    fence = null;
                }
            } else if (fence == null) {
                headings.add(new Heading(matcher.start(), matcher.end(), matcher.group(3)));
            }
        }
        return headings;
    }

    private static String value(OverAllState state, String key) {
        return state.value(key).map(Object::toString).orElse("");
    }

    private static void send(Consumer<String> handler, String message) {
        if (handler != null) {
            handler.accept(message);
        }
    }

    private record Heading(int start, int end, String text) {}

    private record Section(int id, String heading, String text, int start, int end) {}

    private record Review(List<Assessment> sections) {}

    private record Assessment(Integer id, Integer score, String replacement) {}
}
