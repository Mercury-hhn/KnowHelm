package com.example.learning.modules.classroom.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.service.ClassActivityLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClassActivityLogServiceImpl implements ClassActivityLogService {

    private final ClassActivityLogMapper activityLogMapper;

    @Override
    @Transactional(propagation = Propagation.NESTED)
    public void append(ClassActivityLog entry) {
        if (entry == null) {
            return;
        }
        if (entry.getOccurredAt() == null) {
            entry.setOccurredAt(LocalDateTime.now());
        }
        activityLogMapper.insert(entry);
        log.debug("[ACTIVITY] class={} course={} type={} user={}",
            entry.getClassId(), entry.getCourseId(), entry.getActivityType(), entry.getUserId());
    }

    @Override
    public void appendBatch(List<ClassActivityLog> logs) {
        if (CollectionUtils.isEmpty(logs)) {
            return;
        }
        logs.forEach(this::append);
    }

    @Override
    public List<ClassActivityLog> queryLatest(Long classId, LocalDateTime since, int limit) {
        LambdaQueryWrapper<ClassActivityLog> wrapper = new LambdaQueryWrapper<ClassActivityLog>()
            .eq(classId != null, ClassActivityLog::getClassId, classId)
            .ge(since != null, ClassActivityLog::getOccurredAt, since)
            .orderByDesc(ClassActivityLog::getOccurredAt);
        if (limit > 0) {
            wrapper.last("LIMIT " + Math.min(limit, 100));
        }
        return activityLogMapper.selectList(wrapper);
    }

    @Override
    public QueryResult query(Long classId,
                             Long courseId,
                             String activityType,
                             LocalDateTime start,
                             LocalDateTime end,
                             int page,
                             int size) {
        int pageIndex = Math.max(page, 1);
        int pageSize = Math.max(Math.min(size, 100), 1);
        int offset = (pageIndex - 1) * pageSize;
        long total = activityLogMapper.selectCount(buildWrapper(classId, courseId, activityType, start, end));
        if (total == 0) {
            return new QueryResult(List.of(), 0, pageIndex, pageSize);
        }
        List<ClassActivityLog> records = activityLogMapper.selectList(
            buildWrapper(classId, courseId, activityType, start, end)
                .orderByDesc(ClassActivityLog::getOccurredAt)
                .last("LIMIT " + pageSize + " OFFSET " + offset)
        );
        return new QueryResult(records, total, pageIndex, pageSize);
    }

    private LambdaQueryWrapper<ClassActivityLog> buildWrapper(Long classId,
                                                              Long courseId,
                                                              String activityType,
                                                              LocalDateTime start,
                                                              LocalDateTime end) {
        return new LambdaQueryWrapper<ClassActivityLog>()
            .eq(classId != null, ClassActivityLog::getClassId, classId)
            .eq(courseId != null, ClassActivityLog::getCourseId, courseId)
            .eq(activityType != null && !activityType.isBlank(), ClassActivityLog::getActivityType, activityType)
            .ge(start != null, ClassActivityLog::getOccurredAt, start)
            .le(end != null, ClassActivityLog::getOccurredAt, end);
    }

    @Override
    public List<ClassActivityLog> queryTeacherAlerts(Long teacherId, List<String> activityTypes, int limit) {
        if (teacherId == null) {
            return List.of();
        }
        LambdaQueryWrapper<ClassActivityLog> wrapper = new LambdaQueryWrapper<ClassActivityLog>()
            .eq(ClassActivityLog::getUserId, teacherId)
            .orderByDesc(ClassActivityLog::getOccurredAt);
        if (!CollectionUtils.isEmpty(activityTypes)) {
            wrapper.in(ClassActivityLog::getActivityType, activityTypes);
        } else {
            wrapper.likeRight(ClassActivityLog::getActivityType, "ALERT_");
        }
        int resolvedLimit = limit <= 0 ? 10 : Math.min(Math.max(limit, 1), 50);
        wrapper.last("LIMIT " + resolvedLimit);
        return activityLogMapper.selectList(wrapper);
    }
}
