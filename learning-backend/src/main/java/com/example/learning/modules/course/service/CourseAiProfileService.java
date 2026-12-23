package com.example.learning.modules.course.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.CourseAiProfile;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseAiProfileMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 课程 AI 角色配置服务。
 */
@Service
@RequiredArgsConstructor
public class CourseAiProfileService {

    private final CourseAiProfileMapper profileMapper;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;

    /**
     * 查询当前课程的 AI 配置，如不存在则基于课程信息生成草稿（不落库）。
     */
    public CourseAiProfile loadDraft(Long courseId, Long operatorId, boolean isAdmin) {
        Course course = requireCourse(courseId);
        ensurePermission(course, operatorId, isAdmin);
        CourseAiProfile existing = findByCourseId(courseId);
        if (existing != null) {
            return existing;
        }
        List<Section> sections = fetchSections(courseId);
        return generateDraft(course, sections);
    }

    /**
     * 保存或更新课程 AI 配置。
     */
    @Transactional
    public CourseAiProfile saveProfile(Long courseId,
                                       Long operatorId,
                                       boolean isAdmin,
                                       CourseAiProfile payload) {
        Course course = requireCourse(courseId);
        ensurePermission(course, operatorId, isAdmin);
        CourseAiProfile existing = findByCourseId(courseId);
        if (existing == null) {
            payload.setId(null);
            payload.setCourseId(courseId);
            if (payload.getEnabled() == null) {
                payload.setEnabled(Boolean.FALSE);
            }
            payload.setCreatedAt(LocalDateTime.now());
            profileMapper.insert(payload);
            return payload;
        }
        merge(existing, payload);
        profileMapper.updateById(existing);
        return existing;
    }

    /**
     * 删除课程 AI 配置，恢复到未启用状态。
     */
    @Transactional
    public void deleteProfile(Long courseId, Long operatorId, boolean isAdmin) {
        Course course = requireCourse(courseId);
        ensurePermission(course, operatorId, isAdmin);
        CourseAiProfile existing = findByCourseId(courseId);
        if (existing != null) {
            profileMapper.deleteById(existing.getId());
        }
    }

    /**
     * 根据课程标签与章节自动生成一份草稿并写回数据库。
     * 已存在的手动配置字段（如 personaName、personaDescription 等）不会被覆盖。
     */
    @Transactional
    public CourseAiProfile syncFromCourse(Long courseId, Long operatorId, boolean isAdmin) {
        Course course = requireCourse(courseId);
        ensurePermission(course, operatorId, isAdmin);
        List<Section> sections = fetchSections(courseId);
        CourseAiProfile draft = generateDraft(course, sections);

        CourseAiProfile existing = findByCourseId(courseId);
        if (existing == null) {
            draft.setEnabled(Boolean.FALSE);
            profileMapper.insert(draft);
            return draft;
        }
        // 仅在缺省时覆盖人设字段，知识大纲等每次刷新
        if (!StringUtils.hasText(existing.getPersonaName())) {
            existing.setPersonaName(draft.getPersonaName());
        }
        if (!StringUtils.hasText(existing.getPersonaDescription())) {
            existing.setPersonaDescription(draft.getPersonaDescription());
        }
        if (!StringUtils.hasText(existing.getTone())) {
            existing.setTone(draft.getTone());
        }
        if (existing.getExpertiseLevel() == null) {
            existing.setExpertiseLevel(draft.getExpertiseLevel());
        }
        if (existing.getFriendlinessLevel() == null) {
            existing.setFriendlinessLevel(draft.getFriendlinessLevel());
        }
        if (existing.getCitationPreference() == null) {
            existing.setCitationPreference(draft.getCitationPreference());
        }
        existing.setKnowledgeOutline(draft.getKnowledgeOutline());
        existing.setResponseGuidelines(draft.getResponseGuidelines());
        existing.setSampleQuestions(draft.getSampleQuestions());
        profileMapper.updateById(existing);
        return existing;
    }

    private CourseAiProfile findByCourseId(Long courseId) {
        return profileMapper.selectOne(new LambdaQueryWrapper<CourseAiProfile>()
            .eq(CourseAiProfile::getCourseId, courseId));
    }

