package com.example.learning.modules.stt;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class SttControllerTest {

    private SttConfig config;
    private SttController controller;
    private SttProviderFactory providerFactory;
    private SttProvider provider;
    private AdminSettings settings;

    @BeforeEach
    void setUp() {
        config = new SttConfig();
        config.setMock(true);
        config.setRateLimitPerMinute(1);
        AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
        settings = new AdminSettings();
        settings.setEnableAi(true);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
        providerFactory = mock(SttProviderFactory.class);
        provider = mock(SttProvider.class);
        when(providerFactory.create()).thenReturn(provider);
        controller = new SttController(config, providerFactory, new AdminSettingsService(settingsMapper));
    }

    @Test
    void enabledTranscriptionPreservesProviderResultAndRateLimit() {
        MockMultipartFile file = new MockMultipartFile("file", "a.wav", "audio/wav", new byte[]{1, 2, 3});
        when(provider.transcribe(file)).thenReturn(new SttTranscription("转写结果", false, 2L, 3L));
        when(provider.supportsRealtimeCancel()).thenReturn(true);
        Map<String, Object> data = invoke(file);

        assertThat(data).containsAllEntriesOf(Map.of(
            "text", "转写结果", "mock", false, "durationSeconds", 2L, "fileSize", 3L,
            "realtimeCancelSupported", true));
        assertThatThrownBy(() -> invoke(file)).isInstanceOfSatisfying(BizException.class,
            error -> assertThat(error.getCode()).isEqualTo(429));
        verify(providerFactory, times(1)).create();
        verify(provider, times(1)).transcribe(file);
    }

    @Test
    void disabledTranscriptionDoesNotCreateProviderOrConsumeRateLimit() {
        MockMultipartFile file = new MockMultipartFile("file", "a.wav", "audio/wav", new byte[]{1, 2, 3});
        settings.setEnableAi(false);

        assertThatThrownBy(() -> invoke(file)).isInstanceOfSatisfying(BizException.class,
            error -> assertThat(error.getCode()).isEqualTo(503));
        verifyNoInteractions(providerFactory, provider);

        settings.setEnableAi(true);
        when(provider.transcribe(file)).thenReturn(new SttTranscription("恢复转写", false, 1L, 3L));
        assertThat(invoke(file).get("text")).isEqualTo("恢复转写");
        verify(providerFactory, times(1)).create();
        verify(provider, times(1)).transcribe(file);
    }

    @Test
    void oversizedFileIsRejected() throws Exception {
        config.setMaxFileBytes(1);
        MockMultipartFile file = new MockMultipartFile("file", "a.wav", "audio/wav", new byte[]{1, 2});
        assertThatThrownBy(() -> invoke(file))
            .isInstanceOf(com.example.learning.common.exception.BizException.class)
            .hasMessageContaining("音频文件过大");
    }

    @Test
    void configDefaultsKeepMockDisabled() {
        SttConfig defaults = new SttConfig();
        assertThat(defaults.isMock()).isFalse();
        assertThat(defaults.getMaxFileBytes()).isEqualTo(10 * 1024 * 1024L);
    }

    private Map<String, Object> invoke(MockMultipartFile file) {
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
            new User("3", "N/A", List.of(new SimpleGrantedAuthority("STUDENT"))),
            "N/A",
            List.of(new SimpleGrantedAuthority("STUDENT"))
        );
        return controller.transcribe(file, authentication).getData();
    }
}
