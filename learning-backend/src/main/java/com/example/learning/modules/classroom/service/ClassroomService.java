package com.example.learning.modules.classroom.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 班级相关业务。
 */
@Service
public class ClassroomService {

    private static final Set<String> STUDENT_ROLES = Set.of("STUDENT");

    private final ClassroomMapper classroomMapper;
    private final ClassMemberMapper classMemberMapper;
    private final AssignmentMapper assignmentMapper;
    private final UserService userService;

    public ClassroomService(ClassroomMapper classroomMapper,
                            ClassMemberMapper classMemberMapper,
                            AssignmentMapper assignmentMapper,
                            UserService userService) {
        this.classroomMapper = classroomMapper;
        this.classMemberMapper = classMemberMapper;
        this.assignmentMapper = assignmentMapper;
        this.userService = userService;
    }

    /**
     * 教师创建班级，并生成唯一加入码。
     */
    @Transactional
    public Classroom createClassroom(Long teacherId, String name, String description) {
        return createClassroom(teacherId, false, null, name, description);
    }

    @Transactional
    public Classroom createClassroom(Long operatorId, boolean isAdmin, Long teacherId, String name, String description) {
        Long resolvedTeacherId = isAdmin && teacherId != null ? teacherId : operatorId;
        if (isAdmin) {
            requireTeacherUser(resolvedTeacherId);
        }
        Classroom classroom = new Classroom();
        classroom.setName(name);
        classroom.setDescription(description);
        classroom.setTeacherId(resolvedTeacherId);
        classroom.setCreatedAt(LocalDateTime.now());
        classroom.setCode(generateCode());
        classroomMapper.insert(classroom);

        // 将教师加入班级成员。
        ClassMember teacherMember = new ClassMember();
        teacherMember.setClassId(classroom.getId());
        teacherMember.setUserId(resolvedTeacherId);
        teacherMember.setRole("TEACHER");
        teacherMember.setJoinedAt(LocalDateTime.now());
        classMemberMapper.insert(teacherMember);
        return classroom;
    }

    /**
     * 教师查看自己创建的班级列表。
     */
    public List<Classroom> listTeaching(Long teacherId) {
        return classroomMapper.selectList(new LambdaQueryWrapper<Classroom>().eq(Classroom::getTeacherId, teacherId));
    }

    public List<Classroom> listAll() {
        return classroomMapper.selectList(new LambdaQueryWrapper<Classroom>().orderByDesc(Classroom::getCreatedAt));
    }

    public List<ClassroomOverview> listTeachingOverviews(Long teacherId) {
        return toOverviews(listTeaching(teacherId));
    }

    public List<ClassroomOverview> listAllOverviews() {
        return toOverviews(listAll());
    }

    public List<ClassroomOverview> toOverviews(List<Classroom> classrooms) {
        if (classrooms == null || classrooms.isEmpty()) {
            return List.of();
        }

        // PERF-02 FIX: Batch load counts to avoid N+1 queries
        Set<Long> classIds = classrooms.stream()
            .map(Classroom::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        // Batch load member counts
        Map<Long, Long> memberCounts = classMemberMapper.selectList(
            new LambdaQueryWrapper<ClassMember>()
                .in(ClassMember::getClassId, classIds)
        ).stream()
            .collect(Collectors.groupingBy(
                ClassMember::getClassId,
                Collectors.counting()
            ));

        // Batch load course counts via assignments
        Map<Long, Long> courseCounts = assignmentMapper.selectList(
            new LambdaQueryWrapper<Assignment>()
                .in(Assignment::getClassId, classIds)
                .isNotNull(Assignment::getCourseId)
        ).stream()
            .collect(Collectors.groupingBy(
                Assignment::getClassId,
                Collectors.mapping(
                    Assignment::getCourseId,
                    Collectors.collectingAndThen(
                        Collectors.toSet(),
                        set -> (long) set.size()
                    )
                )
            ));

        // Build overviews with batched data
        return classrooms.stream()
            .map(classroom -> toOverviewWithCounts(
                classroom,
                memberCounts.getOrDefault(classroom.getId(), 0L),
                courseCounts.getOrDefault(classroom.getId(), 0L)
            ))
            .toList();
    }

    private ClassroomOverview toOverview(Classroom classroom) {
        Long classId = classroom.getId();
        Long memberCount = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
            .eq(ClassMember::getClassId, classId));
        long courseCount = assignmentMapper.selectList(new LambdaQueryWrapper<Assignment>()
                .eq(Assignment::getClassId, classId)
                .isNotNull(Assignment::getCourseId))
            .stream()
            .map(Assignment::getCourseId)
            .filter(Objects::nonNull)
            .distinct()
            .count();
        return toOverviewWithCounts(classroom, memberCount == null ? 0L : memberCount, courseCount);
    }

