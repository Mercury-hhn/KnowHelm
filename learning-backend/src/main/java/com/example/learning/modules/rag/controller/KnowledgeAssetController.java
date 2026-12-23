package com.example.learning.modules.rag.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.rag.model.KnowledgeAssetView;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
@RequestMapping("/api/knowledge-assets")
public class KnowledgeAssetController {

    private final KnowledgeAssetService knowledgeAssetService;

    public KnowledgeAssetController(KnowledgeAssetService knowledgeAssetService) {
        this.knowledgeAssetService = knowledgeAssetService;
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping
    public ApiResponse<List<KnowledgeAssetView>> listAssets(@RequestParam(required = false) Long courseId,
                                                            @RequestParam(required = false) Long resourceId,
                                                            @RequestParam(required = false) Long podcastId,
                                                            @RequestParam(required = false) Long ownerId,
                                                            Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean admin = SecurityUtils.isAdmin(authentication);
        return ApiResponse.ok(knowledgeAssetService.listAssets(courseId, resourceId, podcastId, ownerId, operatorId, admin));
    }
}
