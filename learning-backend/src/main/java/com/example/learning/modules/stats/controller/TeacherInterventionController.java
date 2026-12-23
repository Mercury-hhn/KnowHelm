package com.example.learning.modules.stats.controller;
import lombok.Data;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.stats.model.TeacherInterventionCopilotView;
import com.example.learning.modules.stats.service.TeacherInterventionCopilotService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/stats/teacher")
public class TeacherInterventionController {

    private final TeacherInterventionCopilotService teacherInterventionCopilotService;
    private final InnovationMetricService innovationMetricService;

    public TeacherInterventionController(TeacherInterventionCopilotService teacherInterventionCopilotService,
                                         InnovationMetricService innovationMetricService) {
        this.teacherInterventionCopilotService = teacherInterventionCopilotService;
        this.innovationMetricService = innovationMetricService;
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/copilot")
    public ApiResponse<TeacherInterventionCopilotView> copilot(
        @RequestParam(value = "start", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
        @RequestParam(value = "end", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
        @RequestParam(value = "limit", defaultValue = "4") int limit,
        Authentication authentication) {
        Long teacherId = SecurityUtils.currentUserId(authentication);
        TeacherInterventionCopilotView payload = teacherInterventionCopilotService.build(teacherId, start, end, limit);
        innovationMetricService.recordTeacherEvent(teacherId, "teacher_copilot", "view");
        return ApiResponse.ok(payload);
    }
}
