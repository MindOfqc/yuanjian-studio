package com.qc.template.agent.agents;

import com.qc.template.model.dto.article.ArticleState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageAnalyzerAgentTest {

    private static final String JSON_OBJECT = "{\"contentWithPlaceholders\":\"正文\",\"imageRequirements\":[]}";

    @Test
    void normalizesJsonObject() {
        assertEquals(JSON_OBJECT, ImageAnalyzerAgent.normalizeJsonResponse(JSON_OBJECT));
    }

    @Test
    void unwrapsJsonStringContainingObject() {
        String wrapped = "\"{\\\"contentWithPlaceholders\\\":\\\"正文\\\",\\\"imageRequirements\\\":[]}\"";

        assertEquals(JSON_OBJECT, ImageAnalyzerAgent.normalizeJsonResponse(wrapped));
    }

    @Test
    void removesMarkdownJsonFence() {
        assertEquals(JSON_OBJECT, ImageAnalyzerAgent.normalizeJsonResponse("```json\n" + JSON_OBJECT + "\n```"));
    }

    @Test
    void insertsPlaceholdersAfterMatchingSectionsWithoutRepeatingArticleContent() {
        ArticleState.ImageRequirement sectionImage = new ArticleState.ImageRequirement();
        sectionImage.setPosition(2);
        sectionImage.setType("section");
        sectionImage.setSectionTitle("第二节");
        sectionImage.setImageSource("PEXELS");

        String content = "# 标题\n\n## 第一节\n\n第一节正文。\n\n## 第二节\n\n第二节正文。\n\n## 第三节\n\n第三节正文。";
        String result = ImageAnalyzerAgent.insertImagePlaceholders(content, List.of(sectionImage));

        assertTrue(result.contains("{{IMAGE_PLACEHOLDER_1}}"));
        assertTrue(result.indexOf("{{IMAGE_PLACEHOLDER_1}}") < result.indexOf("## 第三节"));
        assertEquals("{{IMAGE_PLACEHOLDER_1}}", sectionImage.getPlaceholderId());
    }
}
