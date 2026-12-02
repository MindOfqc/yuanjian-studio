package com.qc.template.controller;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.qc.template.annotation.AuthCheck;
import com.qc.template.common.BaseResponse;
import com.qc.template.common.ResultUtils;
import com.qc.template.constant.UserConstant;
import com.qc.template.exception.BusinessException;
import com.qc.template.exception.ErrorCode;
import com.qc.template.model.entity.AgentLog;
import com.qc.template.service.AgentLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Set;

@RestController
@RequestMapping("/admin/agent-logs")
@RequiredArgsConstructor
public class AgentLogController {
    private final AgentLogService agentLogService;
    private static final Set<String> STATUSES = Set.of("SUCCESS", "FAILED", "RUNNING");

    @GetMapping
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Page<AgentLog>> list(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {
        if (page < 1 || page > 100000 || pageSize < 1 || pageSize > 100
                || (status != null && !STATUSES.contains(status))
                || (startTime != null && endTime != null && startTime.isAfter(endTime))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "日志筛选条件无效");
        }
        // Avoid returning potentially sensitive prompts and input/output payloads.
        QueryWrapper query = QueryWrapper.create()
                .select("id", "taskId", "agentName", "startTime", "endTime", "durationMs", "status", "errorMessage", "createTime")
                .orderBy("createTime", false).orderBy("id", false);
        if (status != null) query.eq("status", status);
        if (startTime != null) query.ge("createTime", startTime);
        if (endTime != null) query.le("createTime", endTime);
        return ResultUtils.success(agentLogService.page(Page.of(page, pageSize), query));
    }
}
