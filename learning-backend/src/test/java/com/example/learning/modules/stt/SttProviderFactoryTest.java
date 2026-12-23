package com.example.learning.modules.stt;

import com.example.learning.common.exception.BizException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SttProviderFactoryTest {

    @Test
    void mockModeUsesMockProviderByDefault() {
        SttConfig config = new SttConfig();
        config.setMock(true);
        SttProviderFactory factory = new SttProviderFactory(config);

        assertThat(factory.create()).isInstanceOf(MockSttProvider.class);
    }

    @Test
    void nonMockWithoutCredentialsFailsClosed() {
        SttConfig config = new SttConfig();
        config.setMock(false);
        SttProviderFactory factory = new SttProviderFactory(config);

        assertThatThrownBy(factory::create)
            .isInstanceOf(BizException.class)
            .hasMessageContaining("STT 未配置");
    }

    @Test
    void nonMockWithCredentialsCreatesXfyunProvider() {
        SttConfig config = new SttConfig();
        config.setMock(false);
        config.setAppId("app");
        config.setApiKey("key");
        config.setApiSecret("secret");
        SttProviderFactory factory = new SttProviderFactory(config);

        assertThat(factory.create()).isInstanceOf(XfyunIatSttProvider.class);
    }
}
