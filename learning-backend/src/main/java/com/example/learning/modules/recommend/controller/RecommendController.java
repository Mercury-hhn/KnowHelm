package com.example.learning.modules.recommend.controller;

import com.example.learning.ai.AiService;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.recommend.RecommendService;
import com.example.learning.modules.recommend.model.CourseSummary;
import com.example.learning.modules.recommend.model.RerankRequest;
import com.example.learning.common.util.SecurityUtils;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 推荐接口：提供首页推荐与 AI 重排功能。
 */
@Slf4j
@RestController
@RequestMapping("/api")
public class RecommendController {

    private final RecommendService recommendService;
    private final AiService aiService;

    public RecommendController(RecommendService recommendService, AiService aiService) {
        this.recommendService = recommendService;
        this.aiService = aiService;
    }


    /**
     * Published hot/tag discovery and latest courses. personal aliases latest;
     * it does not represent personalized ranking. Identity comes only from authentication.
     */
    @GetMapping("/recommend/home")
    public ApiResponse<Map<String, List<CourseSummary>>> home(Authentication authentication, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        Long userId = SecurityUtils.currentUserId(authentication);
        Map<String, List<CourseSummary>> data = recommendService.home(userId);
        int total = data.values().stream().mapToInt(list -> list == null ? 0 : list.size()).sum();
        log.info("[RECOMMEND][HOME] user={} groups={} totalItems={}", userId, data.keySet(), total);
        return ApiResponse.ok(data);
    }

    /**
     * AI 重排接口。
     */
    @PostMapping("/ai/recommend/rerank")
    public ApiResponse<List<CourseSummary>> rerank(@RequestBody RerankRequest request,
                                                   Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        List<CourseSummary> candidates = request == null || request.candidates() == null
            ? List.of()
            : request.candidates();
        String scene = request == null ? null : request.sceneOrDefault();
        log.info("[RECOMMEND][RERANK] user={} scene={} candidates={}", userId, scene, candidates.size());
        return ApiResponse.ok(aiService.rerank(userId, scene, candidates));
    }
}
