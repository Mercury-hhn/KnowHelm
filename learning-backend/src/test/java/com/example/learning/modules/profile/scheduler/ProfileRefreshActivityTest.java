package com.example.learning.modules.profile.scheduler;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.profile.service.ProfileService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProfileRefreshActivityTest {
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void scheduledRefreshSelectsLastActivityInsteadOfOriginalStart() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), StudySession.class);
        for (boolean daily : List.of(true, false)) {
            var sessions = mock(StudySessionMapper.class);
            var profiles = mock(ProfileService.class);
            var users = mock(UserMapper.class);
            var active = new StudySession(); active.setUserId(1L);
            when(sessions.selectList(any())).thenReturn(List.of(active));
            var user = new User(); user.setId(1L); user.setRole("STUDENT");
            when(users.selectById(1L)).thenReturn(user);
            var scheduler = new ProfileRefreshScheduler(profiles, users, sessions);
            if (daily) scheduler.refreshActiveUserProfiles();
            else scheduler.refreshOnlineUserProfiles();
            var query = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
            verify(sessions).selectList(query.capture());
            String sql = query.getValue().getSqlSegment();
            assertThat(sql).contains("end_at >=", "status <>", "duration_seconds >").doesNotContain("start_at");
            assertThat(query.getValue().getParamNameValuePairs()).containsValue(StudySessionStatus.CANCELLED);
            verify(profiles).refreshUserProfileSnapshot(1L);
        }
    }
}
