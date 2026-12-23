package com.example.learning.modules.stt;

import org.springframework.web.multipart.MultipartFile;

final class MockSttProvider implements SttProvider {

    MockSttProvider(SttConfig config) {
    }

    @Override
    public SttTranscription transcribe(MultipartFile file) {
        return new SttTranscription(
            "这是一段模拟转写文本。请配置 STT_MOCK=false 并提供讯飞 ASR 凭证以启用真实识别。",
            true,
            0L,
            file.getSize()
        );
    }

    @Override
    public boolean supportsRealtimeCancel() {
        return false;
    }
}
