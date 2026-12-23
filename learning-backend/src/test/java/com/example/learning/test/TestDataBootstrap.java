package com.example.learning.test;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.util.Arrays;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Slf4j
final class TestDataBootstrap {

    private TestDataBootstrap() {
    }

    static void bootstrap(DataSource dataSource, Environment environment) {
        boolean enabled = environment.getProperty(
            "test.environment.bootstrap-demo-data", Boolean.class, true);
        if (!enabled) {
            log.info("[TEST][DATA] Demo seed bootstrap disabled");
            return;
        }

        Path script = resolveScript(environment);
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.setContinueOnError(false);
        populator.addScript(new FileSystemResource(script));
        populator.execute(dataSource);
        log.info("[TEST][DATA] Demo seed loaded from {}", script);
    }

    private static Path resolveScript(Environment environment) {
        String configured = environment.getProperty("test.environment.bootstrap-script");
        List<Path> candidates = Arrays.asList(
            normalize(configured),
            Path.of(System.getProperty("user.dir"), "db", "test-data.sql"),
            Path.of(System.getProperty("user.dir"), "learning-backend", "db", "test-data.sql"),
            Path.of("db", "test-data.sql").toAbsolutePath().normalize(),
            Path.of("learning-backend", "db", "test-data.sql").toAbsolutePath().normalize()
        );
        return candidates.stream()
            .filter(path -> path != null && Files.isRegularFile(path))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException(
                "[TEST][DATA] 未找到测试种子脚本 test-data.sql，请检查 learning-backend/db/test-data.sql"));
    }

    private static Path normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return Path.of(raw.trim()).toAbsolutePath().normalize();
    }
}