    private ClassroomOverview toOverviewWithCounts(Classroom classroom, Long memberCount, Long courseCount) {
        return new ClassroomOverview(
            classroom.getId(),
            classroom.getName(),
            classroom.getCode(),
            classroom.getCode(),
            classroom.getDescription(),
            classroom.getTeacherId(),
            classroom.getCreatedAt(),
            memberCount == null ? 0L : memberCount,
            courseCount == null ? 0L : courseCount
        );
    }

    /**
     * 根据加入码加入班级。
     */
    @Transactional
    public Classroom joinByCode(Long userId, String code, String currentRole) {
        Classroom classroom = classroomMapper.selectOne(new LambdaQueryWrapper<Classroom>().eq(Classroom::getCode, code));
        if (classroom == null) {
            throw new BizException(404, "加入码无效");
        }
        ClassMember existing = classMemberMapper.selectOne(new LambdaQueryWrapper<ClassMember>()
            .eq(ClassMember::getClassId, classroom.getId())
            .eq(ClassMember::getUserId, userId));
        if (existing != null) {
            return classroom;
        }
        if (!STUDENT_ROLES.contains(currentRole)) {
            throw new BizException(403, "仅学生可以使用加入码加入班级");
        }
        ClassMember member = new ClassMember();
        member.setClassId(classroom.getId());
        member.setUserId(userId);
        member.setRole("STUDENT");
        member.setJoinedAt(LocalDateTime.now());
        classMemberMapper.insert(member);
        return classroom;
    }

    /**
     * 获取用户参与的所有班级。
     */
    public List<Classroom> listByUser(Long userId) {
        List<ClassMember> memberships = classMemberMapper.selectList(new LambdaQueryWrapper<ClassMember>()
            .eq(ClassMember::getUserId, userId));
        if (memberships.isEmpty()) {
            return List.of();
        }
        List<Long> classIds = memberships.stream().map(ClassMember::getClassId).distinct().collect(Collectors.toCollection(ArrayList::new));
        return classIds.isEmpty() ? List.of() : classroomMapper.selectBatchIds(classIds);
    }

    /**
     * 列出班级成员。
     */
    public List<ClassMember> listMembers(Long classId) {
        return classMemberMapper.selectList(new LambdaQueryWrapper<ClassMember>().eq(ClassMember::getClassId, classId));
    }

    public List<MemberProfile> listMemberProfiles(Long classId) {
        return listMemberProfilesInternal(classId, false);
    }

    private List<MemberProfile> listMemberProfilesInternal(Long classId, boolean includeRawPii) {
        List<ClassMember> members = listMembers(classId);
        if (members.isEmpty()) {
            return List.of();
        }
        Collection<Long> userIds = members.stream().map(ClassMember::getUserId).collect(Collectors.toSet());
        List<User> users = userService.findByIds(userIds);
        var userMap = users.stream().collect(Collectors.toMap(User::getId, user -> user));
        return members.stream().map(member -> toMemberProfile(member, userMap.get(member.getUserId()), includeRawPii)).toList();
    }

    public List<MemberProfile> listMemberProfiles(Long operatorId, boolean isAdmin, Long classId) {
        Classroom classroom = resolveClassroomForOperator(operatorId, classId, isAdmin);
        return listMemberProfilesInternal(classroom.getId(), isAdmin);
    }

    @Transactional
    public MemberProfile addMember(Long operatorId, boolean isAdmin, Long classId, Long userId, String role) {
        Classroom classroom = resolveClassroomForOperator(operatorId, classId, isAdmin);
        if (userId == null) {
            throw new BizException(400, "成员用户 ID 不能为空");
        }
        User user = userService.findById(userId).orElseThrow(() -> new BizException(404, "用户不存在"));
        if (!isAdmin && !"STUDENT".equalsIgnoreCase(user.getRole())) {
            throw new BizException(403, "教师仅可将学生账号加入班级");
        }
        ClassMember existing = classMemberMapper.selectOne(new LambdaQueryWrapper<ClassMember>()
            .eq(ClassMember::getClassId, classroom.getId())
            .eq(ClassMember::getUserId, userId));
        if (existing != null) {
            return toMemberProfile(existing, user, isAdmin);
        }

        String normalizedRole = role == null || role.isBlank() ? "STUDENT" : role.toUpperCase();
        if (!Set.of("STUDENT", "TEACHER", "ASSISTANT").contains(normalizedRole)) {
            throw new BizException(400, "不支持的成员角色");
        }
        if (!isAdmin && !"STUDENT".equals(normalizedRole)) {
            throw new BizException(403, "仅管理员可设置非学生角色");
        }

        ClassMember member = new ClassMember();
        member.setClassId(classroom.getId());
        member.setUserId(userId);
        member.setRole(normalizedRole);
        member.setJoinedAt(LocalDateTime.now());
        classMemberMapper.insert(member);
        return toMemberProfile(member, user, isAdmin);
    }

