package com.example.learning.modules.work;

import com.example.learning.ai.AiService;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.controller.AssignmentController;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.PlagiarismService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssignmentSubmissionAttachmentCleanupTest {
    private static final String ATTACHMENT_URL = "/files/2026-10-04/submission.pdf";

    private final AssignmentService service = mock(AssignmentService.class);
    private final FileStorageService storage = mock(FileStorageService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AssignmentController(
        service, storage, mock(AiService.class), mock(UserService.class), mock(PlagiarismService.class),
        mock(org.springframework.context.ApplicationEventPublisher.class)))
        .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void deletesStoredAttachmentWhenSubmissionFails() throws Exception {
        when(storage.store(any())).thenReturn(storedFile());
        when(service.submit(eq(9L), eq(7L), eq("answer"), eq(ATTACHMENT_URL)))
            .thenThrow(new BizException(403, "无权提交该作业"));

        submit().andExpect(status().isOk()).andExpect(jsonPath("$.code").value(403));

        verify(storage).deleteByUrl(ATTACHMENT_URL);
    }

    @Test
    void keepsStoredAttachmentWhenSubmissionSucceeds() throws Exception {
        when(storage.store(any())).thenReturn(storedFile());
        Submission saved = new Submission();
        saved.setId(42L);
        when(service.submit(eq(9L), eq(7L), eq("answer"), eq(ATTACHMENT_URL))).thenReturn(saved);

        submit().andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));

        verify(storage, never()).deleteByUrl(anyString());
    }

    private org.springframework.test.web.servlet.ResultActions submit() throws Exception {
        var user = User.withUsername("7").password("").authorities("STUDENT").build();
        return mvc.perform(multipart("/api/submissions")
            .file(new MockMultipartFile("attachment", "submission.pdf", "application/pdf", "pdf".getBytes()))
            .param("assignmentId", "9")
            .param("content", "answer")
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .principal(new UsernamePasswordAuthenticationToken(user, "", user.getAuthorities())));
    }

    private FileStorageService.StoredFile storedFile() {
        return new FileStorageService.StoredFile(ATTACHMENT_URL, "2026-10-04/submission.pdf", 3, "pdf", "submission.pdf");
    }
}
