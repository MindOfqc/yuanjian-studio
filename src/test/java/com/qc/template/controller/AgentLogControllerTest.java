package com.qc.template.controller;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.qc.template.annotation.AuthCheck;
import com.qc.template.constant.UserConstant;
import com.qc.template.exception.BusinessException;
import com.qc.template.model.entity.AgentLog;
import com.qc.template.service.AgentLogService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AgentLogControllerTest {
    private final AgentLogService service = mock(AgentLogService.class);
    private final AgentLogController controller = new AgentLogController(service);

    @Test
    void rejectsInvalidFiltersBeforeQuery() {
        LocalDateTime now = LocalDateTime.now();
        assertThrows(BusinessException.class, () -> controller.list(0, 20, null, null, null));
        assertThrows(BusinessException.class, () -> controller.list(1, 101, null, null, null));
        assertThrows(BusinessException.class, () -> controller.list(1, 20, "OTHER", null, null));
        assertThrows(BusinessException.class, () -> controller.list(1, 20, null, now, now.minusSeconds(1)));
        verifyNoInteractions(service);
    }

    @Test
    void acceptsValidFiltersAndRequiresAdmin() throws Exception {
        Page<AgentLog> result = Page.of(1, 20);
        when(service.page(any(Page.class), any(QueryWrapper.class))).thenReturn(result);
        assertSame(result, controller.list(1, 20, "FAILED", LocalDateTime.now().minusDays(1), LocalDateTime.now()).getData());
        assertEquals(UserConstant.ADMIN_ROLE, AgentLogController.class
                .getMethod("list", long.class, long.class, String.class, LocalDateTime.class, LocalDateTime.class)
                .getAnnotation(AuthCheck.class).mustRole());
        verify(service).page(any(Page.class), any(QueryWrapper.class));
    }
}
