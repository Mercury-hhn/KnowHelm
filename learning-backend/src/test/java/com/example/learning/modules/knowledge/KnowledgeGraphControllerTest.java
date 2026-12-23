package com.example.learning.modules.knowledge;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.knowledge.controller.KnowledgeGraphController;
import com.example.learning.modules.knowledge.service.KnowledgeGraphAuthorizationService;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeGraphControllerTest {

    @Test
    void extractAssetDoesNotCallExtractorWhenAssetAuthorizationFails() {
        KnowledgeGraphService graphService = mock(KnowledgeGraphService.class);
        KnowledgeAssetService assetService = mock(KnowledgeAssetService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<KnowledgeAssetService> assetProvider = mock(ObjectProvider.class);
        when(assetProvider.getIfAvailable()).thenReturn(assetService);
        when(assetService.loadAuthorizedAssetText(42L, 7L, 100L, false))
            .thenThrow(new BizException(403, "无权限使用该知识资产"));
        KnowledgeGraphAuthorizationService authorizationService = mock(KnowledgeGraphAuthorizationService.class);

        KnowledgeGraphController controller = new KnowledgeGraphController(graphService, assetProvider, authorizationService);
        Authentication authentication = new UsernamePasswordAuthenticationToken(
            new User("100", "N/A", List.of(new SimpleGrantedAuthority("TEACHER"))),
            null,
            List.of(new SimpleGrantedAuthority("TEACHER"))
        );

        BizException ex = assertThrows(BizException.class,
            () -> controller.extractAssetEntities(new KnowledgeGraphController.ExtractAssetRequest(7L, 42L), authentication));

        assertEquals(403, ex.getCode());
        verify(graphService, never()).extractEntities(eq(7L), anyString());
    }

    @Test
    void constructorRejectsMissingAuthorizationService() {
        KnowledgeGraphService graphService = mock(KnowledgeGraphService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<KnowledgeAssetService> assetProvider = mock(ObjectProvider.class);

        assertThrows(NullPointerException.class,
            () -> new KnowledgeGraphController(graphService, assetProvider, null));
    }

    @Test
    void getGraphDataDoesNotCallServiceWhenCourseAuthorizationFails() {
        KnowledgeGraphService graphService = mock(KnowledgeGraphService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<KnowledgeAssetService> assetProvider = mock(ObjectProvider.class);
        KnowledgeGraphAuthorizationService authorizationService = mock(KnowledgeGraphAuthorizationService.class);
        Authentication authentication = new UsernamePasswordAuthenticationToken(
            new User("101", "N/A", List.of(new SimpleGrantedAuthority("TEACHER"))),
            null,
            List.of(new SimpleGrantedAuthority("TEACHER"))
        );
        doThrow(new AccessDeniedException("denied"))
            .when(authorizationService)
            .assertCanReadCourse(authentication, 7L);

        KnowledgeGraphController controller = new KnowledgeGraphController(graphService, assetProvider, authorizationService);

        assertThrows(AccessDeniedException.class, () -> controller.getGraphData(7L, authentication));
        verify(graphService, never()).getGraphData(7L);
    }
}
