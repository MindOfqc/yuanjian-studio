package com.qc.template.service;

import com.qc.template.model.vo.DocumentReferenceVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 解析并总结本次文章创作使用的参考文档，不落盘保存原文件。
 */
public interface DocumentReferenceService {

    /**
     * 提取文本并生成参考摘要。
     */
    DocumentReferenceVO parse(MultipartFile file);
}
