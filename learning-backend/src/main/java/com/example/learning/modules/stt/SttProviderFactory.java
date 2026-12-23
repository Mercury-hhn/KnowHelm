package com.example.learning.modules.stt;
import lombok.Data;

import com.example.learning.common.exception.BizException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Data
@Component
public class SttProviderFactory {

    private final SttConfig config;

    public SttProviderFactory(SttConfig config) {
        this.config = config;
    }

    public SttProvider create() {
        if (config.isMock()) {
            return new MockSttProvider(config);
        }
        if (!hasCredentials()) {
            throw new BizException(503, "STT 未配置：请设置 STT_MOCK=false 且提供讯飞 ASR 凭证");
        }
        return new XfyunIatSttProvider(config);
    }

    boolean hasCredentials() {
        return StringUtils.hasText(config.getAppId())
            && StringUtils.hasText(config.getApiKey())
            && StringUtils.hasText(config.getApiSecret());
    }
}
