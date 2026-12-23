package com.example.learning.modules.rag;

import com.example.learning.common.exception.BizException;

import lombok.extern.slf4j.Slf4j;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hslf.usermodel.HSLFShape;
import org.apache.poi.hslf.usermodel.HSLFSlide;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hslf.usermodel.HSLFTextShape;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 文档解析与切分子服务：负责按文件类型抽取文本、清洗并切分为可向量化的片段。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class DocumentParseSubService {

    public boolean supportsType(String ext) {
        String type = ext == null ? "" : ext.toLowerCase();
        return switch (type) {
            case "pdf", "txt", "md", "docx", "doc", "pptx", "ppt" -> true;
            default -> false;
        };
    }

    public List<PageText> parseByType(String ext, byte[] data) {
        String type = ext == null ? "" : ext.toLowerCase();
        try {
            return switch (type) {
                case "pdf" -> parsePdf(data);
                case "txt" -> List.of(new PageText(1, cleanText(new String(data, StandardCharsets.UTF_8))));
                case "md" -> List.of(new PageText(1, stripMarkdown(new String(data, StandardCharsets.UTF_8))));
                case "docx" -> parseDocx(data);
                case "doc" -> parseDoc(data);
                case "pptx" -> parsePptx(data);
                case "ppt" -> parsePpt(data);
                default -> throw new BizException(400, "不支持的文件类型：" + type);
            };
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(500, "文档解析失败：" + ex.getMessage());
        }
    }

    public List<ChunkPayload> buildChunks(List<PageText> pages) {
        List<ChunkPayload> chunks = new ArrayList<>();
        int idx = 0;
        for (PageText page : pages) {
            if (page == null || !StringUtils.hasText(page.text())) {
                continue;
            }
            List<String> parts = TextSplitter.split(page.text(), 200, 500);
            for (String part : parts) {
                chunks.add(new ChunkPayload(++idx, page.page(), part));
            }
        }
        return chunks;
    }

    private List<PageText> parseDocx(byte[] data) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(data))) {
            String content = doc.getParagraphs().stream()
                .map(p -> cleanText(p.getText()))
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("\n"));
            return List.of(new PageText(1, content));
        }
    }

    private List<PageText> parseDoc(byte[] data) throws Exception {
        try (WordExtractor extractor = new WordExtractor(new ByteArrayInputStream(data))) {
            String[] paragraphs = extractor.getParagraphText();
            String joined = paragraphs == null ? "" : String.join("\n", paragraphs);
            return List.of(new PageText(1, cleanText(joined)));
        }
    }

    private List<PageText> parsePdf(byte[] data) throws Exception {
        try (PDDocument document = Loader.loadPDF(data)) {
            int total = document.getNumberOfPages();
            List<PageText> pages = new ArrayList<>();
            PDFTextStripper stripper = new PDFTextStripper();
            for (int i = 1; i <= total; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                pages.add(new PageText(i, cleanText(stripper.getText(document))));
            }
            return pages;
        }
    }

    private List<PageText> parsePptx(byte[] data) throws Exception {
        try (XMLSlideShow slideShow = new XMLSlideShow(new ByteArrayInputStream(data))) {
            List<PageText> pages = new ArrayList<>();
            int page = 1;
            for (XSLFSlide slide : slideShow.getSlides()) {
                StringBuilder sb = new StringBuilder();
                for (XSLFShape shape : slide.getShapes()) {
                    if (shape instanceof XSLFTextShape textShape) {
                        sb.append(textShape.getText()).append("\n");
                    }
                }
                pages.add(new PageText(page++, cleanText(sb.toString())));
            }
            return pages;
        }
    }

    private List<PageText> parsePpt(byte[] data) throws Exception {
        try (HSLFSlideShow slideShow = new HSLFSlideShow(new ByteArrayInputStream(data))) {
            List<PageText> pages = new ArrayList<>();
            int page = 1;
            for (HSLFSlide slide : slideShow.getSlides()) {
                StringBuilder sb = new StringBuilder();
                for (HSLFShape shape : slide.getShapes()) {
                    if (shape instanceof HSLFTextShape textShape) {
                        sb.append(textShape.getText()).append("\n");
                    }
                }
                pages.add(new PageText(page++, cleanText(sb.toString())));
            }
            return pages;
        }
    }

    private String cleanText(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text
            .replace('\u00A0', ' ')
            .replaceAll("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]", " ")
            .replaceAll("[\\t ]{2,}", " ")
            .replaceAll("\\n{2,}", "\n")
            .trim();
    }

    private String stripMarkdown(String text) {
        String cleaned = cleanText(text);
        cleaned = cleaned.replaceAll("(?m)^\\s{0,3}([#*>\\-+])\\s*", "");
        cleaned = cleaned.replaceAll("`{1,3}([^`]*)`", "$1");
        cleaned = cleaned.replaceAll("\\*\\*([^*]+)\\*\\*", "$1");
        cleaned = cleaned.replaceAll("\\*([^*]+)\\*", "$1");
        cleaned = cleaned.replaceAll("!\\[[^]]*]\\([^)]*\\)", "");
        cleaned = cleaned.replaceAll("\\[([^]]*)]\\([^)]*\\)", "$1");
        return cleaned;
    }

    public record PageText(int page, String text) {
    }

    public record ChunkPayload(int index, Integer page, String content) {
    }

    public record ExtractedFigure(int pageNumber,
                                  int figureIndex,
                                  String caption,
                                  int width,
                                  int height,
                                  String sha256Hex,
                                  byte[] pngBytes) {
    }

    private static final int MIN_FIGURE_WIDTH = 120;
    private static final int MIN_FIGURE_HEIGHT = 120;
    private static final int MAX_FIGURES_PER_PDF = 40;
    private static final Pattern FIGURE_CAPTION_PATTERN =
        Pattern.compile("(?m)(?:^|\\n)\\s*((?:图|Figure|Fig\\.?)\\s*\\d+(?:[.\\-]\\d+)?[^\\n]{0,80})");

    /**
     * 从 PDF 中提取高质量配图：过滤宽高低于 120px 的小图标，按 SHA-256 去重重复水印/页眉，
     * 并结合同页文本匹配“图 X / Figure X”图注。
     */
    public List<ExtractedFigure> extractPdfFigures(byte[] data, List<PageText> pages) {
        if (data == null || data.length == 0) {
            return List.of();
        }
        Map<Integer, String> pageTextMap = new HashMap<>();
        if (pages != null) {
            for (PageText page : pages) {
                if (page != null) {
                    pageTextMap.put(page.page(), page.text() == null ? "" : page.text());
                }
            }
        }
        List<ExtractedFigure> results = new ArrayList<>();
        Set<String> seenHashes = new HashSet<>();
        try (PDDocument document = Loader.loadPDF(data)) {
            int totalPages = document.getNumberOfPages();
            for (int pageNum = 1; pageNum <= totalPages && results.size() < MAX_FIGURES_PER_PDF; pageNum++) {
                PDPage page = document.getPage(pageNum - 1);
                List<String> pageCaptions = extractPageCaptions(pageTextMap.getOrDefault(pageNum, ""));
                List<PDImageXObject> pageImages = new ArrayList<>();
                collectImagesFromResources(page.getResources(), pageImages, 0);
                int pageFigureIdx = 0;
                for (PDImageXObject imageXObject : pageImages) {
                    if (results.size() >= MAX_FIGURES_PER_PDF) {
                        break;
                    }
                    int width = imageXObject.getWidth();
                    int height = imageXObject.getHeight();
                    if (width < MIN_FIGURE_WIDTH || height < MIN_FIGURE_HEIGHT) {
                        continue;
                    }
                    BufferedImage buffered = imageXObject.getImage();
                    if (buffered == null) {
                        continue;
                    }
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    if (!ImageIO.write(buffered, "png", baos)) {
                        continue;
                    }
                    byte[] pngBytes = baos.toByteArray();
                    if (pngBytes.length == 0) {
                        continue;
                    }
                    String hash = sha256Hex(pngBytes);
                    if (!seenHashes.add(hash)) {
                        continue;
                    }
                    String caption = pageFigureIdx < pageCaptions.size()
                        ? pageCaptions.get(pageFigureIdx)
                        : fallbackPageCaption(pageTextMap.get(pageNum), pageNum);
                    pageFigureIdx++;
                    results.add(new ExtractedFigure(pageNum, pageFigureIdx, caption, width, height, hash, pngBytes));
                }
            }
        } catch (Exception ex) {
            log.warn("[RAG][FIGURE] PDF figure extraction failed: {}", ex.getMessage());
        }
        return results;
    }

    private void collectImagesFromResources(PDResources resources, List<PDImageXObject> out, int depth) {
        if (resources == null || depth > 2 || out.size() >= MAX_FIGURES_PER_PDF) {
            return;
        }
        for (COSName name : resources.getXObjectNames()) {
            if (out.size() >= MAX_FIGURES_PER_PDF) {
                break;
            }
            try {
                PDXObject xObject = resources.getXObject(name);
                if (xObject instanceof PDImageXObject img) {
                    out.add(img);
                } else if (xObject instanceof PDFormXObject form && form.getResources() != null) {
                    collectImagesFromResources(form.getResources(), out, depth + 1);
                }
            } catch (Exception ignored) {
                // Skip malformed XObject silently
            }
        }
    }

    private List<String> extractPageCaptions(String pageText) {
        if (!StringUtils.hasText(pageText)) {
            return List.of();
        }
        List<String> captions = new ArrayList<>();
        Matcher matcher = FIGURE_CAPTION_PATTERN.matcher(pageText);
        while (matcher.find()) {
            String cap = cleanText(matcher.group(1));
            if (StringUtils.hasText(cap)) {
                captions.add(cap.length() > 120 ? cap.substring(0, 120) : cap);
            }
        }
        return captions;
    }

    private String fallbackPageCaption(String pageText, int pageNum) {
        if (StringUtils.hasText(pageText)) {
            for (String line : pageText.split("\\R")) {
                String trimmed = cleanText(line);
                if (trimmed.length() >= 4) {
                    return trimmed.length() > 80 ? trimmed.substring(0, 80) : trimmed;
                }
            }
        }
        return "第 " + pageNum + " 页讲义图示";
    }

    private String sha256Hex(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
