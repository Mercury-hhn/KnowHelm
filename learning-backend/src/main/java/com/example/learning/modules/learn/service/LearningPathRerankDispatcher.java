package com.example.learning.modules.learn.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.Executor;

@Slf4j
@Component
public class LearningPathRerankDispatcher {
    private final Executor executor;
    private final LearningPathService service;

    public LearningPathRerankDispatcher(@Qualifier("learningPathRerankExecutor") Executor executor,
                                       LearningPathService service) {
        this.executor = executor;
        this.service = service;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(LearningPathRerankRequested request) {
        try {
            executor.execute(() -> service.aiRerank(request));
        } catch (RuntimeException ex) {
            // A rejected optional enrichment must not turn a successful creation into an error.
            log.warn("[LearningPath] AI rerank dispatch failed; baseline retained for path={}", request.pathId(), ex);
        }
    }
}
