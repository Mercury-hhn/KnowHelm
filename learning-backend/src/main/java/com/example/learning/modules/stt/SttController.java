package com.example.learning.modules.stt;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.admin.service.AdminSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@RestController
@RequestMapping("/api/stt")
public class SttController {

    private final SttConfig config;
    private final SttProviderFactory providerFactory;
    private final AdminSettingsService adminSettingsService;
    private final Map<Long, RateWindow> userRate = new ConcurrentHashMap<>();

    public SttController(SttConfig config, SttProviderFactory providerFactory,
                         AdminSettingsService adminSettingsService) {
        this.config = config;
        this.providerFactory = providerFactory;
        this.adminSettingsService = adminSettingsService;
    }

    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @PostMapping("/transcribe")
    public ApiResponse<Map<String, Object>> transcribe(@RequestParam("file") MultipartFile file,
                                                        Authentication authentication) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "请上传音频文件");
        }
        if (file.getSize() > config.getMaxFileBytes()) {
            throw new BizException(400, "音频文件过大，最大 " + (config.getMaxFileBytes() / 1024 / 1024) + "MB");
        }
        Long userId = SecurityUtils.currentUserId(authentication);
        adminSettingsService.requireAiEnabled();
        enforceRateLimit(userId);

        String contentType = file.getContentType();
        String filename = file.getOriginalFilename();
        log.info("[STT] user={} file={} size={} contentType={} mock={}",
            userId, filename, file.getSize(), contentType, config.isMock());

        SttProvider provider = providerFactory.create();
        SttTranscription result = provider.transcribe(file);
        return ApiResponse.ok(Map.of(
            "text", result.text(),
            "mock", result.mock(),
            "durationSeconds", result.durationSeconds(),
            "fileSize", result.fileSize(),
            "realtimeCancelSupported", provider.supportsRealtimeCancel()
        ));
    }

    private void enforceRateLimit(Long userId) {
        if (userId == null) return;
        int max = Math.max(1, config.getRateLimitPerMinute());
        RateWindow window = userRate.compute(userId, (uid, existing) -> {
            Instant now = Instant.now();
            if (existing == null || Duration.between(existing.windowStart, now).getSeconds() > 60) {
                return new RateWindow(now, 1);
            }
            return new RateWindow(existing.windowStart, existing.count + 1);
        });
        if (window.count > max) {
            throw new BizException(429, "语音识别调用过于频繁，请 1 分钟后再试");
        }
    }

    private record RateWindow(Instant windowStart, int count) {}
}
