package com.example.learning.modules.stt;

import org.springframework.web.multipart.MultipartFile;

public interface SttProvider {

    SttTranscription transcribe(MultipartFile file);

    boolean supportsRealtimeCancel();
}
