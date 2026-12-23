package com.example.learning.modules.work;

import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.service.impl.AssignmentAuditServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import com.baomidou.mybatisplus.core.conditions.SharedString;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AssignmentAuditPaginationBoundaryTest {
    private final AssignmentAuditMapper audits = mock(AssignmentAuditMapper.class);
    private final AssignmentAuditServiceImpl service = new AssignmentAuditServiceImpl(
        audits, mock(AssignmentMapper.class), mock(CourseMapper.class), mock(ApplicationEventPublisher.class));

    @Test
    void extremePageDoesNotOverflowOffset() {
        when(audits.selectCount(any())).thenReturn(1L);
        when(audits.selectList(any())).thenReturn(List.of(new AssignmentAudit()));

        var result = service.query(9L, null, null, Integer.MAX_VALUE, 100);

        assertThat(result.page()).isEqualTo(Integer.MAX_VALUE);
        assertThat(result.size()).isEqualTo(100);
        var wrapper = org.mockito.ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper.class);
        verify(audits).selectList(wrapper.capture());
        var lastSql = (SharedString) ReflectionTestUtils.getField(wrapper.getValue(), "lastSql");
        assertThat(lastSql.getStringValue()).contains("OFFSET 214748364600");
    }
}
