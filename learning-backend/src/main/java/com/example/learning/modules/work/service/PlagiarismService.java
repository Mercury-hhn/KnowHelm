package com.example.learning.modules.work.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 防抄袭检测服务：基于字符 3-gram 的 Jaccard 相似度算法。
 * 不依赖外部嵌入服务，性能 O(n²) 但对常见班级作业规模可接受。
 */
@Slf4j
@Service
public class PlagiarismService {

    private static final int SHINGLE_SIZE = 3;
    private static final double FLAG_YELLOW = 0.65;
    private static final double FLAG_RED = 0.85;

    private final SubmissionMapper submissionMapper;
    private final JdbcTemplate jdbcTemplate;

    public PlagiarismService(SubmissionMapper submissionMapper, JdbcTemplate jdbcTemplate) {
        this.submissionMapper = submissionMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 提交时自动触发检测，只比对同一 assignment 的其他提交。
     */
    @Async
    public void checkOnSubmit(Long submissionId) {
        try {
            Submission current = submissionMapper.selectById(submissionId);
            if (current == null || current.getContent() == null || current.getContent().length() < 20) {
                return;
            }
            List<Submission> peers = submissionMapper.selectList(
                new LambdaQueryWrapper<Submission>()
                    .eq(Submission::getAssignmentId, current.getAssignmentId())
                    .ne(Submission::getId, submissionId));

            Set<String> currentShingles = shingles(current.getContent());
            double maxSim = 0;
            Long matchedId = null;
            List<Map<String, Object>> flags = new ArrayList<>();

            for (Submission peer : peers) {
                if (peer.getContent() == null || peer.getContent().isBlank()) continue;
                double sim = jaccard(currentShingles, shingles(peer.getContent()));
                if (sim > maxSim) {
                    maxSim = sim;
                    matchedId = peer.getId();
                }
                if (sim >= FLAG_YELLOW) {
                    flags.add(Map.of(
                        "submissionId", peer.getId(),
                        "userId", peer.getUserId(),
                        "similarity", sim,
                        "level", sim >= FLAG_RED ? "RED" : "YELLOW"
                    ));
                }
            }

            persistScore(submissionId, maxSim, flags);
            log.info("[PLAGIARISM] submission={} maxSim={} flags={}", submissionId, maxSim, flags.size());
        } catch (Exception ex) {
            log.warn("[PLAGIARISM] checkOnSubmit failed submission={} err={}", submissionId, ex.getMessage());
        }
    }

    /**
     * 教师手动触发：对某个作业的所有提交做全量两两比对。
     */
    public Map<String, Object> recomputeForAssignment(Long assignmentId) {
        List<Submission> submissions = submissionMapper.selectList(
            new LambdaQueryWrapper<Submission>().eq(Submission::getAssignmentId, assignmentId));

        if (submissions.size() < 2) {
            return Map.of("processed", submissions.size(), "pairs", 0, "flagged", 0);
        }

        List<Set<String>> allShingles = new ArrayList<>();
        for (Submission s : submissions) {
            allShingles.add(shingles(s.getContent() == null ? "" : s.getContent()));
        }

        int flagged = 0;
        int pairs = 0;
        for (int i = 0; i < submissions.size(); i++) {
            double maxSim = 0;
            List<Map<String, Object>> flags = new ArrayList<>();
            for (int j = 0; j < submissions.size(); j++) {
                if (i == j) continue;
                double sim = jaccard(allShingles.get(i), allShingles.get(j));
                if (j > i) pairs++;
                if (sim > maxSim) maxSim = sim;
                if (sim >= FLAG_YELLOW) {
                    flags.add(Map.of(
                        "submissionId", submissions.get(j).getId(),
                        "userId", submissions.get(j).getUserId(),
                        "similarity", sim,
                        "level", sim >= FLAG_RED ? "RED" : "YELLOW"
                    ));
                }
            }
            if (!flags.isEmpty()) flagged++;
            persistScore(submissions.get(i).getId(), maxSim, flags);
        }
        return Map.of(
            "processed", submissions.size(),
            "pairs", pairs,
            "flagged", flagged,
            "computedAt", LocalDateTime.now().toString()
        );
    }

    /**
     * 获取作业的查重报告：返回所有提交的得分与标记。
     */
    public List<Map<String, Object>> getReport(Long assignmentId) {
        String sql = "SELECT s.id, s.user_id, u.nickname, u.username, "
            + "COALESCE(s.plagiarism_score, 0) AS score, s.plagiarism_flags, s.created_at "
            + "FROM submission s LEFT JOIN users u ON u.id = s.user_id "
            + "WHERE s.assignment_id = ? ORDER BY COALESCE(s.plagiarism_score, 0) DESC";
        return jdbcTemplate.queryForList(sql, assignmentId);
    }

    private void persistScore(Long submissionId, double score, List<Map<String, Object>> flags) {
        try {
            String flagsJson = flags.isEmpty() ? null : toJson(flags);
            jdbcTemplate.update(
                "UPDATE submission SET plagiarism_score = ?, plagiarism_flags = ?::jsonb, plagiarism_checked_at = ? WHERE id = ?",
                score, flagsJson, LocalDateTime.now(), submissionId);
        } catch (Exception ex) {
            log.warn("[PLAGIARISM] persist failed id={} err={}", submissionId, ex.getMessage());
        }
    }

    private Set<String> shingles(String text) {
        Set<String> result = new HashSet<>();
        if (text == null) return result;
        String normalized = text.replaceAll("\\s+", " ").toLowerCase();
        if (normalized.length() < SHINGLE_SIZE) {
            result.add(normalized);
            return result;
        }
        for (int i = 0; i <= normalized.length() - SHINGLE_SIZE; i++) {
            result.add(normalized.substring(i, i + SHINGLE_SIZE));
        }
        return result;
    }

    private double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 0;
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        return union.isEmpty() ? 0 : (double) intersection.size() / union.size();
    }

    private String toJson(List<Map<String, Object>> list) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(list);
        } catch (Exception e) {
            return "[]";
        }
    }
}
