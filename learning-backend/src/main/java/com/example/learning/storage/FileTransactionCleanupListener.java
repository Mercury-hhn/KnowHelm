package com.example.learning.storage;
import lombok.Data;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

/**
 * 文件事务清理监听器：在事务回滚时清理已上传的文件。
 */
@Slf4j
@Component
@Data
@RequiredArgsConstructor
public class FileTransactionCleanupListener {

    private final FileStorageService fileStorageService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
    public void handleTransactionRollback(FileUploadRollbackEvent event) {
        List<String> fileUrls = event.fileUrls();
        if (fileUrls == null || fileUrls.isEmpty()) {
            return;
        }

        log.warn("[FILE][ROLLBACK] Cleaning up {} uploaded files after transaction rollback", fileUrls.size());

        for (String url : fileUrls) {
            try {
                fileStorageService.deleteByUrl(url);
                log.info("[FILE][ROLLBACK] Cleaned up file: {}", url);
            } catch (Exception e) {
                log.error("[FILE][ROLLBACK] Failed to cleanup file: {}, error: {}", url, e.getMessage());
            }
        }
    }

    /**
     * 文件上传回滚事件
     */
    public record FileUploadRollbackEvent(List<String> fileUrls, String reason) {
    }
}