    @Transactional
    public MemberProfile updateMemberNickname(Long operatorId, boolean isAdmin, Long classId, Long memberId, String nickname) {
        Classroom classroom = resolveClassroomForOperator(operatorId, classId, isAdmin);
        ClassMember member = classMemberMapper.selectById(memberId);
        if (member == null || !Objects.equals(member.getClassId(), classroom.getId())) {
            throw new BizException(404, "班级成员不存在");
        }
        if (!isAdmin && "TEACHER".equalsIgnoreCase(member.getRole()) && !Objects.equals(member.getUserId(), operatorId)) {
            throw new BizException(403, "无法修改其他教师备注名");
        }
        User user = userService.findById(member.getUserId())
            .orElseThrow(() -> new BizException(404, "用户不存在"));
        if (!isAdmin && !Objects.equals(member.getUserId(), operatorId)
            && !"STUDENT".equalsIgnoreCase(user.getRole())) {
            throw new BizException(403, "无法修改非学生用户的班级备注名");
        }
        String normalizedRemark = nickname == null ? "" : nickname.trim();
        if (normalizedRemark.isEmpty()) {
            throw new BizException(400, "成员备注名不能为空");
        }
        if (normalizedRemark.length() > 64) {
            throw new BizException(400, "成员备注名长度不能超过 64 个字符");
        }
        member.setRemarkName(normalizedRemark);
        classMemberMapper.updateById(member);
        return toMemberProfile(member, user, isAdmin);
    }

    public record MemberProfile(Long id,
                                Long classId,
                                Long userId,
                                String role,
                                LocalDateTime joinedAt,
                                String nickname,
                                String username,
                                String email,
                                String phone) {
    }

    public record ClassroomOverview(Long id,
                                    String name,
                                    String code,
                                    String inviteCode,
                                    String description,
                                    Long teacherId,
                                    LocalDateTime createdAt,
                                    Long memberCount,
                                    Long courseCount) {
    }

    /**
     * 班级编辑
     */
    @Transactional
    public Classroom updateClassroom(Long teacherId, Long classId, String name, String description) {
        return updateClassroom(teacherId, false, classId, null, name, description);
    }

    @Transactional
    public Classroom updateClassroom(Long operatorId, boolean isAdmin, Long classId, Long teacherId, String name, String description) {
        Classroom classroom = resolveClassroomForOperator(operatorId, classId, isAdmin);
        classroom.setName(name);
        classroom.setDescription(description);
        if (isAdmin && teacherId != null && !Objects.equals(teacherId, classroom.getTeacherId())) {
            requireTeacherUser(teacherId);
            classroom.setTeacherId(teacherId);
            ensureTeacherMember(classroom.getId(), teacherId);
        }
        classroomMapper.updateById(classroom);
        return classroom;
    }

    /**
     * 删除班级并清理成员与作业引用
     */
    @Transactional
    public void deleteClassroom(Long teacherId, Long classId) {
        deleteClassroom(teacherId, false, classId);
    }

    @Transactional
    public void deleteClassroom(Long operatorId, boolean isAdmin, Long classId) {
        Classroom classroom = resolveClassroomForOperator(operatorId, classId, isAdmin);
        doDeleteClassroom(classroom.getId());
    }

    /**
     * 管理员删除班级（跳过归属校验）。
     */
    @Transactional
    public void deleteClassroom(Long classId) {
        Classroom classroom = loadClassroom(classId);
        doDeleteClassroom(classroom.getId());
    }

    private void doDeleteClassroom(Long classId) {
        // P1-05: 禁止删除仍有关联作业的班级，避免静默清空 class_id 导致专属作业暴露为全课程公开作业
        Long boundAssignments = assignmentMapper.selectCount(
            new LambdaQueryWrapper<com.example.learning.modules.work.entity.Assignment>()
                .eq(com.example.learning.modules.work.entity.Assignment::getClassId, classId)
        );
        if (boundAssignments != null && boundAssignments > 0) {
            throw new BizException(409, "该班级仍存在关联作业，请先删除或处理关联作业后再删除班级");
        }
        classMemberMapper.delete(new LambdaQueryWrapper<ClassMember>().eq(ClassMember::getClassId, classId));
        classroomMapper.deleteById(classId);
    }

    /**
     * 移除班级成员。
     */
    @Transactional
    public void removeMember(Long teacherId, Long classId, Long memberId) {
        removeMember(teacherId, false, classId, memberId);
    }

