package com.example.learning.modules.learn.service;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.calendar.CalendarController;
import com.example.learning.modules.calendar.entity.CalendarEvent;
import com.example.learning.modules.calendar.mapper.CalendarEventMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.controller.WrongQuestionController;
import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.entity.LearningPathProposal;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.KnowledgeMasteryMapper;
import com.example.learning.modules.learn.mapper.KnowledgePointMapper;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.LearningPathProposalMapper;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LearningPathProposalAndExportTest {

    @Test
    void proposalDoesNotMutatePathUntilExplicitApplyAndRejectsVersionConflictWith409() {
        LearningPathMapper pathMapper = mock(LearningPathMapper.class);
        LearningPathProposalMapper proposalMapper = mock(LearningPathProposalMapper.class);
        WrongQuestionMapper wrongQuestionMapper = mock(WrongQuestionMapper.class);
        KnowledgeMasteryMapper masteryMapper = mock(KnowledgeMasteryMapper.class);
        KnowledgePointMapper kpMapper = mock(KnowledgePointMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);

        LearningPath activePath = new LearningPath();
        activePath.setId(50L);
        activePath.setUserId(7L);
        activePath.setCourseId(100L);
        activePath.setVersion(1);
        activePath.setPathData("[{\"sectionId\":1,\"title\":\"基础概念\",\"type\":\"section\",\"difficulty\":2,\"estimatedMinutes\":15,\"completed\":false}]");
        when(pathMapper.findByUserAndCourse(7L, 100L)).thenReturn(activePath);

        WrongQuestion wq = new WrongQuestion();
        wq.setId(9L);
        wq.setCourseId(100L);
        wq.setQuestionContent("平衡二叉树的旋转规则是什么？");
        wq.setMastered(false);
        when(wrongQuestionMapper.selectList(any())).thenReturn(List.of(wq));
        when(masteryMapper.findByUserAndCourse(7L, 100L)).thenReturn(List.of());
        when(kpMapper.findByCourse(100L)).thenReturn(List.of());
        when(sectionMapper.selectList(any())).thenReturn(List.of());

        LearningPathProposalService service = new LearningPathProposalService(
            pathMapper, proposalMapper, wrongQuestionMapper, masteryMapper, kpMapper, sectionMapper, new ObjectMapper());

        var proposalView = service.generateProposal(7L, 100L);
        assertThat(proposalView.status()).isEqualTo("PROPOSED");
        assertThat(proposalView.baseVersion()).isEqualTo(1);
        assertThat(proposalView.diffs()).isNotEmpty();
        verify(pathMapper, never()).updateNodesWithVersion(any(), anyInt(), any(), any(), any(), any());
        verify(pathMapper, never()).updateNodesJsonb(any());

        // Simulate concurrent update on path: version is now 2, while proposal baseVersion is 1
        LearningPathProposal storedProposal = new LearningPathProposal();
        storedProposal.setId(77L);
        storedProposal.setUserId(7L);
        storedProposal.setCourseId(100L);
        storedProposal.setPathId(50L);
        storedProposal.setBaseVersion(1);
        storedProposal.setStatus("PROPOSED");
        storedProposal.setDiffJson("[{\"opId\":\"op-1\",\"action\":\"ADD_REMEDIAL_NODE\",\"sectionId\":1,\"title\":\"错题巩固\",\"reason\":\"补强\",\"targetIndex\":0}]");
        when(proposalMapper.lockOwned(77L, 7L)).thenReturn(storedProposal);

        LearningPath newerPath = new LearningPath();
        newerPath.setId(50L);
        newerPath.setUserId(7L);
        newerPath.setVersion(2);
        newerPath.setPathData(activePath.getPathData());
        when(pathMapper.findByIdForUpdate(50L)).thenReturn(newerPath);

        assertThatThrownBy(() -> service.applyProposal(7L, 77L, List.of("op-1")))
            .isInstanceOfSatisfying(BizException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo(409);
                assertThat(ex.getMessage()).isEqualTo("LEARNING_PATH_VERSION_CONFLICT");
            });

        // When versions match, apply succeeds and increments version
        newerPath.setVersion(1);
        when(pathMapper.updateNodesWithVersion(eq(50L), eq(1), eq("CUSTOM"), anyString(), anyInt(), any())).thenReturn(1);
        var result = service.applyProposal(7L, 77L, List.of("op-1"));
        assertThat(result.newVersion()).isEqualTo(2);
        assertThat(result.appliedCount()).isEqualTo(1);
        verify(proposalMapper).updateStatus(eq(77L), eq(7L), eq("APPLIED"), any());
    }

    @Test
    void ankiCsvExportNeutralizesFormulaInjectionWithUtf8Bom() {
        WrongQuestionService wqService = mock(WrongQuestionService.class);
        WrongQuestion dangerous = new WrongQuestion();
        dangerous.setCourseId(100L);
        dangerous.setQuestionContent("=CMD|'/C calc'!A0");
        dangerous.setCorrectAnswer("+1+2");
        dangerous.setUserAnswer("-3");
        dangerous.setExplanation("@SUM(A1:A2)");
        dangerous.setMastered(false);
        when(wqService.listByUser(7L, 100L, null)).thenReturn(List.of(dangerous));

        WrongQuestionController controller = new WrongQuestionController(wqService);
        var principal = User.withUsername("7").password("pw").authorities("STUDENT").build();
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        ResponseEntity<byte[]> resp = controller.exportAnkiCsv(100L, null, auth);

        byte[] bytes = resp.getBody();
        assertThat(bytes).isNotNull();
        // UTF-8 BOM check
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);

        String csv = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertThat(csv).startsWith("Front,Back,Tags\r\n");
        assertThat(csv).contains("\"'=CMD");
        assertThat(csv).doesNotContain("\"=CMD");
    }

    @Test
    void calendarIcsExportConformsToRfc5545Structure() {
        CalendarEventMapper mapper = mock(CalendarEventMapper.class);
        CalendarEvent event = new CalendarEvent();
        event.setId(1L);
        event.setUserId(7L);
        event.setTitle("算法复习, 核心章节; 二叉树");
        event.setDate("2026-12-10");
        event.setTime("14:30");
        event.setNote("巩固第3章");

        Assignment assignment = new Assignment();
        assignment.setId(88L);
        assignment.setTitle("二叉树实验");
        assignment.setDeadline(LocalDateTime.of(2026, 12, 12, 23, 59));

        CalendarController controller = new CalendarController(mapper);
        String ics = CalendarController.buildIcsCalendar(List.of(event), List.of(assignment));

        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n");
        assertThat(ics).contains("VERSION:2.0\r\n");
        assertThat(ics).contains("BEGIN:VEVENT\r\n");
        assertThat(ics).contains("DTSTART:20261210T143000\r\n");
        assertThat(ics).contains("DTEND:20261210T153000\r\n");
        assertThat(ics).contains("SUMMARY:算法复习\\, 核心章节\\; 二叉树\r\n");
        assertThat(ics).contains("SUMMARY:[作业截止] 二叉树实验\r\n");
        assertThat(ics).contains("END:VEVENT\r\n");
        assertThat(ics).endsWith("END:VCALENDAR\r\n");
    }
}
