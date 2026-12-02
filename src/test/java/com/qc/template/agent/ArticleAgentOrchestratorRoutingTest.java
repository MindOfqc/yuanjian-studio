package com.qc.template.agent;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.qc.template.agent.agents.ContentGeneratorAgent;
import com.qc.template.agent.agents.ContentMergerAgent;
import com.qc.template.agent.agents.ImageAnalyzerAgent;
import com.qc.template.agent.parallel.ParallelImageGenerator;
import com.qc.template.model.dto.article.ArticleState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.lang.reflect.Constructor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ArticleAgentOrchestratorRoutingTest {
    @Test
    void skipsImageGenerationAndMergesWhenThereAreNoRequirements() throws Exception {
        ContentGeneratorAgent content = mock(ContentGeneratorAgent.class);
        ImageAnalyzerAgent analyzer = mock(ImageAnalyzerAgent.class);
        ParallelImageGenerator images = mock(ParallelImageGenerator.class);
        when(content.apply(any(OverAllState.class))).thenReturn(Map.of("content", "正文"));
        when(analyzer.apply(any(OverAllState.class))).thenReturn(Map.of(
                "content", "正文", "contentWithPlaceholders", "正文", "imageRequirements", List.of()));
        ArticleState state = article();
        state.setImages(List.of(new ArticleState.ImageResult()));
        List<String> events = new ArrayList<>();

        orchestrator(content, analyzer, images).executePhase3_GenerateContent(state, events::add);

        verifyNoInteractions(images);
        assertEquals(List.of(), state.getImages());
        assertEquals("正文", state.getFullContent());
        assertTrue(events.contains("AGENT5_COMPLETE:[]"));
        assertTrue(events.stream().anyMatch(event -> event.startsWith("MERGE_COMPLETE:")));
    }

    @Test
    void generatesImagesBeforeMergingWhenRequirementsExist() throws Exception {
        ContentGeneratorAgent content = mock(ContentGeneratorAgent.class);
        ImageAnalyzerAgent analyzer = mock(ImageAnalyzerAgent.class);
        ParallelImageGenerator images = mock(ParallelImageGenerator.class);
        ArticleState.ImageRequirement requirement = new ArticleState.ImageRequirement();
        requirement.setPosition(2);
        requirement.setPlaceholderId("{{IMAGE_PLACEHOLDER_1}}");
        ArticleState.ImageResult image = new ArticleState.ImageResult();
        image.setPosition(2);
        image.setPlaceholderId("{{IMAGE_PLACEHOLDER_1}}");
        image.setUrl("https://example.com/section.png");
        String text = "正文\n\n{{IMAGE_PLACEHOLDER_1}}";
        when(content.apply(any(OverAllState.class))).thenReturn(Map.of("content", "正文"));
        when(analyzer.apply(any(OverAllState.class))).thenReturn(Map.of("content", text,
                "contentWithPlaceholders", text, "imageRequirements", List.of(requirement)));
        when(images.apply(any(OverAllState.class))).thenReturn(Map.of("images", List.of(image)));
        ArticleState state = article();

        orchestrator(content, analyzer, images).executePhase3_GenerateContent(state, ignored -> {});

        verify(images, times(1)).apply(any(OverAllState.class));
        assertEquals(1, state.getImages().size());
        assertTrue(state.getFullContent().contains("https://example.com/section.png"));
        assertFalse(state.getFullContent().contains("IMAGE_PLACEHOLDER"));
    }

    private ArticleAgentOrchestrator orchestrator(ContentGeneratorAgent content, ImageAnalyzerAgent analyzer,
                                                  ParallelImageGenerator images) throws Exception {
        Constructor<?> constructor = ArticleAgentOrchestrator.class.getDeclaredConstructors()[0];
        Class<?>[] types = constructor.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            Class<?> type = types[i];
            if (type == ContentGeneratorAgent.class) {
                args[i] = content;
            } else if (type == ImageAnalyzerAgent.class) {
                args[i] = analyzer;
            } else if (type == ParallelImageGenerator.class) {
                args[i] = images;
            } else if (type == ContentMergerAgent.class) {
                args[i] = new ContentMergerAgent();
            } else if (NodeAction.class.isAssignableFrom(type)) {
                NodeAction otherNode = mock(type.asSubclass(NodeAction.class));
                when(otherNode.apply(any(OverAllState.class))).thenReturn(Map.of());
                args[i] = otherNode;
            } else {
                args[i] = mock(type);
            }
        }
        return (ArticleAgentOrchestrator) constructor.newInstance(args);
    }

    private ArticleState article() {
        ArticleState state = new ArticleState();
        state.setTaskId("graph-routing-test");
        ArticleState.TitleResult title = new ArticleState.TitleResult();
        title.setMainTitle("标题");
        title.setSubTitle("副标题");
        state.setTitle(title);
        state.setOutline(new ArticleState.OutlineResult());
        return state;
    }
}
