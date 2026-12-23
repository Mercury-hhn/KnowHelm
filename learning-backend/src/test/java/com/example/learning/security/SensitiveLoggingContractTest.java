package com.example.learning.security;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveLoggingContractTest {

    private static final Path LOGBACK = Path.of("src/main/resources/logback-spring.xml");
    private static final Path AI_CHAT = Path.of("src/main/java/com/example/learning/ai/AiChatSubService.java");
    private static final List<Path> AI_LOG_SOURCES = List.of(
        AI_CHAT,
        Path.of("src/main/java/com/example/learning/ai/AiGradingSubService.java"),
        Path.of("src/main/java/com/example/learning/ai/AiQuizSubService.java"),
        Path.of("src/main/java/com/example/learning/ai/AiRerankSubService.java"),
        Path.of("src/main/java/com/example/learning/ai/AiService.java")
    );
    private static final Path CLASSROOM_CONTROLLER = Path.of(
        "src/main/java/com/example/learning/modules/classroom/controller/ClassroomController.java");
    private static final Path APPLICATION_YML = Path.of("src/main/resources/application.yml");
    private static final List<Path> OTP_LOG_SOURCES = List.of(
        Path.of("src/main/java/com/example/learning/auth/OtpService.java"),
        Path.of("src/main/java/com/example/learning/auth/otp/EmailOtpSender.java"),
        Path.of("src/main/java/com/example/learning/auth/otp/MockOtpSender.java"),
        Path.of("src/main/java/com/example/learning/auth/otp/ConsoleSmsOtpSender.java"),
        Path.of("src/main/java/com/example/learning/auth/otp/RedisOtpStore.java")
    );

    @Test
    void defaultAndProductionApplicationLoggersAreNotDebug() throws Exception {
        Document document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(LOGBACK.toFile());

        assertThat(loggerLevel(document.getDocumentElement(), "com.example.learning")).isEqualTo("INFO");
        assertThat(loggerLevel(document.getDocumentElement(), "com.example.learning.modules")).isEqualTo("INFO");

        Element productionProfile = springProfile(document, "prod,production");
        assertThat(loggerLevel(productionProfile, "com.example.learning")).isEqualTo("INFO");
        assertThat(loggerLevel(productionProfile, "com.example.learning.modules")).isEqualTo("INFO");

        Element localDevProfile = springProfile(document, "local,dev");
        assertThat(loggerLevel(localDevProfile, "com.example.learning")).isEqualTo("DEBUG");
        assertThat(loggerLevel(localDevProfile, "com.example.learning.modules")).isNull();

        Element testProfile = springProfile(document, "test");
        assertThat(loggerLevel(testProfile, "com.example.learning")).isEqualTo("DEBUG");
        assertThat(loggerLevel(testProfile, "com.example.learning.modules")).isNull();
    }

    @Test
    void aiChatLogsDoNotContainSensitiveQuestionAnswerOrEvidencePreviews() throws Exception {
        List<String> logStatements = new ArrayList<>();
        for (Path sourcePath : AI_LOG_SOURCES) {
            logStatements.addAll(logStatements(Files.readString(sourcePath)));
        }

        assertThat(logStatements).noneSatisfy(statement -> assertThat(statement).containsAnyOf(
            "request preview",
            "response preview",
            "preview={}",
            "raw={}",
            "prompt={}",
            "question={}",
            "answer={}",
            "evidence={}",
            "rubricPreview={}",
            "contentPreview={}",
            "echo={}",
            "invoker.preview"
        ));
    }

    @Test
    void classroomInfoDebugWarnLogsDoNotExposeJoinCodes() throws Exception {
        String source = Files.readString(CLASSROOM_CONTROLLER);

        assertThat(logStatements(source).stream()
            .filter(statement -> statement.contains("log.info")
                || statement.contains("log.debug")
                || statement.contains("log.warn"))
            .filter(statement -> statement.contains("code")
                || statement.contains("Code")
                || statement.contains("req.code")
                || statement.contains("getCode"))
            .toList()).isEmpty();
    }

    @Test
    void otpLogsDoNotExposeCodesOrRawReceivers() throws Exception {
        List<String> logStatements = new ArrayList<>();
        for (Path sourcePath : OTP_LOG_SOURCES) {
            logStatements.addAll(logStatements(Files.readString(sourcePath)));
        }

        assertThat(logStatements).noneSatisfy(statement -> assertThat(statement).containsAnyOf(
            "code={}",
            "code:{}",
            ", code",
            " code)",
            "getCode",
            "req.code"
        ));
        assertThat(logStatements.stream()
            .filter(statement -> statement.contains("receiver"))
            .filter(statement -> statement.contains(", receiver")
                || statement.contains(" receiver,")
                || statement.contains("receiver:{}\", receiver")
                || statement.contains("receiver={}\", receiver"))
            .toList()).isEmpty();
    }

    @Test
    void otpLoggersAreNotRaisedAboveApplicationDefault() throws Exception {
        String application = Files.readString(APPLICATION_YML);

        assertThat(application).doesNotContain(
            "com.example.learning.auth.OtpService",
            "com.example.learning.auth.otp"
        );
    }

    private String loggerLevel(Element scope, String loggerName) {
        for (Element logger : childElements(scope, "logger")) {
            if (loggerName.equals(logger.getAttribute("name"))) {
                return logger.getAttribute("level");
            }
        }
        return null;
    }

    private Element springProfile(Document document, String profileName) {
        for (Element profile : childElements(document.getDocumentElement(), "springProfile")) {
            if (profileName.equals(profile.getAttribute("name"))) {
                return profile;
            }
        }
        return null;
    }

    private List<Element> childElements(Element parent, String tagName) {
        List<Element> elements = new ArrayList<>();
        var nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element element && tagName.equals(element.getTagName())) {
                elements.add(element);
            }
        }
        return elements;
    }

    private List<String> logStatements(String source) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = null;
        for (String line : source.lines().toList()) {
            String stripped = line.strip();
            if (current == null
                && (stripped.contains("log.info")
                    || stripped.contains("log.debug")
                    || stripped.contains("log.warn")
                    || stripped.contains("log.error"))) {
                current = new StringBuilder(stripped);
            } else if (current != null) {
                current.append(' ').append(stripped);
            }
            if (current != null && stripped.endsWith(";")) {
                statements.add(current.toString());
                current = null;
            }
        }
        return statements;
    }
}
