package com.example.learning.modules.learn.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.ai.AiController;
import com.example.learning.ai.EvidenceChainService;
import com.example.learning.ai.EvidenceItem;
import com.example.learning.ai.AiService;
import com.example.learning.ai.JsonUtils;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.example.learning.modules.learn.model.WrongQuestionExplainView;
import com.example.learning.modules.learn.model.WrongQuestionStatsView;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.List;
import java.util.Objects;

/**
 * 错题本服务
 */
@Service
public class WrongQuestionService {

    private final WrongQuestionMapper wrongQuestionMapper;

    private final KnowledgeMasteryService knowledgeMasteryService;

    private final EvidenceChainService evidenceChainService;

    @Autowired(required = false)
    private AiService aiService;

    @Autowired(required = false)
    private CourseMapper courseMapper;

    @Autowired(required = false)
    private EnrollMapper enrollMapper;

    @Autowired(required = false)
    private UserService userService;

    public WrongQuestionService(WrongQuestionMapper wrongQuestionMapper,
                                KnowledgeMasteryService knowledgeMasteryService,
                                ObjectProvider<EvidenceChainService> evidenceChainServiceProvider) {
        this.wrongQuestionMapper = wrongQuestionMapper;
        this.knowledgeMasteryService = knowledgeMasteryService;
        this.evidenceChainService = evidenceChainServiceProvider.getIfAvailable();
    }

    /**
     * 获取用户错题列表
     */
    public List<WrongQuestion> listByUser(Long userId, Long courseId, Boolean masteredOnly) {
        LambdaQueryWrapper<WrongQuestion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WrongQuestion::getUserId, userId);
        
        if (courseId != null) {
            wrapper.eq(WrongQuestion::getCourseId, courseId);
        }
        if (masteredOnly != null) {
            wrapper.eq(WrongQuestion::getMastered, masteredOnly);
        }
        
