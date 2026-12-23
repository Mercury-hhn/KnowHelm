package com.example.learning.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.service.LearnService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
public class AssistantSessionService {

    private static final int MAX_MESSAGES = 200;

    private final AssistantSessionMapper sessionMapper;
    private final AssistantSessionMessageMapper messageMapper;
    private final LearnService learnService;
    private final AiModelInvoker invoker;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final JdbcTemplate jdbcTemplate;
    private final AssistantEvidenceSupport assistantEvidenceSupport;
    private AssistantReferenceResolverService referenceResolverService;

    public AssistantSessionService(AssistantSessionMapper sessionMapper,
                                   AssistantSessionMessageMapper messageMapper,
                                   LearnService learnService,
                                   AiModelInvoker invoker,
                                   CourseMapper courseMapper,
                                   SectionMapper sectionMapper,
                                   ResourceMapper resourceMapper,
                                   JdbcTemplate jdbcTemplate,
                                   AssistantEvidenceSupport assistantEvidenceSupport) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.learnService = learnService;
        this.invoker = invoker;
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
        this.resourceMapper = resourceMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.assistantEvidenceSupport = assistantEvidenceSupport;
    }

    @Autowired(required = false)
    public void setReferenceResolverService(AssistantReferenceResolverService referenceResolverService) {
        this.referenceResolverService = referenceResolverService;
    }

    public List<AiController.AssistantSessionSummary> listSessions(Long userId) {
        return sessionMapper.selectList(new LambdaQueryWrapper<AssistantSession>()
                .eq(AssistantSession::getUserId, userId)
                .isNull(AssistantSession::getDeletedAt)
                .orderByDesc(AssistantSession::getUpdatedAt)
                .orderByDesc(AssistantSession::getId))
            .stream()
            .map(this::toSummary)
            .toList();
    }

    public List<AiController.AssistantSessionSummary> listTrashedSessions(Long userId) {
        return sessionMapper.selectList(new LambdaQueryWrapper<AssistantSession>()
                .eq(AssistantSession::getUserId, userId)
                .isNotNull(AssistantSession::getDeletedAt)
                .orderByDesc(AssistantSession::getDeletedAt)
                .orderByDesc(AssistantSession::getId))
            .stream()
            .map(this::toSummary)
            .toList();
    }

    public AiController.AssistantSessionDetail getSession(Long userId, Long sessionId) {
        AssistantSession session = loadOwnedSession(userId, sessionId);
        List<AiController.AssistantSessionMessagePayload> messages = messageMapper.selectList(
                new LambdaQueryWrapper<AssistantSessionMessage>()
                    .eq(AssistantSessionMessage::getSessionId, sessionId)
                    .orderByAsc(AssistantSessionMessage::getCreatedAt)
                    .orderByAsc(AssistantSessionMessage::getId))
            .stream()
            .map(this::toMessagePayload)
            .toList();
        return toDetail(session, messages);
    }

    @Transactional
    public AiController.AssistantSessionDetail createSession(Long userId,
                                                             AiController.AssistantSessionSaveRequest request) {
        validateCourseAccess(userId, request.courseId());
        LocalDateTime now = LocalDateTime.now();
        AssistantSession session = new AssistantSession();
        session.setUserId(userId);
        session.setCourseId(request.courseId());
        session.setTitle(normalizeTitle(request.title(), request.courseId()));
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        sessionMapper.insert(session);
        List<AiController.AssistantSessionMessagePayload> messages =
            replaceMessages(session, request.messages(), now);
        return toDetail(session, messages);
    }

    @Transactional
    public AiController.AssistantSessionDetail updateSession(Long userId,
                                                             Long sessionId,
                                                             AiController.AssistantSessionSaveRequest request) {
        AssistantSession session = sessionMapper.lockOwned(sessionId, userId);
        if (session == null) throw new BizException(404, "对话不存在");
        validateCourseAccess(userId, request.courseId());
        session.setCourseId(request.courseId());
        session.setTitle(normalizeTitle(request.title(), request.courseId()));
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        // A metadata-only update must not rewrite the append-only durable turn transcript.
        // Explicit messages (used by the legacy editor/clear-history action) retain the
        // replace contract; omitted messages only update session metadata.
        List<AiController.AssistantSessionMessagePayload> messages = request.messages() == null
            ? loadMessages(session.getId())
            : replaceMessages(session, request.messages(), session.getUpdatedAt());
        return toDetail(session, messages);
    }

    @Transactional
    public void deleteSession(Long userId, Long sessionId) {
        AssistantSession session = sessionMapper.lockOwnedAny(sessionId, userId);
        if (session == null) {
            session = sessionMapper.lockOwned(sessionId, userId);
        }
        if (session == null) {
            throw new BizException(404, "对话不存在");
        }
        messageMapper.delete(new LambdaQueryWrapper<AssistantSessionMessage>()
            .eq(AssistantSessionMessage::getSessionId, sessionId));
        sessionMapper.deleteById(sessionId);
    }

    @Transactional
    public void softDeleteSession(Long userId, Long sessionId) {
        AssistantSession session = sessionMapper.lockOwned(sessionId, userId);
        if (session == null) {
            throw new BizException(404, "对话不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        session.setDeletedAt(now);
        session.setUpdatedAt(now);
        sessionMapper.updateById(session);
        if (jdbcTemplate != null) {
            try {
                jdbcTemplate.update(
                    "DELETE FROM ai_assistant_turn WHERE session_id = ? AND status = 'RUNNING'",
                    sessionId
                );
            } catch (Exception ignored) {
                // H2 lightweight tests without ai_assistant_turn table
            }
        }
    }

    @Transactional
    public AiController.AssistantSessionSummary restoreSession(Long userId, Long sessionId) {
        AssistantSession session = sessionMapper.lockOwnedAny(sessionId, userId);
        if (session == null || session.getDeletedAt() == null) {
            throw new BizException(404, "回收站中未找到该对话");
        }
        session.setDeletedAt(null);
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        return toSummary(session);
    }

    @Transactional
    public void permanentlyDeleteSession(Long userId, Long sessionId) {
        deleteSession(userId, sessionId);
    }

    public List<AssistantReferenceResolverService.ReferenceItem> getPinnedRefs(Long userId, Long sessionId) {
        AssistantSession session = loadOwnedSession(userId, sessionId);
        return parsePinnedRefs(session.getPinnedRefsJson());
    }

    @Transactional
    public List<AssistantReferenceResolverService.ReferenceItem> updatePinnedRefs(
            Long userId,
            Long sessionId,
            List<AssistantReferenceResolverService.ReferenceItem> refs) {
        AssistantSession session = sessionMapper.lockOwned(sessionId, userId);
        if (session == null) {
            throw new BizException(404, "对话不存在");
        }
        List<AssistantReferenceResolverService.ReferenceItem> safeRefs = refs == null ? List.of() : refs;
        if (safeRefs.size() > AssistantReferenceResolverService.MAX_REFS) {
            throw new BizException(400, "最多钉选 " + AssistantReferenceResolverService.MAX_REFS + " 条参考资料");
        }
        List<AssistantReferenceResolverService.ReferenceItem> normalized = safeRefs;
        if (referenceResolverService != null && !safeRefs.isEmpty()) {
            AssistantReferenceResolverService.ResolvedContext resolved =
                referenceResolverService.resolve(userId, session.getCourseId(), null, safeRefs, List.of());
            normalized = resolved.normalizedRefs().stream()
                .map(r -> new AssistantReferenceResolverService.ReferenceItem(r.type(), r.refId(), true, r.title()))
                .toList();
        }
        String json = referenceResolverService != null ? referenceResolverService.toJson(normalized) : "[]";
        session.setPinnedRefsJson(json);
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        return normalized;
    }

    private List<AssistantReferenceResolverService.ReferenceItem> parsePinnedRefs(String raw) {
        if (referenceResolverService == null || !StringUtils.hasText(raw)) {
            return List.of();
        }
        return referenceResolverService.parsePinnedRefs(raw);
    }

    private AssistantSession loadOwnedSession(Long userId, Long sessionId) {
        AssistantSession session = sessionMapper.selectById(sessionId);
        if (session == null || !userId.equals(session.getUserId()) || session.getDeletedAt() != null) {
            throw new BizException(404, "对话不存在");
        }
        return session;
    }

    private void validateCourseAccess(Long userId, Long courseId) {
        if (courseId == null) {
            return;
        }
        if (courseMapper.selectById(courseId) == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!learnService.enrolled(userId, courseId)) {
            throw new BizException(403, "未报名该课程");
        }
    }

    private String normalizeTitle(String title, Long courseId) {
        if (StringUtils.hasText(title)) {
            String trimmed = title.trim();
            return trimmed.length() > 120 ? trimmed.substring(0, 120) : trimmed;
        }
        if (courseId != null) {
            Course course = courseMapper.selectById(courseId);
            if (course != null && StringUtils.hasText(course.getTitle())) {
                String courseTitle = course.getTitle().trim();
                return courseTitle.length() > 120 ? courseTitle.substring(0, 120) : courseTitle;
            }
        }
        return "新对话";
    }

    private List<AiController.AssistantSessionMessagePayload> replaceMessages(AssistantSession session,
                                                                              List<AiController.AssistantSessionMessagePayload> messages,
                                                                              LocalDateTime fallbackTime) {
        Long sessionId = session.getId();
        messageMapper.delete(new LambdaQueryWrapper<AssistantSessionMessage>()
            .eq(AssistantSessionMessage::getSessionId, sessionId));
        List<AiController.AssistantSessionMessagePayload> normalized = normalizeMessages(
            session, messages, fallbackTime);
        normalized.forEach((payload) -> {
            AssistantSessionMessage message = new AssistantSessionMessage();
            message.setSessionId(sessionId);
            message.setRole("assistant".equalsIgnoreCase(payload.role()) ? "assistant" : "user");
            message.setContent(payload.content());
            message.setEvidence(assistantEvidenceSupport.toJson(payload.evidence()));
            message.setCreatedAt(payload.timestamp() == null ? fallbackTime : payload.timestamp());
            messageMapper.insertJsonb(message);
        });
        return normalized;
    }

    private List<AiController.AssistantSessionMessagePayload> loadMessages(Long sessionId) {
        return messageMapper.selectList(new LambdaQueryWrapper<AssistantSessionMessage>()
                .eq(AssistantSessionMessage::getSessionId, sessionId)
                .orderByAsc(AssistantSessionMessage::getCreatedAt)
                .orderByAsc(AssistantSessionMessage::getId))
            .stream()
            .map(this::toMessagePayload)
            .toList();
    }

    private List<AiController.AssistantSessionMessagePayload> normalizeMessages(AssistantSession session,
                                                                                List<AiController.AssistantSessionMessagePayload> messages,
                                                                                LocalDateTime fallbackTime) {
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }
        return messages.stream()
            .filter(item -> item != null && StringUtils.hasText(item.content()))
            .map(item -> new AiController.AssistantSessionMessagePayload(
                "assistant".equalsIgnoreCase(item.role()) ? "assistant" : "user",
                item.content().trim(),
                item.timestamp() == null ? fallbackTime : item.timestamp(),
                normalizeEvidence(session, item.evidence())))
            .limit(MAX_MESSAGES)
            .toList();
    }

    private List<EvidenceItem> normalizeEvidence(AssistantSession session, List<EvidenceItem> evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return List.of();
        }
        return evidence.stream()
            .map(item -> normalizeEvidenceItem(session, item))
            .filter(Objects::nonNull)
            .toList();
    }

    private AiController.AssistantSessionSummary toSummary(AssistantSession session) {
        Long count = messageMapper.selectCount(new LambdaQueryWrapper<AssistantSessionMessage>()
            .eq(AssistantSessionMessage::getSessionId, session.getId()));
        return new AiController.AssistantSessionSummary(
            session.getId(),
            session.getCourseId(),
            session.getTitle(),
            session.getCreatedAt(),
            session.getUpdatedAt(),
            count == null ? 0 : count.intValue(),
            session.getDeletedAt());
    }

    private AiController.AssistantSessionDetail toDetail(AssistantSession session,
                                                         List<AiController.AssistantSessionMessagePayload> messages) {
        return new AiController.AssistantSessionDetail(
            session.getId(),
            session.getCourseId(),
            session.getTitle(),
            session.getCreatedAt(),
            session.getUpdatedAt(),
            messages,
            parsePinnedRefs(session.getPinnedRefsJson()));
    }

    private AiController.AssistantSessionMessagePayload toMessagePayload(AssistantSessionMessage message) {
        return new AiController.AssistantSessionMessagePayload(
            message.getRole(),
            message.getContent(),
            message.getCreatedAt(),
            validateEvidence(assistantEvidenceSupport.fromJson(message.getEvidence())),
            message.getTurnId());
    }

    private List<EvidenceItem> validateEvidence(List<EvidenceItem> evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return List.of();
        }
        return evidence.stream().map(this::validateEvidenceItem).toList();
    }

    private EvidenceItem validateEvidenceItem(EvidenceItem item) {
        if (item == null) {
            return null;
        }
        if (item.resourceId() != null && resourceMapper.selectById(item.resourceId()) == null) {
            return new EvidenceItem(item.type(), item.sourceId(), item.title(), item.snippet(), item.source(),
                item.courseId(), item.sectionId(), item.resourceId(), item.documentId(), false, "RESOURCE_MISSING",
                item.evidenceId(), item.pageNumber(), item.timestampSeconds(), item.figures());
        }
        if (item.sectionId() != null && sectionMapper.selectById(item.sectionId()) == null) {
            return new EvidenceItem(item.type(), item.sourceId(), item.title(), item.snippet(), item.source(),
                item.courseId(), item.sectionId(), item.resourceId(), item.documentId(), false, "SECTION_MISSING",
                item.evidenceId(), item.pageNumber(), item.timestampSeconds(), item.figures());
        }
        if (item.documentId() != null && !documentExists(item.documentId())) {
            return new EvidenceItem(item.type(), item.sourceId(), item.title(), item.snippet(), item.source(),
                item.courseId(), item.sectionId(), item.resourceId(), item.documentId(), false, "DOCUMENT_MISSING",
                item.evidenceId(), item.pageNumber(), item.timestampSeconds(), item.figures());
        }
        if ("knowledge_entity".equals(item.type())) {
            Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_entity WHERE id = ? AND course_id = ?",
                Integer.class, item.sourceId(), item.courseId());
            if (count == null || count == 0) {
                return new EvidenceItem(item.type(), item.sourceId(), item.title(), item.snippet(), item.source(),
                    item.courseId(), item.sectionId(), item.resourceId(), item.documentId(), false, "KNOWLEDGE_ENTITY_MISSING",
                    item.evidenceId(), item.pageNumber(), item.timestampSeconds(), item.figures());
            }
        }
        return new EvidenceItem(item.type(), item.sourceId(), item.title(), item.snippet(), item.source(),
            item.courseId(), item.sectionId(), item.resourceId(), item.documentId(), true, null,
            item.evidenceId(), item.pageNumber(), item.timestampSeconds(), item.figures());
    }

    private EvidenceItem normalizeEvidenceItem(AssistantSession session, EvidenceItem item) {
        EvidenceItem validated = validateEvidenceItem(item);
        if (validated == null) {
            return null;
        }
        if (validated.courseId() != null && session.getCourseId() != null
            && !validated.courseId().equals(session.getCourseId())) {
            return new EvidenceItem(validated.type(), validated.sourceId(), validated.title(),
                validated.snippet(), validated.source(), validated.courseId(), validated.sectionId(),
                validated.resourceId(), validated.documentId(), false, "COURSE_MISMATCH", validated.evidenceId());
        }
        if (validated.sectionId() != null) {
            Section section = sectionMapper.selectById(validated.sectionId());
            if (section != null && session.getCourseId() != null
                && !session.getCourseId().equals(section.getCourseId())) {
                return new EvidenceItem(validated.type(), validated.sourceId(), validated.title(),
                    validated.snippet(), validated.source(), validated.courseId(), validated.sectionId(),
                    validated.resourceId(), validated.documentId(), false, "SECTION_COURSE_MISMATCH", validated.evidenceId());
            }
        }
        if (validated.resourceId() != null) {
            Resource resource = resourceMapper.selectById(validated.resourceId());
            if (resource != null && session.getCourseId() != null
                && !session.getCourseId().equals(resource.getCourseId())) {
                return new EvidenceItem(validated.type(), validated.sourceId(), validated.title(),
                    validated.snippet(), validated.source(), validated.courseId(), validated.sectionId(),
                    validated.resourceId(), validated.documentId(), false, "RESOURCE_COURSE_MISMATCH", validated.evidenceId());
            }
        }
        return validated;
    }

    private boolean documentExists(Long documentId) {
        if (documentId == null) {
            return false;
        }
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document WHERE id = ?", Integer.class, documentId);
        return count != null && count > 0;
    }
}
