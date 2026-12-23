package com.example.learning.modules.rag;

import com.example.learning.ai.AiChatSubService;
import com.example.learning.ai.AiController;
import com.example.learning.ai.AiModelInvoker;
import com.example.learning.ai.AiQuizSubService;
import com.example.learning.ai.EvidenceChainService;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DocumentFigureExtractionAndAuthTest {

    @TempDir
    Path tempDir;

    private JdbcTemplate jdbc;
    private EnrollMapper enrollMapper;
    private CourseMapper courseMapper;
    private DocumentFigureService figureService;
    private DocumentParseSubService parseService;

    @BeforeEach
    void setup() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:m4fig_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
            CREATE TABLE document (
                id BIGINT PRIMARY KEY,
                user_id BIGINT,
                course_id BIGINT,
                class_id BIGINT,
                visibility VARCHAR(20),
                file_name VARCHAR(255),
                file_type VARCHAR(64),
                file_url VARCHAR(500),
                file_path VARCHAR(500),
                status VARCHAR(32),
                chunk_count INT
            )
            """);
        jdbc.execute("""
            CREATE TABLE qa_chunk (
                id BIGINT AUTO_INCREMENT PRIMARY KEY,
                source VARCHAR(128),
                content TEXT,
                meta VARCHAR(1000)
            )
            """);
        jdbc.execute("""
            CREATE TABLE document_figure (
                id BIGINT AUTO_INCREMENT PRIMARY KEY,
                document_id BIGINT NOT NULL,
                course_id BIGINT,
                page_number INT NOT NULL,
                figure_index INT NOT NULL,
                caption TEXT,
                image_path VARCHAR(500) NOT NULL,
                image_hash VARCHAR(64) NOT NULL,
                width INT NOT NULL DEFAULT 0,
                height INT NOT NULL DEFAULT 0,
                nearby_chunk_id BIGINT,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """);

        enrollMapper = mock(EnrollMapper.class);
        courseMapper = mock(CourseMapper.class);
        figureService = new DocumentFigureService(
            jdbc,
            courseMapper,
            enrollMapper,
            mock(ClassMemberMapper.class),
            mock(ClassroomMapper.class),
            tempDir.toString()
        );
        parseService = new DocumentParseSubService();
    }

    @Test
    void extractsLargeUniquePdfFigureFiltersIconsAndDeduplicatesDuplicates() throws Exception {
        byte[] largePng = createSolidPng(160, 140, Color.BLUE);
        byte[] iconPng = createSolidPng(40, 40, Color.RED);
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument()) {
            PDPage p1 = new PDPage();
            doc.addPage(p1);
            PDImageXObject largeImg = PDImageXObject.createFromByteArray(doc, largePng, "fig1.png");
            PDImageXObject iconImg = PDImageXObject.createFromByteArray(doc, iconPng, "icon.png");
            try (PDPageContentStream cs = new PDPageContentStream(doc, p1)) {
                cs.drawImage(largeImg, 50, 400, 160, 140);
                cs.drawImage(iconImg, 50, 50, 40, 40);
            }
            // Page 2 repeats identical large image (watermark/header case) -> should be deduplicated
            PDPage p2 = new PDPage();
            doc.addPage(p2);
            PDImageXObject dupImg = PDImageXObject.createFromByteArray(doc, largePng, "dup.png");
            try (PDPageContentStream cs2 = new PDPageContentStream(doc, p2)) {
                cs2.drawImage(dupImg, 50, 400, 160, 140);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        List<DocumentParseSubService.PageText> pages = List.of(
            new DocumentParseSubService.PageText(1, "本章核心内容：\n图 1 二叉树遍历示意图\n后续正文"),
            new DocumentParseSubService.PageText(2, "第二页正文")
        );

        List<DocumentParseSubService.ExtractedFigure> extracted = parseService.extractPdfFigures(pdfBytes, pages);
        assertThat(extracted).hasSize(1);
        var fig = extracted.get(0);
        assertThat(fig.pageNumber()).isEqualTo(1);
        assertThat(fig.width()).isEqualTo(160);
        assertThat(fig.height()).isEqualTo(140);
        assertThat(fig.caption()).contains("图 1 二叉树遍历示意图");
    }

    @Test
    void enforcesFigureImageAuthorizationAndRejectsPathTraversal() {
        jdbc.update("""
            INSERT INTO document (id, user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count)
            VALUES (10, 5, 100, NULL, 'course', 'slides.pdf', 'pdf', '/files/slides.pdf', 'documents/slides.pdf', 'READY', 2)
            """);
        jdbc.update("""
            INSERT INTO qa_chunk (id, source, content, meta)
            VALUES (201, 'doc:10', '二叉树定义', '{"page":1}')
            """);

        byte[] png = createSolidPngUnchecked(150, 120);
        var saved = figureService.saveExtractedFigures(10L, 100L, List.of(
            new DocumentParseSubService.ExtractedFigure(1, 1, "图 1 二叉树", 150, 120, "hash123", png)
        ));
        assertThat(saved).hasSize(1);
        Long figId = saved.get(0).id();
        assertThat(saved.get(0).nearbyChunkId()).isEqualTo(201L);
        assertThat(saved.get(0).imageUrl()).isEqualTo("/api/rag/figures/" + figId + "/image");

        // Enrolled student -> 200 bytes
        when(enrollMapper.selectCount(any())).thenReturn(1L);
        var enrolledStudent = auth(21L, "STUDENT");
        byte[] loaded = figureService.loadAuthorizedFigureImage(figId, enrolledStudent);
        assertThat(loaded).isEqualTo(png);

        // Unenrolled student -> 403
        when(enrollMapper.selectCount(any())).thenReturn(0L);
        var outsider = auth(99L, "STUDENT");
        assertThatThrownBy(() -> figureService.loadAuthorizedFigureImage(figId, outsider))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);

        // Path traversal in DB row -> 403
        jdbc.update("""
            INSERT INTO document_figure (id, document_id, course_id, page_number, figure_index, caption, image_path, image_hash, width, height)
            VALUES (999, 10, 100, 1, 2, 'bad', '../../secret.png', 'h', 120, 120)
            """);
        var admin = auth(1L, "ADMIN");
        assertThatThrownBy(() -> figureService.loadAuthorizedFigureImage(999L, admin))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
    }

    @Test
    @SuppressWarnings("unchecked")
    void quizGenerationAttachesCourseFiguresWhenIncludeFiguresIsTrue() {
        jdbc.update("""
            INSERT INTO document (id, user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count)
            VALUES (11, 5, 100, NULL, 'course', 'lec.pdf', 'pdf', '/files/lec.pdf', 'documents/lec.pdf', 'READY', 1)
            """);
        byte[] png = createSolidPngUnchecked(150, 130);
        figureService.saveExtractedFigures(11L, 100L, List.of(
            new DocumentParseSubService.ExtractedFigure(2, 1, "图 2 红黑树左旋示意图", 150, 130, "h2", png)
        ));

        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(true);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        Section section = new Section();
        section.setId(55L);
        section.setCourseId(100L);
        when(sectionMapper.selectById(55L)).thenReturn(section);
        ObjectProvider<SectionMapper> sectionProvider = mock(ObjectProvider.class);
        when(sectionProvider.getIfAvailable()).thenReturn(sectionMapper);

        AiQuizSubService quizSub = new AiQuizSubService(invoker, mock(AiChatSubService.class), mock(ObjectProvider.class));
        quizSub.setSectionMapperProvider(sectionProvider);
        quizSub.setDocumentFigureService(figureService);

        AiController.QuizGenerateResponse resp = quizSub.generateQuizEnhanced(
            55L, List.of("choice"), 2, "medium", true, true);
        assertThat(resp.questions()).hasSize(2);
        assertThat(resp.questions().get(0).get("figureCaption")).isEqualTo("图 2 红黑树左旋示意图");
        assertThat(String.valueOf(resp.questions().get(0).get("figureUrl"))).startsWith("/api/rag/figures/");
    }

    private UsernamePasswordAuthenticationToken auth(Long userId, String role) {
        var principal = User.withUsername(String.valueOf(userId)).password("pw").authorities(role).build();
        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }

    private byte[] createSolidPng(int w, int h, Color c) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(c);
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private byte[] createSolidPngUnchecked(int w, int h) {
        try {
            return createSolidPng(w, h, Color.DARK_GRAY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
