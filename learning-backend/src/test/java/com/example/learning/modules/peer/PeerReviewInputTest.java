package com.example.learning.modules.peer;

import com.example.learning.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PeerReviewInputTest {
    @ParameterizedTest
    @ValueSource(strings = {"1.5", "2147483648", "null", "\"80\"", "{}", "-1"})
    void invalidScoresAreBusinessErrorsWithoutServiceCalls(String score) throws Exception {
        var service = mock(PeerReviewService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new PeerReviewController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/peer-review/5/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":9,\"score\":" + score + "}")
                .principal(authentication()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(service);
    }

    @Test void validIntegerInputUsesExistingEndpointAndPayload() throws Exception {
        var service = mock(PeerReviewService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new PeerReviewController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/peer-review/5/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":9,\"score\":80,\"comment\":\"feedback\"}")
                .principal(authentication()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        verify(service).submitReview(7L,5L,9L,80,"feedback");
    }

    @Test void rejectsStructuredOrOverlongCommentWithoutServiceCalls() throws Exception {
        var service = mock(PeerReviewService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new PeerReviewController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/peer-review/5/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":9,\"score\":80,\"comment\":{}}")
                .principal(authentication()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        mvc.perform(post("/api/peer-review/5/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":9,\"score\":80,\"comment\":\"" + "x".repeat(1001) + "\"}")
                .principal(authentication()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(service);
    }

    private static UsernamePasswordAuthenticationToken authentication() {
        var user = User.withUsername("7").password("").authorities("STUDENT").build();
        return new UsernamePasswordAuthenticationToken(user, "", user.getAuthorities());
    }
}