        wrapper.orderByDesc(WrongQuestion::getCreatedAt);
        return wrongQuestionMapper.selectList(wrapper);
    }

    /**
     * 获取复习模式题目（随机未掌握题目）
     */
    public List<WrongQuestion> getReviewQuestions(Long userId, int count) {
        return wrongQuestionMapper.findUnmasteredRandom(userId, count);
    }

    /**
     * 添加错题
     */
    @Transactional
    public WrongQuestion addWrongQuestion(Long userId, Long courseId, Long assignmentId,
                                           String questionContent, String correctAnswer, 
                                           String userAnswer) {
        if (courseId != null) {
            assertCourseAccessible(userId, courseId);
        }
        // 检查是否已存在相同题目
        LambdaQueryWrapper<WrongQuestion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WrongQuestion::getUserId, userId)
               .eq(WrongQuestion::getQuestionContent, questionContent);
        WrongQuestion exist = wrongQuestionMapper.selectOne(wrapper);
        
        if (exist != null) {
            // 更新已有记录
            exist.setUserAnswer(userAnswer);
            exist.setMastered(false);
            exist.setReviewCount(exist.getReviewCount() + 1);
            wrongQuestionMapper.updateById(exist);
            return exist;
        }

        // 创建新记录
        WrongQuestion wq = new WrongQuestion();
        wq.setUserId(userId);
        wq.setCourseId(courseId);
        wq.setAssignmentId(assignmentId);
        wq.setQuestionContent(questionContent);
        wq.setCorrectAnswer(correctAnswer);
        wq.setUserAnswer(userAnswer);
        wq.setMastered(false);
        wq.setReviewCount(0);
        wq.setCreatedAt(LocalDateTime.now());
        wrongQuestionMapper.insert(wq);
        knowledgeMasteryService.recordWrongQuestionAdded(wq);
        return wq;
    }

    /**
     * 标记为已掌握/未掌握
     */
    @Transactional
    public void updateMastered(Long userId, Long questionId, boolean mastered) {
        WrongQuestion wq = wrongQuestionMapper.selectById(questionId);
        if (wq == null || !wq.getUserId().equals(userId)) {
            throw new BizException(404, "错题不存在");
        }
        // P1-02: 状态未变化时幂等返回，防止重复点击“已掌握”无限刷高知识点掌握度
        if (Boolean.valueOf(mastered).equals(wq.getMastered())) {
            return;
        }

        wq.setMastered(mastered);
        wq.setLastReviewedAt(LocalDateTime.now());
        wq.setReviewCount(wq.getReviewCount() + 1);
        wrongQuestionMapper.updateById(wq);
        knowledgeMasteryService.recordWrongQuestionMastery(wq, mastered);
    }

    /**
     * 删除错题
     */
    @Transactional
    public void delete(Long userId, Long questionId) {
        WrongQuestion wq = wrongQuestionMapper.selectById(questionId);
        if (wq == null || !wq.getUserId().equals(userId)) {
            throw new BizException(404, "错题不存在");
        }
        wrongQuestionMapper.deleteById(questionId);
    }

    /**
     * AI 解析错题
     */
    public WrongQuestionExplainView explainQuestion(Long userId, Long questionId) {
        WrongQuestion wq = wrongQuestionMapper.selectById(questionId);
        if (wq == null || !wq.getUserId().equals(userId)) {
            throw new BizException(404, "错题不存在");
        }
        if (wq.getCourseId() != null) {
            assertCourseAccessible(userId, wq.getCourseId());
        }

        // 如果已有解析，直接返回
        if (wq.getExplanation() != null && !wq.getExplanation().isBlank()) {
            return new WrongQuestionExplainView(wq.getExplanation(), collectWrongQuestionEvidence(userId, wq));
        }

        // 调用 AI 生成解析
        if (aiService == null) {
            throw new BizException(503, "AI 服务不可用");
        }

        String prompt = String.format("""
            请帮我分析这道错题：
            
            【题目】
            %s
            
            【正确答案】
            %s
            
            【用户答案】
            %s
            
            请从以下几个方面进行分析：
            1. 为什么用户的答案是错误的
            2. 正确答案的解题思路
            3. 相关知识点总结
            4. 类似题目的解题技巧
            
            请用简洁明了的语言回答，帮助学生理解和掌握这个知识点。
            """, 
            wq.getQuestionContent(),
            wq.getCorrectAnswer() != null ? wq.getCorrectAnswer() : "未提供",
            wq.getUserAnswer() != null ? wq.getUserAnswer() : "未作答"
        );

        AiController.AssistantChatResponse response = aiService.assistantChatWithSources(
            userId,
            wq.getCourseId(),
            prompt,
            null
        );
        String explanation = response.answer();
        
        // 保存解析
        wq.setExplanation(explanation);
        wrongQuestionMapper.updateById(wq);
        
        return new WrongQuestionExplainView(explanation, response.evidence());
    }

    private List<EvidenceItem> collectWrongQuestionEvidence(Long userId, WrongQuestion wq) {
        if (evidenceChainService == null || wq == null) {
            return List.of();
        }
        String query = String.join(" ",
            safeText(wq.getQuestionContent()),
            safeText(wq.getCorrectAnswer()),
            safeText(wq.getUserAnswer())
        ).trim();
        return evidenceChainService.collectCourseEvidence(wq.getCourseId(), userId, query);
    }

    private String safeText(String value) {
        return value == null ? "" : value;
    }

    /**
     * AI 出相似题
     */
    public Map<String, String> generateSimilarQuestion(Long userId, Long questionId) {
        WrongQuestion wq = wrongQuestionMapper.selectById(questionId);
        if (wq == null || !wq.getUserId().equals(userId)) {
            throw new BizException(404, "错题不存在");
        }
        if (wq.getCourseId() != null) {
            assertCourseAccessible(userId, wq.getCourseId());
        }
        if (aiService == null) {
            throw new BizException(503, "AI 服务不可用");
        }
        String prompt = String.format("""
            请根据以下错题，生成一道相似的练习题（同类型、同难度），并给出答案和解析。

            【原题】
            %s

            【正确答案】
            %s

            请严格按照以下 JSON 格式输出，不要有任何多余内容：
            {
              "question": "题目内容",
              "answer": "答案",
              "explanation": "解题思路和解析"
            }
            """,
            wq.getQuestionContent(),
            wq.getCorrectAnswer() != null ? wq.getCorrectAnswer() : "未提供"
        );

        String raw = aiService.assistantChat(userId, wq.getCourseId(), prompt, null);
        Map<String, Object> parsed = JsonUtils.parseJson(raw);
        Map<String, String> result = new java.util.LinkedHashMap<>();
        result.put("question", parsed.getOrDefault("question", "").toString());
        result.put("answer", parsed.getOrDefault("answer", "").toString());
        result.put("explanation", parsed.getOrDefault("explanation", "").toString());
        return result;
    }

    private void assertCourseAccessible(Long userId, Long courseId) {
        if (courseId == null || courseMapper == null) {
            return;
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "关联课程不存在");
        }
        String role = null;
        if (userService != null) {
            User user = userService.findById(userId).orElse(null);
            role = user != null ? user.getRole() : null;
        }
        if ("ADMIN".equalsIgnoreCase(role)) {
            return;
        }
        if ("TEACHER".equalsIgnoreCase(role) && Objects.equals(course.getTeacherId(), userId)) {
            return;
        }
        if (!"STUDENT".equalsIgnoreCase(role) && !"TEACHER".equalsIgnoreCase(role)) {
            throw new BizException(403, "当前账号角色无权访问课程知识库");
        }
        if (!Objects.equals(course.getStatus(), 1)) {
            throw new BizException(403, "课程未发布或已下架，无权访问该课程错题知识库");
        }
        if (enrollMapper != null) {
            Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                .eq(Enroll::getUserId, userId)
                .eq(Enroll::getCourseId, courseId));
            if (enrolled == null || enrolled == 0) {
                throw new BizException(403, "未选修该课程，无权关联或解析该课程错题");
            }
        }
    }

    /**
     * 获取错题统计
     */
    public WrongQuestionStatsView getStats(Long userId) {
        Long total = wrongQuestionMapper.selectCount(
            new LambdaQueryWrapper<WrongQuestion>().eq(WrongQuestion::getUserId, userId)
        );
        Long unmastered = wrongQuestionMapper.countUnmastered(userId);
        Long mastered = total - unmastered;
        long masteryRate = total > 0 ? Math.round((double) mastered / total * 100) : 0;
        return new WrongQuestionStatsView(total, mastered, unmastered, masteryRate);
    }
}