    private Course requireCourse(Long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        return course;
    }

    private void ensurePermission(Course course, Long operatorId, boolean isAdmin) {
        if (operatorId == null) {
            throw new BizException(401, "未登录或会话已过期");
        }
        if (!isAdmin && !Objects.equals(course.getTeacherId(), operatorId)) {
            throw new BizException(403, "无权操作该课程 AI 配置");
        }
    }

    private List<Section> fetchSections(Long courseId) {
        return sectionMapper.selectList(new LambdaQueryWrapper<Section>()
            .eq(Section::getCourseId, courseId)
            .orderByAsc(Section::getSort));
    }

    private CourseAiProfile generateDraft(Course course, List<Section> sections) {
        CourseAiProfile profile = new CourseAiProfile();
        profile.setCourseId(course.getId());
        profile.setEnabled(Boolean.FALSE);
        profile.setPersonaName(course.getTitle() + "智能助教");
        String description = StringUtils.hasText(course.getDescription())
            ? course.getDescription()
            : "围绕课程主题提供重点讲解、作业辅导与复习建议。";
        profile.setPersonaDescription(description);
        profile.setTone("专业且亲和，鼓励式反馈");
        profile.setExpertiseLevel(85);
        profile.setFriendlinessLevel(70);
        profile.setCitationPreference(60);

        String tagLine = StringUtils.hasText(course.getTags())
            ? "标签：" + course.getTags().replace(",", " / ")
            : "";
        String sectionOutline = sections.isEmpty()
            ? "暂无章节，可聚焦课程简介中的核心知识点。"
            : sections.stream()
                .map(section -> "- " + section.getTitle())
                .collect(Collectors.joining("\n"));

        StringBuilder outline = new StringBuilder();
        outline.append("课程名称：").append(course.getTitle()).append("\n");
        if (StringUtils.hasText(tagLine)) {
            outline.append(tagLine).append("\n");
        }
        outline.append("课程简介：").append(description).append("\n");
        outline.append("重点章节：\n").append(sectionOutline);
        profile.setKnowledgeOutline(outline.toString());

        profile.setResponseGuidelines("""
1. 回答时引用课程章节或知识点，必要时给出步骤或例子；
2. 结尾给出行动建议或复习提示；
3. 如遇超出课程范围的问题，先阐明边界再提供延伸建议；
4. 引用他人观点或资料时说明来源。""");

        String sampleQuestions = sections.stream()
            .limit(3)
            .map(section -> "· " + section.getTitle() + " 的核心概念有哪些？")
            .collect(Collectors.joining("\n"));
        if (!sections.isEmpty()) {
            sampleQuestions = sampleQuestions + "\n· 如何结合本章知识点准备课堂测验？";
        } else {
            sampleQuestions = """
· 本课程的学习重点是什么？
· 如何规划 7 天复习安排？
· 作业提交前需要重点检查哪些内容？""";
        }
        profile.setSampleQuestions(sampleQuestions);
        return profile;
    }

    private void merge(CourseAiProfile target, CourseAiProfile payload) {
        if (payload.getEnabled() != null) {
            target.setEnabled(payload.getEnabled());
        }
        if (payload.getPersonaName() != null) {
            target.setPersonaName(payload.getPersonaName());
        }
        if (payload.getPersonaDescription() != null) {
            target.setPersonaDescription(payload.getPersonaDescription());
        }
        if (payload.getTone() != null) {
            target.setTone(payload.getTone());
        }
        if (payload.getExpertiseLevel() != null) {
            target.setExpertiseLevel(payload.getExpertiseLevel());
        }
        if (payload.getFriendlinessLevel() != null) {
            target.setFriendlinessLevel(payload.getFriendlinessLevel());
        }
        if (payload.getCitationPreference() != null) {
            target.setCitationPreference(payload.getCitationPreference());
        }
        if (payload.getKnowledgeOutline() != null) {
            target.setKnowledgeOutline(payload.getKnowledgeOutline());
        }
        if (payload.getResponseGuidelines() != null) {
            target.setResponseGuidelines(payload.getResponseGuidelines());
        }
        if (payload.getSampleQuestions() != null) {
            target.setSampleQuestions(payload.getSampleQuestions());
        }
    }
}

