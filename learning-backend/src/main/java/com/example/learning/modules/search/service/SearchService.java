package com.example.learning.modules.search.service;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.search.mapper.SearchMapper;
import com.example.learning.modules.search.model.SearchResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class SearchService {
    private static final Set<String> SEARCH_ROLES = Set.of("STUDENT", "TEACHER", "ADMIN");
    private final SearchMapper searchMapper;

    public SearchService(SearchMapper searchMapper) {
        this.searchMapper = searchMapper;
    }

    @Transactional(readOnly = true)
    public List<SearchResult> search(Long userId, String role, String query, int limit) {
        if (userId == null || role == null || !SEARCH_ROLES.contains(role)) {
            throw new BizException(403, "无权使用全局搜索");
        }
        String keyword = query == null ? "" : query.trim();
        if (keyword.length() > 100) {
            throw new BizException(400, "搜索关键词不能超过100个字符");
        }
        if (limit < 1) {
            throw new BizException(400, "搜索条数必须为正整数");
        }
        if (keyword.isEmpty()) {
            return List.of();
        }
        int perTypeLimit = Math.min(limit, 10);
        String pattern = "%" + keyword.replace("!", "!!").replace("%", "!%")
            .replace("_", "!_") + "%";
        boolean admin = "ADMIN".equals(role);
        boolean teacher = "TEACHER".equals(role);
        List<SearchResult> results = new ArrayList<>(perTypeLimit * 5);
        results.addAll(searchMapper.courses(userId, admin, teacher, pattern, perTypeLimit));
        results.addAll(searchMapper.assignments(userId, admin, teacher, "STUDENT".equals(role), pattern, perTypeLimit));
        results.addAll(searchMapper.discussions(userId, admin, teacher, pattern, perTypeLimit));
        List<SearchResult> sessions = searchMapper.assistantSessions(userId, pattern, perTypeLimit);
        if (sessions != null) {
            results.addAll(sessions);
        }
        List<SearchResult> assets = searchMapper.savedAssets(userId, pattern, perTypeLimit);
        if (assets != null) {
            results.addAll(assets);
        }
        return List.copyOf(results);
    }
}
