package com.example.learning.modules.learn;

import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.learn.controller.StudySessionController;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.service.StudySessionService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class StudySessionControllerContractTest {
    @Test void malformedStatusIsBusinessErrorAndTerminalStateIsReturnedUnchanged() throws Exception {
        StudySessionService service = mock(StudySessionService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new StudySessionController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        var user = User.withUsername("1").password("unused").authorities("STUDENT").build();
        var principal = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
        mvc.perform(put("/api/study-sessions/100/finish").principal(principal)
            .contentType("application/json").content("{\"status\":\"not-a-state\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(service);
        StudySession terminal = new StudySession(); terminal.setId(100L);
        terminal.setStatus(StudySessionStatus.TIMEOUT); terminal.setDurationSeconds(60);
        when(service.finishSession(eq(1L), eq(100L), isNull(), eq(StudySessionStatus.COMPLETED))).thenReturn(terminal);
        mvc.perform(put("/api/study-sessions/100/finish").principal(principal)
            .contentType("application/json").content("{\"status\":\"completed\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.sessionId").value(100))
            .andExpect(jsonPath("$.data.status").value("TIMEOUT"))
            .andExpect(jsonPath("$.data.durationSeconds").value(60));
    }
}
