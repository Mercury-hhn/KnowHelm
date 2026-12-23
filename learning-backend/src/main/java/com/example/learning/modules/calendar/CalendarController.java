package com.example.learning.modules.calendar;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.calendar.entity.CalendarEvent;
import com.example.learning.modules.calendar.mapper.CalendarEventMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.DateTimeException;

/**
 * 日历事件控制器
 */
@RestController
@RequestMapping("/api/calendar")
public class CalendarController {

    private final CalendarEventMapper calendarEventMapper;
    private EnrollMapper enrollMapper;
    private AssignmentMapper assignmentMapper;

    public CalendarController(CalendarEventMapper calendarEventMapper) {
        this.calendarEventMapper = calendarEventMapper;
    }

    @Autowired(required = false)
    public void setEnrollMapper(EnrollMapper enrollMapper) {
        this.enrollMapper = enrollMapper;
    }

    @Autowired(required = false)
    public void setAssignmentMapper(AssignmentMapper assignmentMapper) {
        this.assignmentMapper = assignmentMapper;
    }


    /**
     * 获取事件列表
     */
    @GetMapping("/events")
    public ApiResponse<List<CalendarEvent>> getEvents(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        LambdaQueryWrapper<CalendarEvent> query = new LambdaQueryWrapper<CalendarEvent>()
            .eq(CalendarEvent::getUserId, userId).orderByAsc(CalendarEvent::getDate).orderByAsc(CalendarEvent::getTime);
        if (year != null || month != null) {
            if (year == null || month == null || year < 1 || year > 9999) {
                throw new BizException(400, "年份和月份必须同时提供且有效");
            }
            try {
                query.likeRight(CalendarEvent::getDate, YearMonth.of(year, month).toString() + "-");
            } catch (DateTimeException ex) {
                throw new BizException(400, "年份和月份必须同时提供且有效");
            }
        }
        return ApiResponse.ok(calendarEventMapper.selectList(query));
    }

    /**
     * 添加事件
     */
    @PostMapping("/events")
    @Transactional
    public ApiResponse<CalendarEvent> addEvent(
            @RequestBody Map<String, Object> event,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        CalendarEvent saved = editableEvent(event);
        saved.setUserId(userId);
        saved.setCreatedAt(java.time.LocalDateTime.now());
        if (calendarEventMapper.insert(saved) != 1 || saved.getId() == null) {
            throw new BizException(503, "日历事件保存失败");
        }
        return ApiResponse.ok(saved);
    }

    /**
     * 完整替换当前用户事件的可编辑字段。
     */
    @PutMapping("/events/{id}")
    @Transactional
    public ApiResponse<CalendarEvent> updateEvent(
            @PathVariable Long id,
            @RequestBody Map<String, Object> event,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        CalendarEvent edited = editableEvent(event);
        int updated = calendarEventMapper.update(null, new LambdaUpdateWrapper<CalendarEvent>()
            .eq(CalendarEvent::getId, id).eq(CalendarEvent::getUserId, userId)
            .set(CalendarEvent::getTitle, edited.getTitle())
            .set(CalendarEvent::getDate, edited.getDate())
            .set(CalendarEvent::getTime, edited.getTime())
            .set(CalendarEvent::getType, edited.getType())
            .set(CalendarEvent::getNote, edited.getNote())
            .set(CalendarEvent::getColor, edited.getColor()));
        if (updated == 0) throw new BizException(404, "日历事件不存在或不可用");
        return ApiResponse.ok(calendarEventMapper.selectOne(new LambdaQueryWrapper<CalendarEvent>()
            .eq(CalendarEvent::getId, id).eq(CalendarEvent::getUserId, userId)));
    }

    private CalendarEvent editableEvent(Map<String, Object> event) {
        String title = text(event, "title", "", 255).trim();
        String date = text(event, "date", "", 10).trim();
        if (title.isEmpty() || date.isEmpty()) throw new BizException(400, "标题和日期不能为空");
        try {
            if (!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || LocalDate.parse(date).getYear() < 1) {
                throw new DateTimeException("Invalid calendar date");
            }
        } catch (DateTimeException ex) {
            throw new BizException(400, "日期格式必须为有效的yyyy-MM-dd");
        }
        String time = text(event, "time", null, 20);
        if (time != null && !time.isBlank()) {
            try {
                LocalTime.parse(time);
            } catch (DateTimeException ex) {
                throw new BizException(400, "时间格式不正确");
            }
        }
        CalendarEvent saved = new CalendarEvent();
        saved.setTitle(title); saved.setDate(date);
        saved.setTime(time);
        saved.setType(text(event, "type", "other", 30));
        saved.setNote(text(event, "note", null, Integer.MAX_VALUE));
        saved.setColor(text(event, "color", null, 30));
        return saved;
    }

    private String text(Map<String, Object> event, String field, String fallback, int maxLength) {
        Object value = event.get(field);
        if (value == null) return fallback;
        if (!(value instanceof String text) || text.length() > maxLength) {
            throw new BizException(400, "日历字段格式不正确: " + field);
        }
        return text;
    }

