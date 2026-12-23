package com.example.learning.modules.work.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.model.AssignmentAuditPage;
import com.example.learning.modules.work.model.AssignmentAuditView;
import com.example.learning.modules.work.service.AssignmentAuditService;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.common.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/assignments")
@RequiredArgsConstructor
public class AssignmentAuditController {

    private final AssignmentService assignmentService;
    private final AssignmentAuditService assignmentAuditService;
    private final UserService userService;

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/{assignmentId}/audits")
    public ApiResponse<AssignmentAuditPage> listAudits(@PathVariable Long assignmentId,
                                                       @RequestParam(value = "submissionId", required = false) Long submissionId,
                                                       @RequestParam(value = "operatorId", required = false) Long operatorId,
                                                       @RequestParam(value = "page", defaultValue = "1") int page,
                                                       @RequestParam(value = "size", defaultValue = "10") int size,
                                                       Authentication authentication) {
        Long operator = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        var assignment = isAdmin
            ? assignmentService.loadAssignment(assignmentId)
            : assignmentService.assertAssignmentOwnedBy(operator, assignmentId);

        AssignmentAuditService.AssignmentAuditPage result =
            assignmentAuditService.query(assignmentId, submissionId, operatorId, page, size);

        Set<Long> operatorIds = result.records().stream()
            .map(AssignmentAudit::getOperatorId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Long, User> operatorMap = userService.findByIds(operatorIds).stream()
            .collect(Collectors.toMap(User::getId, user -> user));

        List<AssignmentAuditView> views = result.records().stream()
            .map(audit -> new AssignmentAuditView(
                audit.getId(),
                audit.getAssignmentId(),
                assignment.getCourseId(),
                assignment.getClassId(),
                audit.getSubmissionId(),
                audit.getOperatorId(),
                resolveUserName(operatorMap.get(audit.getOperatorId())),
                audit.getAction(),
                audit.getSource(),
                toInteger(audit.getBeforeScore()),
                toInteger(audit.getAfterScore()),
                audit.getMessage(),
                Boolean.TRUE.equals(audit.getAiUsed()),
                audit.getCreatedAt()
            ))
            .toList();

        AssignmentAuditPage pageResult = new AssignmentAuditPage(
            views,
            result.total(),
            result.page(),
            result.size()
        );
        return ApiResponse.ok(pageResult);
    }

    private Integer toInteger(BigDecimal value) {
        return value == null ? null : value.intValue();
    }

    private String resolveUserName(User user) {
        if (user == null) {
            return "-";
        }
        if (user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname();
        }
        return user.getUsername() != null ? user.getUsername() : String.valueOf(user.getId());
    }


}
