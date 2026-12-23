package com.example.learning.test;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaGovernanceGuardTest {

    private final Path projectRoot = Path.of("").toAbsolutePath();

    @Test
    void localExampleShouldStayOnPostgresql() throws IOException {
        String content = Files.readString(projectRoot.resolve("src/main/resources/application-local.yml.example"));
        assertTrue(content.contains("jdbc:postgresql://"), "local 示例配置必须显式指向 PostgreSQL。");
        assertFalse(content.contains("jdbc:mysql://"), "local 示例配置不应再回退到 MySQL。");
    }

    @Test
    void legacySchemasMustBeMarkedAsLegacyReferenceOnly() throws IOException {
        assertTrue(
            Files.readString(projectRoot.resolve("db/schema.sql")).contains("LEGACY_REFERENCE_ONLY"),
            "db/schema.sql 必须明确标记为历史参考文件。"
        );
        assertTrue(
            Files.readString(projectRoot.resolve("src/test/resources/schema.sql")).contains("LEGACY_REFERENCE_ONLY"),
            "测试 schema 历史文件必须明确标记为历史参考文件。"
        );
    }

    @Test
    void postgresqlSnapshotsMustDocumentTheirReferenceRole() throws IOException {
        assertTrue(
            Files.readString(projectRoot.resolve("src/main/resources/db/schema-complete.sql")).contains("REFERENCE_SNAPSHOT_ONLY"),
            "schema-complete.sql 必须标记为参考快照。"
        );
        assertTrue(
            Files.readString(projectRoot.resolve("db/schema-all.sql")).contains("DERIVED_REFERENCE_ONLY"),
            "schema-all.sql 必须标记为派生参考文件。"
        );
    }
}
