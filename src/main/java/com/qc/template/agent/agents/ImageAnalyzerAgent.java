package com.qc.template.agent.agents;

import com.qc.template.agent.AgentModel;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.qc.template.constant.PromptConstant;
import com.qc.template.annotation.AgentExecution;
import com.qc.template.agent.context.StreamHandlerContext;
import com.qc.template.model.dto.article.ArticleState;
import com.qc.template.model.enums.ImageMethodEnum;
import com.qc.template.model.enums.SseMessageTypeEnum;
import com.qc.template.utils.GsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 配图需求分析 Agent
 * 分析文章内容，生成配图需求列表
 *
 * @author YuanJian Studio
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ImageAnalyzerAgent implements NodeAction {

    private final AgentModel model;

    public static final String INPUT_MAIN_TITLE = "mainTitle";
    public static final String INPUT_CONTENT = "content";
    public static final String INPUT_ENABLED_IMAGE_METHODS = "enabledImageMethods";
    public static final String OUTPUT_CONTENT_WITH_PLACEHOLDERS = "contentWithPlaceholders";
    public static final String OUTPUT_IMAGE_REQUIREMENTS = "imageRequirements";

    @Override
    @AgentExecution(value = "agent4_analyze_image_requirements", description = "分析配图需求")
    public Map<String, Object> apply(OverAllState state) throws Exception {
        String mainTitle = state.value(INPUT_MAIN_TITLE)
                .map(Object::toString)
                .orElseThrow(() -> new IllegalArgumentException("缺少主标题参数"));
        
        String content = state.value(INPUT_CONTENT)
                .map(Object::toString)
                .orElseThrow(() -> new IllegalArgumentException("缺少正文内容参数"));
        
        @SuppressWarnings("unchecked")
        List<String> enabledMethods = state.value(INPUT_ENABLED_IMAGE_METHODS)
                .map(v -> {
                    if (v instanceof List) {
                        return (List<String>) v;
                    }
                    return null;
                })
                .orElse(null);
        
        String taskId = state.value("taskId").map(Object::toString).orElse(null);
        ArticleState.Agent4Result result = analyze(mainTitle, content, enabledMethods, StreamHandlerContext.get(taskId));
        return Map.of(
                OUTPUT_CONTENT_WITH_PLACEHOLDERS, result.getContentWithPlaceholders(),
                INPUT_CONTENT, result.getContentWithPlaceholders(),
                OUTPUT_IMAGE_REQUIREMENTS, result.getImageRequirements()
        );
    }

    public ArticleState.Agent4Result analyze(String title, String content, List<String> enabledMethods,
                                           Consumer<String> handler) {
        if (handler != null) {
            handler.accept(SseMessageTypeEnum.AGENT4_START.getValue());
        }
        String prompt = PromptConstant.AGENT4_IMAGE_REQUIREMENTS_PROMPT
                .replace("{mainTitle}", title)
                .replace("{availableMethods}", buildAvailableMethodsDescription(enabledMethods))
                .replace("{methodUsageGuide}", buildMethodUsageGuide(enabledMethods))
                .replace("{exampleImageSource}", enabledMethods == null || enabledMethods.isEmpty()
                        ? ImageMethodEnum.PEXELS.getValue() : enabledMethods.getFirst())
                .replace("{content}", content);
        ArticleState.Agent4Result result;
        try {
            result = model.json("分析配图需求", prompt, ArticleState.Agent4Result.class,
                    (ArticleState.Agent4Result plan) -> validatePlan(plan, enabledMethods));
        } catch (AgentModel.GenerationException e) {
            log.warn("配图规划未获得可用结果，将保留正文: {}", e.getMessage());
            result = new ArticleState.Agent4Result();
            result.setImageRequirements(List.of());
        }
        List<ArticleState.ImageRequirement> requirements = result.getImageRequirements();
        result.setContentWithPlaceholders(insertImagePlaceholders(content, requirements));
        if (handler != null) {
            handler.accept(SseMessageTypeEnum.AGENT4_COMPLETE.getStreamingPrefix() + GsonUtils.toJson(requirements));
        }
        log.info("配图需求分析完成，图片数={}", requirements.size());
        return result;
    }

    /**
     * 根据配图需求的章节标题插入占位符，避免让模型重复输出整篇正文。
     */
    public static String insertImagePlaceholders(String content,
                                                   List<ArticleState.ImageRequirement> requirements) {
        if (content == null || content.isBlank() || requirements == null || requirements.isEmpty()) {
            return content;
        }

        String normalizedContent = content.replace("\r\n", "\n").replace('\r', '\n');
        List<String> lines = new ArrayList<>(List.of(normalizedContent.split("\n", -1)));
        Map<Integer, List<String>> insertions = new HashMap<>();
        int fallbackNumber = 1;

        List<ArticleState.ImageRequirement> sortedRequirements = requirements.stream()
                .filter(requirement -> requirement != null && !isCover(requirement))
                .sorted(Comparator.comparing(ImageAnalyzerAgent::positionOf))
                .toList();

        for (ArticleState.ImageRequirement requirement : sortedRequirements) {
            String placeholder = requirement.getPlaceholderId();
            if (placeholder == null || placeholder.isBlank()) {
                placeholder = "{{IMAGE_PLACEHOLDER_" + fallbackNumber + "}}";
                requirement.setPlaceholderId(placeholder);
            } else {
                placeholder = placeholder.trim();
                requirement.setPlaceholderId(placeholder);
            }
            fallbackNumber++;

            if (normalizedContent.contains(placeholder)) {
                continue;
            }

            int insertionLine = findInsertionLine(lines, requirement.getSectionTitle());
            insertions.computeIfAbsent(insertionLine, ignored -> new ArrayList<>()).add(placeholder);
        }

        if (insertions.isEmpty()) {
            return content;
        }

        List<String> result = new ArrayList<>();
        for (int lineIndex = 0; lineIndex <= lines.size(); lineIndex++) {
            List<String> placeholders = insertions.get(lineIndex);
            if (placeholders != null) {
                result.addAll(placeholders);
                result.add("");
            }
            if (lineIndex < lines.size()) {
                result.add(lines.get(lineIndex));
            }
        }
        return String.join("\n", result);
    }

    private static boolean isCover(ArticleState.ImageRequirement requirement) {
        return Integer.valueOf(1).equals(requirement.getPosition())
                || "cover".equalsIgnoreCase(requirement.getType());
    }

    private static int positionOf(ArticleState.ImageRequirement requirement) {
        return requirement.getPosition() == null ? Integer.MAX_VALUE : requirement.getPosition();
    }

    private static int findInsertionLine(List<String> lines, String sectionTitle) {
        if (sectionTitle == null || sectionTitle.isBlank()) {
            return lines.size();
        }

        int sectionStart = -1;
        for (int index = 0; index < lines.size(); index++) {
            if (sectionTitleEquals(lines.get(index), sectionTitle)) {
                sectionStart = index;
                break;
            }
        }
        if (sectionStart < 0) {
            return lines.size();
        }

        for (int index = sectionStart + 1; index < lines.size(); index++) {
            if (isHeading(lines.get(index))) {
                return index;
            }
        }
        return lines.size();
    }

    private static boolean sectionTitleEquals(String line, String sectionTitle) {
        if (!isHeading(line)) {
            return false;
        }
        String heading = line.replaceFirst("^\\s*#{1,6}\\s+", "")
                .replaceFirst("\\s+#+\\s*$", "")
                .trim();
        return heading.equals(sectionTitle.trim());
    }

    private static boolean isHeading(String line) {
        return line != null && line.matches("^\\s*#{1,6}\\s+.+$");
    }

    /**
     * 构建可用配图方式说明
     */
    private String buildAvailableMethodsDescription(List<String> enabledMethods) {
        if (enabledMethods == null || enabledMethods.isEmpty()) {
            return getAllMethodsDescription();
        }

        StringBuilder sb = new StringBuilder();
        for (String method : enabledMethods) {
            ImageMethodEnum methodEnum = ImageMethodEnum.getByValue(method);
            if (methodEnum != null && !methodEnum.isFallback()) {
                sb.append("   - ").append(methodEnum.getValue())
                        .append(": ").append(getMethodUsageDescription(methodEnum))
                        .append("\n");
            }
        }
        return sb.toString();
    }

    /**
     * 获取所有配图方式的完整描述
     */
    private String getAllMethodsDescription() {
        return """
               - PEXELS: 适合真实场景、产品照片、人物照片、自然风景等写实图片
               - NANO_BANANA: 适合创意插画、信息图表、需要文字渲染、抽象概念、艺术风格等 AI 生成图片
               - NANO_BANANA_APICLAUDE: 通过 apiclaude 接入 Nano Banana，适合创意插画、信息图表、抽象概念等 AI 生图
               - IMAGE_2: 适合通用 AI 生图、产品视觉和需要详细英文提示词描述的图片
               - MERMAID: 适合流程图、架构图、时序图、关系图、甘特图等结构化图表
               - ICONIFY: 适合图标、符号、小型装饰性图标（如：箭头、勾选、星星、心形等）
               - EMOJI_PACK: 适合表情包、搞笑图片、轻松幽默的配图
               - SVG_DIAGRAM: 适合概念示意图、思维导图样式、逻辑关系展示（不涉及精确数据）
               """;
    }

    /**
     * 获取配图方式的使用说明
     */
    private String getMethodUsageDescription(ImageMethodEnum method) {
        return switch (method) {
            case PEXELS -> "适合真实场景、产品照片、人物照片、自然风景等写实图片";
            case NANO_BANANA -> "适合创意插画、信息图表、需要文字渲染、抽象概念、艺术风格等 AI 生成图片";
            case NANO_BANANA_APICLAUDE -> "通过 apiclaude 接入 Nano Banana，适合创意插画、信息图表、抽象概念等 AI 生图";
            case IMAGE_2 -> "适合通用 AI 生图、产品视觉和需要详细英文提示词描述的图片";
            case MERMAID -> "适合流程图、架构图、时序图、关系图、甘特图等结构化图表";
            case ICONIFY -> "适合图标、符号、小型装饰性图标（如：箭头、勾选、星星、心形等）";
            case EMOJI_PACK -> "适合表情包、搞笑图片、轻松幽默的配图";
            case SVG_DIAGRAM -> "适合概念示意图、思维导图样式、逻辑关系展示（不涉及精确数据）";
            default -> method.getDescription();
        };
    }

    /**
     * 构建配图方式的详细使用指南（只包含允许的方式）
     */
    private String buildMethodUsageGuide(List<String> enabledMethods) {
        // 如果没有限制，返回所有方式的使用指南
        List<String> methodsToInclude = (enabledMethods == null || enabledMethods.isEmpty())
                ? List.of("PEXELS", "NANO_BANANA", "NANO_BANANA_APICLAUDE", "IMAGE_2", "MERMAID", "ICONIFY", "EMOJI_PACK", "SVG_DIAGRAM")
                : enabledMethods;

        StringBuilder sb = new StringBuilder();
        
        for (String method : methodsToInclude) {
            String guide = getMethodDetailedGuide(method);
            if (guide != null && !guide.isEmpty()) {
                sb.append(guide).append("\n");
            }
        }
        
        return sb.toString();
    }

    /**
     * 获取单个配图方式的详细使用指南
     */
    private String getMethodDetailedGuide(String method) {
        return switch (method) {
            case "PEXELS" -> """
                    - PEXELS: 提供英文搜索关键词(keywords)，要准确、具体。prompt 留空。""";
            case "NANO_BANANA" -> """
                    - NANO_BANANA: 提供详细的英文生图提示词(prompt)，描述场景、风格、细节。keywords 留空。""";
            case "NANO_BANANA_APICLAUDE" -> """
                    - NANO_BANANA_APICLAUDE: 通过 apiclaude 接入 Nano Banana，提供详细的英文生图提示词(prompt)。keywords 留空。""";
            case "IMAGE_2" -> """
                    - IMAGE_2: Provide a detailed English image-generation prompt; keep keywords empty and do not send images.
                    """;
            case "MERMAID" -> """
                    - MERMAID: 在 prompt 字段生成完整的 Mermaid 代码（如流程图、架构图）。keywords 留空。""";
            case "ICONIFY" -> """
                    - ICONIFY: 提供英文图标关键词(keywords)，如：check、arrow、star、heart。prompt 留空。""";
            case "EMOJI_PACK" -> """
                    - EMOJI_PACK: 提供中文或英文关键词(keywords)描述表情内容。prompt 留空。系统会自动添加"表情包"搜索。""";
            case "SVG_DIAGRAM" -> """
                    - SVG_DIAGRAM: 在 prompt 字段描述示意图需求（中文），说明要表达的概念和关系。keywords 留空。
                      示例：绘制思维导图样式的图，中心是"自律"，周围4个分支：习惯、环境、反馈、系统""";
            default -> null;
        };
    }

    private static boolean validatePlan(ArticleState.Agent4Result plan, List<String> enabledMethods) {
        List<ArticleState.ImageRequirement> requirements = plan.getImageRequirements();
        if (requirements == null) {
            return false;
        }
        Set<Integer> positions = new HashSet<>();
        List<ArticleState.ImageRequirement> valid = new ArrayList<>();
        for (ArticleState.ImageRequirement item : requirements) {
            if (item == null || item.getPosition() == null || item.getPosition() < 1) {
                continue;
            }
            ImageMethodEnum method = ImageMethodEnum.getByValue(item.getImageSource());
            if (method == null || method.isFallback() || (enabledMethods != null && !enabledMethods.isEmpty()
                    && !enabledMethods.contains(item.getImageSource()))) {
                continue;
            }
            if (positions.add(item.getPosition())) {
                valid.add(item);
            }
        }
        if (!requirements.isEmpty() && valid.isEmpty()) {
            return false;
        }
        plan.setImageRequirements(valid);
        return true;
    }
}
