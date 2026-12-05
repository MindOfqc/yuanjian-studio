package com.qc.template.service.impl;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.RuntimeUtil;
import cn.hutool.system.SystemUtil;
import com.qc.template.config.MermaidConfig;
import com.qc.template.model.dto.image.ImageData;
import com.qc.template.model.dto.image.ImageRequest;
import com.qc.template.model.enums.ImageMethodEnum;
import com.qc.template.service.ImageSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.regex.Pattern;

import static com.qc.template.constant.ArticleConstant.PICSUM_URL_TEMPLATE;

/**
 * Mermaid 流程图生成服务
 * 使用 mermaid-cli 将 Mermaid 代码转换为图片。
 *
 * @author <a href="https://codefather.cn">编程导航学习网</a>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class MermaidService implements ImageSearchService {

    private static final Pattern SHORT_WIDTH_OPTION = Pattern.compile("(?m)(?:^|\\s)-w(?:\\s|,|$)");

    private final MermaidConfig mermaidConfig;

    private volatile Boolean cliAvailable;
    private volatile boolean widthOptionResolved;
    private volatile String widthOption;

    @Override
    public String searchImage(String keywords) {
        // 对于 Mermaid，keywords 就是 Mermaid 代码
        // 此方法已废弃，请使用 getImageData()
        ImageData imageData = generateDiagramData(keywords);
        // 返回 null，因为不再直接返回 URL
        return null;
    }

    @Override
    public String getImage(ImageRequest request) {
        // 此方法已废弃，请使用 getImageData()
        // 返回 null，上传逻辑由 ImageServiceStrategy 统一处理
        return null;
    }

    @Override
    public ImageData getImageData(ImageRequest request) {
        // 优先使用 prompt（Mermaid 代码），否则使用 keywords
        String mermaidCode = request.getEffectiveParam(true);
        return generateDiagramData(mermaidCode);
    }

    /**
     * 生成 Mermaid 图表数据
     *
     * @param mermaidCode Mermaid 代码
     * @return 图片字节数据，生成失败返回 null
     */
    public ImageData generateDiagramData(String mermaidCode) {
        if (mermaidCode == null || mermaidCode.trim().isEmpty()) {
            log.warn("Mermaid 代码为空");
            return null;
        }

        File tempInputFile = null;
        File tempOutputFile = null;

        try {
            // 创建临时输入文件
            tempInputFile = FileUtil.createTempFile("mermaid_input_", ".mmd", true);
            FileUtil.writeUtf8String(mermaidCode, tempInputFile);

            // 创建临时输出文件
            String outputExtension = "." + mermaidConfig.getOutputFormat();
            tempOutputFile = FileUtil.createTempFile("mermaid_output_", outputExtension, true);

            // 转换为图片
            convertMermaidToImage(tempInputFile, tempOutputFile);

            // Check the generated file.
            if (!tempOutputFile.exists() || tempOutputFile.length() == 0) {
                log.error("Mermaid CLI produced no output");
                return null;
            }

            // 读取图片字节数据
            byte[] imageBytes = FileUtil.readBytes(tempOutputFile);
            String mimeType = getMimeType(mermaidConfig.getOutputFormat());
            
            log.info("Mermaid 图表生成成功, size={} bytes", imageBytes.length);
            return ImageData.fromBytes(imageBytes, mimeType);

        } catch (Exception e) {
            log.error("Mermaid 图表生成异常", e);
            return null;
        } finally {
            // 清理临时文件
            if (tempInputFile != null) {
                FileUtil.del(tempInputFile);
            }
            if (tempOutputFile != null) {
                FileUtil.del(tempOutputFile);
            }
        }
    }

    /**
     * 根据输出格式获取 MIME 类型
     */
    private String getMimeType(String format) {
        return switch (format.toLowerCase()) {
            case "png" -> "image/png";
            case "svg" -> "image/svg+xml";
            case "pdf" -> "application/pdf";
            default -> "image/png";
        };
    }

    /**
     * 调用 Mermaid CLI 转换为图片
     */
    private void convertMermaidToImage(File inputFile, File outputFile) {
        try {
            String command = cliCommand();

            // Build the command line.
            String cmdLine = String.format("%s -i %s -o %s -b %s",
                    command,
                    inputFile.getAbsolutePath(),
                    outputFile.getAbsolutePath(),
                    mermaidConfig.getBackgroundColor()
            );

            // CLI 12 uses --size; older versions use --width or -w.
            if (mermaidConfig.getWidth() != null && mermaidConfig.getWidth() > 0) {
                String widthFlag = widthOption(command);
                if (widthFlag != null) {
                    cmdLine += " " + widthFlag + " " + mermaidConfig.getWidth();
                } else {
                    log.warn("当前 Mermaid CLI 未提供宽度参数，将使用默认尺寸");
                }
            }

            log.info("执行 Mermaid CLI 命令: {}", cmdLine);

            // Execute the command.
            String result = RuntimeUtil.execForStr(cmdLine);
            
            log.debug("Mermaid CLI 执行结果: {}", result);

        } catch (Exception e) {
            log.error("执行 Mermaid CLI 失败", e);
            throw new RuntimeException("Mermaid CLI 执行失败: " + e.getMessage(), e);
        }
    }

    @Override
    public ImageMethodEnum getMethod() {
        return ImageMethodEnum.MERMAID;
    }

    @Override
    public String getFallbackImage(int position) {
        return String.format(PICSUM_URL_TEMPLATE, position);
    }

    @Override
    public boolean isAvailable() {
        Boolean cached = cliAvailable;
        if (cached != null) {
            return cached;
        }

        synchronized (this) {
            if (cliAvailable == null) {
                cliAvailable = probeRenderer();
            }
            return cliAvailable;
        }
    }

    private boolean probeRenderer() {
        File inputFile = null;
        File outputFile = null;
        try {
            String command = cliCommand();
            String version = RuntimeUtil.execForStr(command + " --version");
            if (version == null || version.isBlank()) {
                return false;
            }
            log.info("Mermaid CLI 版本: {}", version);

            inputFile = FileUtil.createTempFile("mermaid_probe_input_", ".mmd", true);
            outputFile = FileUtil.createTempFile("mermaid_probe_output_",
                    "." + mermaidConfig.getOutputFormat(), true);
            FileUtil.writeUtf8String("flowchart LR\n  Start --> Finish", inputFile);
            convertMermaidToImage(inputFile, outputFile);
            boolean rendered = outputFile.exists() && outputFile.length() > 0;
            if (!rendered) {
                log.warn("Mermaid CLI 存在，但未能渲染测试图；请检查浏览器安装与 CLI 配置");
            }
            return rendered;
        } catch (Exception e) {
            log.warn("Mermaid 渲染器不可用: {}", e.getMessage());
            return false;
        } finally {
            if (inputFile != null) {
                FileUtil.del(inputFile);
            }
            if (outputFile != null) {
                FileUtil.del(outputFile);
            }
        }
    }

    private String cliCommand() {
        return SystemUtil.getOsInfo().isWindows() ? "mmdc.cmd" : mermaidConfig.getCliCommand();
    }

    private String widthOption(String command) {
        if (!widthOptionResolved) {
            synchronized (this) {
                if (!widthOptionResolved) {
                    try {
                        widthOption = resolveWidthOption(RuntimeUtil.execForStr(command + " --help"));
                    } catch (Exception e) {
                        log.debug("读取 Mermaid CLI 参数失败: {}", e.getMessage());
                    }
                    widthOptionResolved = true;
                }
            }
        }
        return widthOption;
    }

    static String resolveWidthOption(String helpOutput) {
        if (helpOutput == null) {
            return null;
        }
        if (helpOutput.contains("--size")) {
            return "--size";
        }
        if (helpOutput.contains("--width")) {
            return "--width";
        }
        return SHORT_WIDTH_OPTION.matcher(helpOutput).find() ? "-w" : null;
    }
}
