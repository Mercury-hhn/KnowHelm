package com.example.learning.modules.learn;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.learn.controller.KnowledgeMasteryController;
import com.example.learning.modules.learn.model.KnowledgeMasteryCourseView;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KnowledgeMasteryControllerTest {

    @Test
    void courseMasteryDelegatesToService() {
        KnowledgeMasteryService service = mock(KnowledgeMasteryService.class);
        KnowledgeMasteryCourseView payload = new KnowledgeMasteryCourseView(5L, 2, 1, 50d, List.of());
        when(service.getCourseMastery(3L, 5L)).thenReturn(payload);

        KnowledgeMasteryController controller = new KnowledgeMasteryController(service);
        var authentication = new UsernamePasswordAuthenticationToken(
            new User("3", "N/A", AuthorityUtils.createAuthorityList("STUDENT")),
            "N/A",
            AuthorityUtils.createAuthorityList("STUDENT")
        );

        ApiResponse<KnowledgeMasteryCourseView> response = controller.courseMastery(5L, authentication);

        assertThat(response.getData()).isEqualTo(payload);
    }
}