    /**
     * 删除事件
     */
    @DeleteMapping("/events/{id}")
    public ApiResponse<Void> deleteEvent(
            @PathVariable Long id,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        CalendarEvent event = calendarEventMapper.selectOne(new LambdaQueryWrapper<CalendarEvent>()
            .eq(CalendarEvent::getId, id).eq(CalendarEvent::getUserId, userId));
        if (event != null) calendarEventMapper.deleteById(event.getId());
        return ApiResponse.ok(null);
    }

    /**
     * 导出 RFC-5545 标准 .ics 日历文件（包含个人日程与已选课程未截止作业 DDL）。
     */
    @GetMapping(value = "/export/ics", produces = "text/calendar; charset=UTF-8")
    public ResponseEntity<byte[]> exportIcs(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        List<CalendarEvent> personalEvents = calendarEventMapper.selectList(
            new LambdaQueryWrapper<CalendarEvent>()
                .eq(CalendarEvent::getUserId, userId)
                .orderByAsc(CalendarEvent::getDate)
                .orderByAsc(CalendarEvent::getTime));

        List<Assignment> upcomingAssignments = List.of();
        if (enrollMapper != null && assignmentMapper != null) {
            List<Long> enrolledCourseIds = enrollMapper.selectList(
                new LambdaQueryWrapper<Enroll>().eq(Enroll::getUserId, userId))
                .stream()
                .map(Enroll::getCourseId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
            if (!enrolledCourseIds.isEmpty()) {
                upcomingAssignments = assignmentMapper.selectList(
                    new LambdaQueryWrapper<Assignment>()
                        .in(Assignment::getCourseId, enrolledCourseIds)
                        .ge(Assignment::getDeadline, LocalDateTime.now().minusDays(1))
                        .orderByAsc(Assignment::getDeadline));
            }
        }
        String ics = buildIcsCalendar(personalEvents, upcomingAssignments);
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"zhixing-study-calendar.ics\"")
            .header("X-Content-Type-Options", "nosniff")
            .contentType(new MediaType("text", "calendar", StandardCharsets.UTF_8))
            .body(ics.getBytes(StandardCharsets.UTF_8));
    }

    public static String buildIcsCalendar(List<CalendarEvent> events, List<Assignment> assignments) {
        DateTimeFormatter dtFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String stamp = LocalDateTime.now().format(dtFmt);
        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCALENDAR\r\n")
            .append("VERSION:2.0\r\n")
            .append("PRODID:-//ZhiXingXueYuan//LearningCalendar//ZH\r\n")
            .append("CALSCALE:GREGORIAN\r\n");

        if (events != null) {
            for (CalendarEvent e : events) {
                LocalDate date = LocalDate.parse(e.getDate());
                LocalTime time = StringUtils.hasText(e.getTime()) ? LocalTime.parse(e.getTime()) : LocalTime.of(9, 0);
                LocalDateTime start = LocalDateTime.of(date, time);
                LocalDateTime end = start.plusHours(1);
                sb.append("BEGIN:VEVENT\r\n")
                    .append("UID:cal-").append(e.getId() == null ? UUID.randomUUID() : e.getId()).append("@zhixing.edu\r\n")
                    .append("DTSTAMP:").append(stamp).append("\r\n")
                    .append("DTSTART:").append(start.format(dtFmt)).append("\r\n")
                    .append("DTEND:").append(end.format(dtFmt)).append("\r\n")
                    .append("SUMMARY:").append(escapeIcs(e.getTitle())).append("\r\n");
                if (StringUtils.hasText(e.getNote())) {
                    sb.append("DESCRIPTION:").append(escapeIcs(e.getNote())).append("\r\n");
                }
                sb.append("END:VEVENT\r\n");
            }
        }
        if (assignments != null) {
            for (Assignment a : assignments) {
                if (a.getDeadline() == null) continue;
                LocalDateTime end = a.getDeadline();
                LocalDateTime start = end.minusHours(1);
                sb.append("BEGIN:VEVENT\r\n")
                    .append("UID:assign-").append(a.getId() == null ? UUID.randomUUID() : a.getId()).append("@zhixing.edu\r\n")
                    .append("DTSTAMP:").append(stamp).append("\r\n")
                    .append("DTSTART:").append(start.format(dtFmt)).append("\r\n")
                    .append("DTEND:").append(end.format(dtFmt)).append("\r\n")
                    .append("SUMMARY:").append(escapeIcs("[作业截止] " + (a.getTitle() == null ? "" : a.getTitle()))).append("\r\n");
                if (StringUtils.hasText(a.getDescription())) {
                    sb.append("DESCRIPTION:").append(escapeIcs(a.getDescription())).append("\r\n");
                }
                sb.append("END:VEVENT\r\n");
            }
        }
        sb.append("END:VCALENDAR\r\n");
        return sb.toString();
    }

    private static String escapeIcs(String raw) {
        if (raw == null) return "";
        return raw.replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace("\r", "");
    }
}
