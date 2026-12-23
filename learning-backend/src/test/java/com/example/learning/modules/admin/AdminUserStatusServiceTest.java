package com.example.learning.modules.admin;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.entity.AdminUserStatus;
import com.example.learning.modules.admin.mapper.AdminUserStatusMapper;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.contains;

@ExtendWith(MockitoExtension.class)
class AdminUserStatusServiceTest {

    @Mock
    private AdminUserStatusMapper mapper;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    void persistenceFailureFailsClosedByDefault() {
        AdminUserStatusService service = new AdminUserStatusService(mapper, jdbcTemplate);
        ReflectionTestUtils.setField(service, "persistenceReady", false);
        ReflectionTestUtils.setField(service, "nextPersistenceRetryAtMillis", Long.MAX_VALUE);

        assertThatThrownBy(() -> service.isEnabled(42L))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(503))
            .hasMessage("用户状态存储暂不可用，请稍后重试");
        assertThatThrownBy(() -> service.getEnabledMap(List.of(42L)))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(503))
            .hasMessage("用户状态存储暂不可用，请稍后重试");
        assertThatThrownBy(() -> service.saveStatus(42L, true))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(503))
            .hasMessage("用户状态存储暂不可用，请稍后重试");
    }

    @Test
    void explicitMemoryFallbackRemainsAvailableForLocalDevelopment() {
        AdminUserStatusService service = new AdminUserStatusService(mapper, jdbcTemplate);
        ReflectionTestUtils.setField(service, "persistenceReady", false);
        ReflectionTestUtils.setField(service, "nextPersistenceRetryAtMillis", Long.MAX_VALUE);
        ReflectionTestUtils.setField(service, "memoryFallbackEnabled", true);

        service.saveStatus(42L, true);
        assertThat(service.isEnabled(42L)).isTrue();
        service.saveStatus(42L, false);
        assertThat(service.isEnabled(42L)).isFalse();
    }

    @Test
    void persistenceFailureCanRecoverAndReadStatusFromDatabaseAgain() {
        AdminUserStatusService service = new AdminUserStatusService(mapper, jdbcTemplate);
        when(mapper.selectBatchIds(List.of(42L)))
            .thenThrow(new DataAccessResourceFailureException("synthetic connection outage"))
            .thenReturn(List.of(status(42L, false)))
            .thenReturn(List.of(status(42L, true)));

        assertThatThrownBy(() -> service.isEnabled(42L))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(503))
            .hasMessage("用户状态存储暂不可用，请稍后重试");

        ReflectionTestUtils.setField(service, "nextPersistenceRetryAtMillis", Long.MAX_VALUE);
        assertThatThrownBy(() -> service.isEnabled(42L))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(503));
        verify(mapper).selectBatchIds(List.of(42L));
        verifyNoInteractions(jdbcTemplate);

        ReflectionTestUtils.setField(service, "nextPersistenceRetryAtMillis", 0L);
        assertThat(service.isEnabled(42L)).isFalse();
        assertThat(service.isEnabled(42L)).isTrue();
        verify(jdbcTemplate).execute(contains("CREATE TABLE IF NOT EXISTS admin_user_status"));
        verify(mapper, times(3)).selectBatchIds(List.of(42L));
        assertThat(ReflectionTestUtils.getField(service, "persistenceReady")).isEqualTo(true);
    }

    @Test
    void failedRecoveryProbeRemainsUnavailableUntilDatabaseReturns() {
        AdminUserStatusService service = new AdminUserStatusService(mapper, jdbcTemplate);
        ReflectionTestUtils.setField(service, "persistenceReady", false);
        doThrow(new DataAccessResourceFailureException("synthetic probe outage"))
            .doNothing().when(jdbcTemplate).execute(contains("CREATE TABLE IF NOT EXISTS admin_user_status"));

        assertThatThrownBy(() -> service.isEnabled(42L))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(503));
        verifyNoInteractions(mapper);
        assertThat(ReflectionTestUtils.getField(service, "persistenceReady")).isEqualTo(false);

        when(mapper.selectBatchIds(List.of(42L))).thenReturn(List.of(status(42L, false)));
        ReflectionTestUtils.setField(service, "nextPersistenceRetryAtMillis", 0L);
        assertThat(service.isEnabled(42L)).isFalse();
        verify(jdbcTemplate, times(2)).execute(contains("CREATE TABLE IF NOT EXISTS admin_user_status"));
    }

    private AdminUserStatus status(Long userId, boolean enabled) {
        AdminUserStatus status = new AdminUserStatus();
        status.setUserId(userId);
        status.setEnabled(enabled);
        return status;
    }
}
