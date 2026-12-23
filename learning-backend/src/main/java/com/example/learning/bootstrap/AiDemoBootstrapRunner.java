package com.example.learning.bootstrap;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "demo.ai-bootstrap.enabled", havingValue = "true")
public class AiDemoBootstrapRunner implements ApplicationRunner {

    private final AiDemoBootstrapService aiDemoBootstrapService;
    private final ConfigurableApplicationContext applicationContext;
    private final boolean exitAfterRun;

    public AiDemoBootstrapRunner(AiDemoBootstrapService aiDemoBootstrapService,
                                 ConfigurableApplicationContext applicationContext,
                                 @Value("${demo.ai-bootstrap.exit-after-run:false}") boolean exitAfterRun) {
        this.aiDemoBootstrapService = aiDemoBootstrapService;
        this.applicationContext = applicationContext;
        this.exitAfterRun = exitAfterRun;
    }

    @Override
    public void run(ApplicationArguments args) {
        aiDemoBootstrapService.bootstrap();
        log.info("[DEMO][AI_BOOTSTRAP] completed");
        if (exitAfterRun) {
            int code = SpringApplication.exit(applicationContext, () -> 0);
            System.exit(code);
        }
    }
}
