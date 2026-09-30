package com.qc.template.model.dto.article;

import com.qc.template.common.PageRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;

/**
 * 查询文章请求
 *
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class ArticleQueryRequest extends PageRequest implements Serializable {

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 状态
     */
    private String status;

    /**
     * 关键字（匹配标题/副标题/选题）
     */
    private String keyword;

    /**
     * 创建时间下限（含）
     */
    private String startTime;

    /**
     * 创建时间上限（含）
     */
    private String endTime;

    private static final long serialVersionUID = 1L;
}
