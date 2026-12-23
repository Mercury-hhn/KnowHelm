package com.example.learning.modules.classroom.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.teachingwrite.TeachingWriteService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestHeader;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.classroom.service.ClassroomService.ClassroomOverview;
import com.example.learning.modules.classroom.service.ClassroomService.MemberProfile;
import com.example.learning.common.util.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collection;
import java.util.List;

/**
 * 班级相关接口。
 */
@Slf4j
@RestController
@RequestMapping("/api/classes")
public class ClassroomController {

    private final ClassroomService classroomService;
    @Autowired private TeachingWriteService teachingWrites;

    public ClassroomController(ClassroomService classroomService) {
        this.classroomService = classroomService;
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping
    public ApiResponse<Classroom> create(@Valid @RequestBody CreateClassRequest req, Authentication authentication,
                                         @RequestHeader(value = "Idempotency-Key", required = false) String requestKey) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        Classroom classroom = requestKey == null
            ? classroomService.createClassroom(operatorId, isAdmin, req.teacherId(), req.name(), req.description())
            : teachingWrites.createClass(requestKey, operatorId, isAdmin, req.teacherId(), req.name(), req.description());
        log.info("[CLASS][CREATE] operator={} admin={} class={} teacher={}",
            operatorId, isAdmin, classroom.getId(), classroom.getTeacherId());
        return ApiResponse.ok(classroom);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/teaching")
    public ApiResponse<List<ClassroomOverview>> teaching(Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        List<ClassroomOverview> classrooms = isAdmin ? classroomService.listAllOverviews() : classroomService.listTeachingOverviews(operatorId);
        log.info("[CLASS][LIST-TEACHING] operator={} admin={} count={}", operatorId, isAdmin, classrooms.size());
        return ApiResponse.ok(classrooms);
    }

    @GetMapping("/learning")
    public ApiResponse<List<Classroom>> learning(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        List<Classroom> classrooms = classroomService.listByUser(userId);
        log.info("[CLASS][LIST-LEARNING] user={} count={}", userId, classrooms.size());
        return ApiResponse.ok(classrooms);
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/join")
    public ApiResponse<Classroom> join(@Valid @RequestBody JoinRequest req, Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        Classroom classroom = classroomService.joinByCode(userId, req.code(), SecurityUtils.currentRole(authentication));
        log.info("[CLASS][JOIN] user={} class={}", userId, classroom.getId());
        return ApiResponse.ok(classroom);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/{id}")
    public ApiResponse<Classroom> update(@PathVariable Long id,
                                         @Valid @RequestBody UpdateClassRequest req,
                                         Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        Classroom classroom = classroomService.updateClassroom(operatorId, isAdmin, id, req.teacherId(), req.name(), req.description());
        log.info("[CLASS][UPDATE] operator={} admin={} class={} teacher={}", operatorId, isAdmin, id, classroom.getTeacherId());
        return ApiResponse.ok(classroom);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        classroomService.deleteClassroom(operatorId, isAdmin, id);
        log.info("[CLASS][DELETE] operator={} admin={} class={}", operatorId, isAdmin, id);
        return ApiResponse.ok(null);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/{id}/members")
    public ApiResponse<List<MemberProfile>> members(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        List<MemberProfile> members = classroomService.listMemberProfiles(operatorId, isAdmin, id);
        log.info("[CLASS][MEMBERS] operator={} admin={} class={} count={}", operatorId, isAdmin, id, members.size());
        return ApiResponse.ok(members);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/{classId}/members")
    public ApiResponse<MemberProfile> addMember(@PathVariable Long classId,
                                                @Valid @RequestBody AddMemberRequest req,
                                                Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        MemberProfile profile = classroomService.addMember(operatorId, isAdmin, classId, req.userId(), req.role());
        log.info("[CLASS][ADD-MEMBER] operator={} class={} member={} role={} admin={}",
            operatorId, classId, req.userId(), req.role(), isAdmin);
        return ApiResponse.ok(profile);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @DeleteMapping("/{classId}/members/{memberId}")
    public ApiResponse<Void> removeMember(@PathVariable Long classId,
                                          @PathVariable Long memberId,
                                          Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        classroomService.removeMember(operatorId, isAdmin, classId, memberId);
        log.info("[CLASS][REMOVE-MEMBER] operator={} admin={} class={} member={}", operatorId, isAdmin, classId, memberId);
        return ApiResponse.ok(null);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/{classId}/members/{memberId}/nickname")
    public ApiResponse<MemberProfile> updateMemberNickname(@PathVariable Long classId,
                                                           @PathVariable Long memberId,
                                                           @Valid @RequestBody NicknameUpdateRequest req,
                                                           Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        MemberProfile profile = classroomService.updateMemberNickname(operatorId, isAdmin, classId, memberId, req.nickname());
        log.info("[CLASS][UPDATE-MEMBER-NICKNAME] operator={} class={} member={} admin={}", operatorId, classId, memberId, isAdmin);
        return ApiResponse.ok(profile);
    }




    public record CreateClassRequest(@NotBlank @Size(max = 50) String name,
                                     @Size(max = 255) String description,
                                     Long teacherId) {
    }

    public record JoinRequest(@NotBlank @Size(min = 6, max = 8) String code) {
    }

    public record UpdateClassRequest(@NotBlank @Size(max = 50) String name,
                                     @Size(max = 255) String description,
                                     Long teacherId) {
    }

    public record AddMemberRequest(Long userId, String role) {
    }

    public record NicknameUpdateRequest(@Size(max = 50) String nickname) {
    }
}