    @Transactional
    public void removeMember(Long operatorId, boolean isAdmin, Long classId, Long memberId) {
        Classroom classroom = resolveClassroomForOperator(operatorId, classId, isAdmin);
        ClassMember member = classMemberMapper.selectById(memberId);
        if (member == null || !Objects.equals(member.getClassId(), classroom.getId())) {
            throw new BizException(404, "班级成员不存在");
        }
        if ("TEACHER".equalsIgnoreCase(member.getRole())
            && Objects.equals(member.getUserId(), classroom.getTeacherId())) {
            throw new BizException(400, "请先更换负责教师后再移除当前教师");
        }
        if (!isAdmin && "TEACHER".equalsIgnoreCase(member.getRole())) {
            throw new BizException(400, "无法从班级移除教师");
        }
        classMemberMapper.deleteById(member.getId());
    }


    public Classroom loadOwnedClassroom(Long teacherId, Long classId) {
        if (classId == null) {
            throw new BizException(400, "班级 ID 不能为空");
        }
        Classroom classroom = classroomMapper.selectOne(new LambdaQueryWrapper<Classroom>()
            .eq(Classroom::getId, classId)
            .eq(Classroom::getTeacherId, teacherId));
        if (classroom == null) {
            throw new BizException(404, "班级不存在");
        }
        return classroom;
    }

    /** Returns null only for a deleted result; an existing unauthorized result still rejects. */
    public Classroom findManagedClassroom(Long classId, Long operatorId, boolean isAdmin) {
        if (classroomMapper.selectById(classId) == null) return null;
        return resolveClassroomForOperator(operatorId, classId, isAdmin);
    }

    public Classroom resolveClassroomForOperator(Long operatorId, Long classId, boolean isAdmin) {
        if (isAdmin) {
            return loadClassroom(classId);
        }
        return loadOwnedClassroom(operatorId, classId);
    }

    private Classroom loadClassroom(Long classId) {
        if (classId == null) {
            throw new BizException(400, "班级 ID 不能为空");
        }
        Classroom classroom = classroomMapper.selectById(classId);
        if (classroom == null) {
            throw new BizException(404, "班级不存在");
        }
        return classroom;
    }

    private MemberProfile toMemberProfile(ClassMember member, User user, boolean includeRawPii) {
        String displayNickname = member.getRemarkName() != null && !member.getRemarkName().isBlank()
            ? member.getRemarkName()
            : (user != null ? user.getNickname() : null);
        String rawEmail = user != null ? user.getEmail() : null;
        String rawPhone = user != null ? user.getPhone() : null;
        return new MemberProfile(
            member.getId(),
            member.getClassId(),
            member.getUserId(),
            member.getRole(),
            member.getJoinedAt(),
            displayNickname,
            user != null ? user.getUsername() : null,
            includeRawPii ? rawEmail : maskEmail(rawEmail),
            includeRawPii ? rawPhone : maskPhone(rawPhone)
        );
    }

    private String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return email;
        }
        int at = email.indexOf('@');
        if (at <= 1) {
            return "***" + (at >= 0 ? email.substring(at) : "");
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return phone;
        }
        if (phone.length() < 7) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private void ensureTeacherMember(Long classId, Long teacherId) {
        if (teacherId == null) {
            return;
        }
        ClassMember existing = classMemberMapper.selectOne(new LambdaQueryWrapper<ClassMember>()
            .eq(ClassMember::getClassId, classId)
            .eq(ClassMember::getUserId, teacherId));
        if (existing != null) {
            if (!"TEACHER".equalsIgnoreCase(existing.getRole())) {
                existing.setRole("TEACHER");
                classMemberMapper.updateById(existing);
            }
            return;
        }
        ClassMember teacherMember = new ClassMember();
        teacherMember.setClassId(classId);
        teacherMember.setUserId(teacherId);
        teacherMember.setRole("TEACHER");
        teacherMember.setJoinedAt(LocalDateTime.now());
        classMemberMapper.insert(teacherMember);
    }

    private User requireTeacherUser(Long teacherId) {
        if (teacherId == null) {
            throw new BizException(400, "负责教师 ID 不能为空");
        }
        User user = userService.findById(teacherId)
            .orElseThrow(() -> new BizException(404, "负责教师不存在"));
        if (!"TEACHER".equalsIgnoreCase(user.getRole())) {
            throw new BizException(400, "负责教师必须是教师用户");
        }
        return user;
    }

    private String generateCode() {
        for (int i = 0; i < 5; i++) {
            String candidate = RandomStringUtils.randomAlphanumeric(6).toUpperCase();
            Long exists = classroomMapper.selectCount(new LambdaQueryWrapper<Classroom>().eq(Classroom::getCode, candidate));
            if (exists == null || exists == 0) {
                return candidate;
            }
        }
        throw new BizException(500, "无法生成唯一的班级加入码");
    }
}

