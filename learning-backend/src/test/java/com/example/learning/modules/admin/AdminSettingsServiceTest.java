package com.example.learning.modules.admin;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.model.AdminSettingsUpdateRequest;
import com.example.learning.modules.admin.service.AdminSettingsService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AdminSettingsServiceTest {

    private final AdminSettingsMapper mapper = mock(AdminSettingsMapper.class);
    private final AdminSettingsService service = new AdminSettingsService(mapper);

    @Test
    void failedCreateReadDoesNotReturnAnUnpersistedSettingsSnapshot() {
        when(mapper.selectById(1L)).thenReturn(null);
        when(mapper.selectCurrentById(1L)).thenReturn(null);

        assertThatThrownBy(service::getSettings)
            .isInstanceOfSatisfying(BizException.class,
                error -> assertThat(error.getCode()).isEqualTo(503));
        verify(mapper).insertIfAbsent(any(AdminSettings.class));
        verify(mapper).selectCurrentById(1L);
    }

    @Test
    void updateSettingsSendsOnlyFieldsPresentInRequest() {
        AdminSettings existing = settings();
        AdminSettings persisted = settings();
        persisted.setAllowRegistration(false);
        persisted.setEnableAi(true);
        when(mapper.selectById(1L)).thenReturn(existing);
        when(mapper.selectCurrentById(1L)).thenReturn(persisted);
        when(mapper.updateFields(anyLong(), any(), any(), any(), any(), any(), any(), any(), anyLong()))
            .thenReturn(1);

        AdminSettingsUpdateRequest request = new AdminSettingsUpdateRequest();
        request.setAllowRegistration(false);
        service.updateSettings(request, 42L);

        ArgumentCaptor<String> platformName = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> description = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> contactEmail = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Boolean> allowRegistration = ArgumentCaptor.forClass(Boolean.class);
        ArgumentCaptor<Boolean> enableAi = ArgumentCaptor.forClass(Boolean.class);
        ArgumentCaptor<Boolean> maintenanceMode = ArgumentCaptor.forClass(Boolean.class);
        verify(mapper).updateFields(eq(1L), platformName.capture(), description.capture(), contactEmail.capture(),
            allowRegistration.capture(), enableAi.capture(), maintenanceMode.capture(), any(LocalDateTime.class), eq(42L));
        assertThat(platformName.getValue()).isNull();
        assertThat(description.getValue()).isNull();
        assertThat(contactEmail.getValue()).isNull();
        assertThat(allowRegistration.getValue()).isFalse();
        assertThat(enableAi.getValue()).isNull();
        assertThat(maintenanceMode.getValue()).isNull();
        verify(mapper, never()).updateById(any(AdminSettings.class));
    }

    @Test
    void updateSettingsRejectsWhenNoSettingsRowWasUpdated() {
        when(mapper.selectById(1L)).thenReturn(settings());
        when(mapper.updateFields(anyLong(), any(), any(), any(), any(), any(), any(), any(), anyLong()))
            .thenReturn(0);

        assertThatThrownBy(() -> service.updateSettings(new AdminSettingsUpdateRequest(), 42L))
            .isInstanceOfSatisfying(BizException.class,
                error -> assertThat(error.getCode()).isEqualTo(503));
        verify(mapper, never()).selectCurrentById(1L);
    }

    @Test
    void updateSettingsRejectsWhenUpdatedRowCannotBeReadBack() {
        when(mapper.selectById(1L)).thenReturn(settings());
        when(mapper.updateFields(anyLong(), any(), any(), any(), any(), any(), any(), any(), anyLong()))
            .thenReturn(1);
        when(mapper.selectCurrentById(1L)).thenReturn(null);

        assertThatThrownBy(() -> service.updateSettings(new AdminSettingsUpdateRequest(), 42L))
            .isInstanceOfSatisfying(BizException.class,
                error -> assertThat(error.getCode()).isEqualTo(503));
    }

    private AdminSettings settings() {
        AdminSettings settings = new AdminSettings();
        settings.setId(1L);
        settings.setPlatformName("Platform");
        settings.setDescription("Description");
        settings.setContactEmail("ops@example.test");
        settings.setAllowRegistration(true);
        settings.setEnableAi(true);
        settings.setMaintenanceMode(false);
        return settings;
    }
}
