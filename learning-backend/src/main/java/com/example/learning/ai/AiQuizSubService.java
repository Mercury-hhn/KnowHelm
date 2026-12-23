package com.example.learning.ai;

import lombok.extern.slf4j.Slf4j;
import com.example.learning.common.exception.BizException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * AI 题目生成子服务：负责练习题生成、增强版题目生成、试卷模仿出题及题目验证。
 */
@Slf4j
@Service
public class AiQuizSubService {

    private static final int MAX_ENHANCED_QUIZ_BATCH_SIZE = 2;

    private final AiModelInvoker invoker;
    private final AiChatSubService chatSubService;
    private final ObjectProvider<EvidenceChainService> evidenceChainServiceProvider;
    private ObjectProvider<com.example.learning.modules.course.mapper.SectionMapper> sectionMapperProvider;
    @Autowired(required = false)
    private com.example.learning.modules.rag.DocumentFigureService documentFigureService;

    public AiQuizSubService(AiModelInvoker invoker,
                            AiChatSubService chatSubService,
                            ObjectProvider<EvidenceChainService> evidenceChainServiceProvider) {
        this.invoker = invoker;
        this.chatSubService = chatSubService;
        this.evidenceChainServiceProvider = evidenceChainServiceProvider;
    }

    @Autowired(required = false)
    public void setSectionMapperProvider(
            ObjectProvider<com.example.learning.modules.course.mapper.SectionMapper> sectionMapperProvider) {
        this.sectionMapperProvider = sectionMapperProvider;
    }

    public void setDocumentFigureService(com.example.learning.modules.rag.DocumentFigureService documentFigureService) {
        this.documentFigureService = documentFigureService;
    }

    /**
     * 根据章节上下文生成练习题列表：无模型时返回 Mock 数据，真实环境则调用大模型生成结构化题目。
     */
    public List<Map<String, Object>> generateQuiz(Long sectionId, List<String> types, int count) {
        List<String> normalizedTypes = normalizeRequestedTypes(types);
        invoker.ensureCapability("AI 题目生成");
        if (invoker.isMock()) {
            return generateMockQuestions(count, normalizedTypes, "medium");
        }
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("你是一名教学设计师，请返回 JSON 数组，包含 type, stem, options, answer 字段。"));

        StringBuilder prompt = new StringBuilder();
        String sectionSummary = chatSubService.buildSectionContext(sectionId);
        if (!sectionSummary.isBlank()) {
            prompt.append(sectionSummary).append("\n\n");
        }
        prompt.append("题型需求：").append(normalizedTypes.isEmpty() ? "不限" : normalizedTypes);
        prompt.append("，请生成 ").append(count).append(" 道练习题。");
        messages.add(new UserMessage(prompt.toString()));

        if (log.isInfoEnabled()) {
            log.info("[AI] quiz request | sectionId={} | types={} | count={}", sectionId, normalizedTypes, count);
        }
        String raw = invoker.callWithTimeout(() ->
            invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
        List<Map<String, Object>> items = JsonUtils.parseList(raw);
        List<Map<String, Object>> normalized = normalizeQuizItems(items, normalizedTypes);
        if (log.isInfoEnabled()) {
            log.info("[AI] quiz response | sectionId={} | rawLength={} | generated={}",
                sectionId, textLength(raw), normalized.size());
        }
        return normalized;
    }

    /**
     * 增强版题目生成：支持难度分级和自动验证。
     */
    public AiController.QuizGenerateResponse generateQuizEnhanced(
            Long sectionId,
            List<String> types,
            int count,
            String difficulty,
            boolean autoValidate) {
        return generateQuizEnhanced(sectionId, types, count, difficulty, autoValidate, false);
    }

    /**
     * 增强版题目生成：支持难度分级、自动验证与讲义配图关联。
     */
    public AiController.QuizGenerateResponse generateQuizEnhanced(
            Long sectionId,
            List<String> types,
            int count,
            String difficulty,
            boolean autoValidate,
            boolean includeFigures) {

        long startTime = System.currentTimeMillis();
        List<String> normalizedTypes = normalizeRequestedTypes(types);
        String normalizedDifficulty = normalizeDifficulty(difficulty);
        List<com.example.learning.modules.rag.DocumentFigureService.DocumentFigureView> candidateFigures =
            includeFigures ? loadCandidateCourseFigures(sectionId) : List.of();

        invoker.ensureCapability("AI 题目生成");
        if (invoker.isMock()) {
            List<Map<String, Object>> normalized = generateMockQuestions(count, normalizedTypes, normalizedDifficulty);
            if (!candidateFigures.isEmpty()) {
                attachQuestionFigures(normalized, candidateFigures);
            }
            int validatedCount = normalized.size();
            double passRate = normalized.isEmpty() ? 0.0 : (double) validatedCount / normalized.size();
            return new AiController.QuizGenerateResponse(
                normalized, count, normalized.size(), validatedCount,
                passRate, System.currentTimeMillis() - startTime, true, List.of()
            );
        }
        String sectionSummary = appendFigureContext(chatSubService.buildSectionContext(sectionId), candidateFigures);
        List<Map<String, Object>> normalized = new ArrayList<>();
        List<String> plannedTypes = planQuestionTypes(normalizedTypes, count);
        int batchNo = 1;

        if (log.isInfoEnabled()) {
            log.info("[AI] quiz enhanced | sectionId={} | types={} | difficulty={} | count={}",
                sectionId, normalizedTypes, normalizedDifficulty, count);
        }

        while (normalized.size() < count) {
            int batchCount = Math.min(MAX_ENHANCED_QUIZ_BATCH_SIZE, count - normalized.size());
            List<String> batchTypes = sliceQuestionTypes(plannedTypes, normalized.size(), batchCount);
            List<Message> messages = buildEnhancedQuizMessages(
                sectionSummary,
                batchTypes.isEmpty() ? normalizedTypes : batchTypes,
                normalizedDifficulty,
                batchCount
            );
            try {
                String raw = invoker.callWithTimeout("quiz-generate", () ->
                    invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
                List<Map<String, Object>> items = JsonUtils.parseList(raw);
                List<Map<String, Object>> batchItems = normalizeQuizItems(items, batchTypes.isEmpty() ? normalizedTypes : batchTypes);
                if (batchItems.isEmpty()) {
                    log.warn("[AI] quiz enhanced batch empty | sectionId={} | batchNo={} | requested={}",
                        sectionId, batchNo, batchCount);
                    break;
                }
                normalized.addAll(batchItems);
                batchNo++;
            } catch (BizException ex) {
                if (normalized.isEmpty()) {
                    throw ex;
                }
                log.warn("[AI] quiz enhanced partial result | sectionId={} | generated={} | requested={} | code={} | msg={}",
                    sectionId, normalized.size(), count, ex.getCode(), ex.getMessage());
                break;
            }
        }
        if (normalized.size() > count) {
            normalized = new ArrayList<>(normalized.subList(0, count));
        }

        // 添加难度标签
        for (Map<String, Object> item : normalized) {
            item.put("difficulty", normalizedDifficulty);
        }

        // 自动验证
        int validatedCount = normalized.size();
        if (autoValidate && !normalized.isEmpty()) {
            validatedCount = 0;
            for (Map<String, Object> item : normalized) {
                AiController.QuizValidateResponse validation = validateQuizQuestion(toValidateRequest(item));
                item.put("validationStatus", validation.valid());
                item.put("validationMessage", validation.message());
                if (validation.valid()) {
                    validatedCount++;
                }
            }
        }

        double passRate = normalized.isEmpty() ? 0.0 : (double) validatedCount / normalized.size();
        if (!candidateFigures.isEmpty()) {
            attachQuestionFigures(normalized, candidateFigures);
        }
        attachQuestionEvidence(sectionId, normalized);
        List<EvidenceItem> evidence = collectBatchEvidence(normalized);
        return new AiController.QuizGenerateResponse(
            normalized, count, normalized.size(), validatedCount,
            passRate, System.currentTimeMillis() - startTime, false, evidence
        );
    }

    private List<com.example.learning.modules.rag.DocumentFigureService.DocumentFigureView> loadCandidateCourseFigures(Long sectionId) {
        if (documentFigureService == null || sectionId == null) {
            return List.of();
        }
        com.example.learning.modules.course.mapper.SectionMapper sectionMapper = sectionMapper();
        if (sectionMapper == null) {
            return List.of();
        }
        com.example.learning.modules.course.entity.Section section = sectionMapper.selectById(sectionId);
        if (section == null || section.getCourseId() == null) {
            return List.of();
        }
        return documentFigureService.findFiguresByCourse(section.getCourseId(), 5);
    }

    private String appendFigureContext(
            String sectionSummary,
            List<com.example.learning.modules.rag.DocumentFigureService.DocumentFigureView> figures) {
        if (figures == null || figures.isEmpty()) {
            return sectionSummary;
        }
        StringBuilder sb = new StringBuilder(sectionSummary == null ? "" : sectionSummary);
        sb.append("\n\n【可参考课程讲义配图】\n");
        for (int i = 0; i < figures.size(); i++) {
            var fig = figures.get(i);
            sb.append(i + 1)
              .append(". 第 ")
              .append(fig.pageNumber())
              .append(" 页：")
              .append(StringUtils.hasText(fig.caption()) ? fig.caption() : "讲义图示")
              .append("（figureId=")
              .append(fig.id())
              .append("）\n");
        }
        sb.append("如需结合图示考查概念，可在题干中自然引用上述图表，并在解析中说明对应图号。");
        return sb.toString();
    }

    private void attachQuestionFigures(
            List<Map<String, Object>> questions,
            List<com.example.learning.modules.rag.DocumentFigureService.DocumentFigureView> figures) {
        if (questions == null || questions.isEmpty() || figures == null || figures.isEmpty()) {
            return;
        }
        for (int i = 0; i < questions.size(); i++) {
            Map<String, Object> q = questions.get(i);
            if (q == null) {
                continue;
            }
            var fig = figures.get(i % figures.size());
            q.put("figureId", fig.id());
            q.put("figureUrl", fig.imageUrl());
            q.put("figureCaption", fig.caption());
            q.put("figurePage", fig.pageNumber());
        }
    }

    /**
     * 验证单道题目的答案正确性。
     */
    public AiController.QuizValidateResponse validateQuizQuestion(AiController.QuizValidateRequest question) {
        String stem = question == null || question.stem() == null ? "" : question.stem().trim();
        String answer = question == null || question.answer() == null ? "" : question.answer().trim();
        String type = question == null || question.type() == null ? "text" : question.type();
        List<String> options = question == null || question.options() == null ? List.of() : question.options();

        List<String> errors = new ArrayList<>();

        if (stem.isEmpty()) {
            errors.add("题干为空");
        }
        if (answer.isEmpty()) {
            errors.add("答案为空");
        }

        // 选择题特殊验证
        if ("choice".equals(type)) {
            List<String> optList = options.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
            if (optList.size() < 2) {
                errors.add("选项少于2个");
            } else {
                String upperAnswer = answer.toUpperCase();
                boolean answerValid = optList.stream()
                    .anyMatch(opt -> opt.toUpperCase().startsWith(upperAnswer)
                        || upperAnswer.length() == 1 && "ABCDEF".contains(upperAnswer));
                if (!answerValid && answer.length() > 1) {
                    answerValid = optList.stream().anyMatch(opt -> opt.contains(answer));
                }
                if (!answerValid) {
                    errors.add("答案不在选项中");
                }
            }
        }

        boolean valid = errors.isEmpty();
        return new AiController.QuizValidateResponse(
            valid,
            valid ? "验证通过" : String.join("; ", errors),
            errors
        );
    }

    private AiController.QuizValidateRequest toValidateRequest(Map<String, Object> question) {
        if (question == null) {
            return new AiController.QuizValidateRequest("", "text", List.of(), "");
        }
        String stem = question.get("stem") != null ? question.get("stem").toString() : "";
        String answer = question.get("answer") != null ? question.get("answer").toString() : "";
        String type = question.get("type") != null ? question.get("type").toString() : "text";
        List<String> options = normalizeQuizOptions(question.get("options"));
        return new AiController.QuizValidateRequest(stem, type, options, answer);
    }

    /**
     * Mimic Mode: 从PDF试卷提取题目风格并生成相似题目。
     */
    public AiController.QuizGenerateResponse mimicExamQuestions(
            org.springframework.web.multipart.MultipartFile file,
            int count,
            Long courseId) {

        long startTime = System.currentTimeMillis();

        if (invoker.isMock()) {
            String pdfContent = parsePdfContent(file);
            if (pdfContent.isEmpty()) {
                List<Map<String, Object>> empty = List.of();
                return new AiController.QuizGenerateResponse(
                    empty, count, 0, 0, 0.0, System.currentTimeMillis() - startTime, true, List.of()
                );
            }
            List<Map<String, Object>> normalized = generateMockQuestions(count, List.of("choice"), "medium");
            for (Map<String, Object> item : normalized) {
                item.put("mimicSource", file.getOriginalFilename());
            }
            return new AiController.QuizGenerateResponse(
                normalized, count, normalized.size(), normalized.size(),
                1.0, System.currentTimeMillis() - startTime, true, List.of()
            );
        }

        invoker.ensureCapability("AI 试卷仿写");

        String pdfContent = parsePdfContent(file);
        if (pdfContent.isEmpty()) {
            List<Map<String, Object>> empty = List.of();
            return new AiController.QuizGenerateResponse(
                empty, count, 0, 0, 0.0, System.currentTimeMillis() - startTime, false, List.of()
            );
        }

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("""
            你是一名专业的教学设计师。用户将提供一份试卷的内容，请分析其题目风格（题型、难度、考察方式），
            然后生成相同风格的新题目。
            
            输出要求：严格按照JSON数组格式，每道题包含：
            - type: 题型 (choice/blank/essay)
            - stem: 题干
            - options: 选项数组（选择题）
            - answer: 正确答案
            - explanation: 答案解析
            - mimicNote: 模仿了原试卷的哪些特点
            """));

        String userPrompt = "以下是试卷内容：\n\n" + truncateText(pdfContent, 3000) + "\n\n请生成 " + count + " 道风格相似的新题目。";
        messages.add(new UserMessage(userPrompt));

        log.info("[AI] mimic exam | filename={} | count={}", file.getOriginalFilename(), count);

        String raw = invoker.callWithTimeout(() ->
            invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
        List<Map<String, Object>> items = JsonUtils.parseList(raw);
        List<Map<String, Object>> normalized = normalizeQuizItems(items, List.of());

        for (Map<String, Object> item : normalized) {
            item.put("mimicSource", file.getOriginalFilename());
        }

        Long sectionId = resolveSectionId(courseId);
        attachQuestionEvidence(sectionId, normalized);
        List<EvidenceItem> evidence = collectBatchEvidence(normalized);
        return new AiController.QuizGenerateResponse(
            normalized, count, normalized.size(), normalized.size(),
            1.0, System.currentTimeMillis() - startTime, false, evidence
        );
    }

    // ========== Helper Methods ==========

    private String normalizeDifficulty(String difficulty) {
        if (difficulty == null) return "medium";
        return switch (difficulty.toLowerCase()) {
            case "easy", "简单" -> "easy";
            case "hard", "困难", "difficult" -> "hard";
            default -> "medium";
        };
    }

    private List<String> normalizeRequestedTypes(List<String> types) {
        if (types == null || types.isEmpty()) {
            return List.of();
        }
        return types.stream()
            .filter(StringUtils::hasText)
            .map(type -> normalizeQuizType(type, List.of(), null))
            .distinct()
            .toList();
    }

    private List<String> planQuestionTypes(List<String> requestedTypes, int count) {
        if (requestedTypes == null || requestedTypes.isEmpty() || count <= 0) {
            return List.of();
        }
        int baseCount = count / requestedTypes.size();
        int remainder = count % requestedTypes.size();
        List<String> result = new ArrayList<>(count);
        for (int typeIndex = 0; typeIndex < requestedTypes.size(); typeIndex++) {
            int typeCount = baseCount + (typeIndex < remainder ? 1 : 0);
            for (int i = 0; i < typeCount; i++) {
                result.add(requestedTypes.get(typeIndex));
            }
        }
        return result;
    }

    private List<String> sliceQuestionTypes(List<String> plannedTypes, int offset, int count) {
        if (plannedTypes == null || plannedTypes.isEmpty() || count <= 0 || offset >= plannedTypes.size()) {
            return List.of();
        }
        int toIndex = Math.min(offset + count, plannedTypes.size());
        return new ArrayList<>(plannedTypes.subList(offset, toIndex));
    }

    private String buildEnhancedSystemPrompt(List<String> types, String difficulty) {
        String typeDesc = types.isEmpty() ? "不限题型" : String.join("/", types);
        String diffDesc = switch (difficulty) {
            case "easy" -> "简单（基础概念理解、记忆性内容）";
            case "hard" -> "困难（综合应用、拓展思考、多知识点融合）";
            default -> "中等（知识应用、常规计算）";
        };

        return """
            你是一名专业的教学设计师，请生成高质量的练习题目。
            
            ## 输出要求
            严格按照JSON数组格式输出，每道题包含以下字段：
            - type: 题型 (%s)
            - stem: 题干（清晰明确）
            - options: 选项数组（选择题需4个选项）
            - answer: 正确答案
            - explanation: 答案解析（详细说明）
            
            ## 难度要求
            %s
            
            ## 质量标准
            1. 题干清晰无歧义
            2. 选项互斥且有区分度
            3. 干扰项具有迷惑性但可排除
            4. 解析能帮助学生理解知识点
            5. 如果题型列表包含多个值，必须按列表顺序逐题生成，不允许全部改成选择题
            """.formatted(typeDesc, diffDesc);
    }

    private List<Message> buildEnhancedQuizMessages(
            String sectionSummary,
            List<String> normalizedTypes,
            String normalizedDifficulty,
            int count) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(buildEnhancedSystemPrompt(normalizedTypes, normalizedDifficulty)));

        StringBuilder prompt = new StringBuilder();
        if (StringUtils.hasText(sectionSummary)) {
            prompt.append(sectionSummary).append("\n\n");
        }
        prompt.append("请生成 ").append(count).append(" 道练习题。");
        if (normalizedTypes != null && !normalizedTypes.isEmpty()) {
            prompt.append("\n本批次题型顺序必须是：").append(String.join("、", normalizedTypes)).append("。");
        }
        messages.add(new UserMessage(prompt.toString()));
        return messages;
    }

    private void attachQuestionEvidence(Long sectionId, List<Map<String, Object>> questions) {
        if (questions == null || questions.isEmpty()) {
            return;
        }
        for (Map<String, Object> question : questions) {
            if (question == null) {
                continue;
            }
            String stem = question.get("stem") == null ? "" : String.valueOf(question.get("stem"));
            List<EvidenceItem> evidence = collectEvidence(sectionId, stem);
            question.put("evidence", evidence);
        }
    }

    private List<EvidenceItem> collectBatchEvidence(List<Map<String, Object>> questions) {
        if (questions == null || questions.isEmpty()) {
            return List.of();
        }
        Map<String, EvidenceItem> merged = new java.util.LinkedHashMap<>();
        for (Map<String, Object> question : questions) {
            Object rawEvidence = question == null ? null : question.get("evidence");
            if (!(rawEvidence instanceof List<?> list)) {
                continue;
            }
            for (Object item : list) {
                if (item instanceof EvidenceItem evidenceItem) {
                    merged.putIfAbsent((evidenceItem.type() == null ? "evidence" : evidenceItem.type()) + ":" + evidenceItem.sourceId(), evidenceItem);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    private List<EvidenceItem> collectEvidence(Long sectionId, String queryText) {
        EvidenceChainService evidenceChainService = evidenceChainServiceProvider.getIfAvailable();
        com.example.learning.modules.course.mapper.SectionMapper sectionMapper = sectionMapper();
        if (evidenceChainService == null || sectionId == null || sectionMapper == null) {
            return List.of();
        }
        com.example.learning.modules.course.entity.Section section = sectionMapper.selectById(sectionId);
        if (section == null || section.getCourseId() == null) {
            return List.of();
        }
        StringBuilder query = new StringBuilder();
        if (StringUtils.hasText(queryText)) {
            query.append(queryText);
        }
        if (query.length() == 0 && StringUtils.hasText(section.getTitle())) {
            query.append(section.getTitle());
        }
        return evidenceChainService.collectCourseEvidence(section.getCourseId(), null, query.toString());
    }

    private Long resolveSectionId(Long courseId) {
        com.example.learning.modules.course.mapper.SectionMapper sectionMapper = sectionMapper();
        if (courseId == null || sectionMapper == null) {
            return null;
        }
        List<com.example.learning.modules.course.entity.Section> sections = sectionMapper.selectList(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.example.learning.modules.course.entity.Section>()
                .eq(com.example.learning.modules.course.entity.Section::getCourseId, courseId)
                .orderByAsc(com.example.learning.modules.course.entity.Section::getSort)
                .last("LIMIT 1")
        );
        return sections.isEmpty() ? null : sections.get(0).getId();
    }

    private com.example.learning.modules.course.mapper.SectionMapper sectionMapper() {
        return sectionMapperProvider == null ? null : sectionMapperProvider.getIfAvailable();
    }

    private List<Map<String, Object>> generateMockQuestions(int count, List<String> types, String difficulty) {
        List<Map<String, Object>> list = new ArrayList<>();
        List<String> plannedTypes = planQuestionTypes(types, count);

        for (int i = 1; i <= count; i++) {
            Map<String, Object> item = new HashMap<>();
            String type = plannedTypes.isEmpty() ? "choice" : plannedTypes.get(i - 1);
            item.put("stem", "【Mock题目 " + i + "】这是一道" + difficulty + "难度的" + type + "题目。");
            item.put("type", type);
            item.put("difficulty", difficulty);
            item.put("answer", switch (type) {
                case "choice" -> "A";
                case "truefalse" -> "正确";
                default -> "参考答案";
            });
            item.put("explanation", "这是Mock模式生成的示例解析。");
            item.put("validationStatus", true);
            item.put("validationMessage", "验证通过");

            if ("choice".equals(type)) {
                item.put("options", List.of("A. 正确选项", "B. 干扰项1", "C. 干扰项2", "D. 干扰项3"));
            } else if ("truefalse".equals(type)) {
                item.put("options", List.of("正确", "错误"));
            } else {
                item.put("options", List.of());
            }
            list.add(item);
        }
        return list;
    }

    private String parsePdfContent(org.springframework.web.multipart.MultipartFile file) {
        try {
            String filename = file.getOriginalFilename();
            if (filename == null) {
                return "";
            }
            String ext = filename.toLowerCase();
            byte[] data = file.getBytes();

            if (ext.endsWith(".pdf")) {
                try (org.apache.pdfbox.pdmodel.PDDocument doc =
                        org.apache.pdfbox.Loader.loadPDF(data)) {
                    org.apache.pdfbox.text.PDFTextStripper stripper = new org.apache.pdfbox.text.PDFTextStripper();
                    return stripper.getText(doc);
                }
            } else if (ext.endsWith(".docx")) {
                try (org.apache.poi.xwpf.usermodel.XWPFDocument doc =
                        new org.apache.poi.xwpf.usermodel.XWPFDocument(new java.io.ByteArrayInputStream(data))) {
                    StringBuilder sb = new StringBuilder();
                    for (org.apache.poi.xwpf.usermodel.XWPFParagraph para : doc.getParagraphs()) {
                        sb.append(para.getText()).append("\n");
                    }
                    return sb.toString();
                }
            } else if (ext.endsWith(".txt")) {
                return new String(data, java.nio.charset.StandardCharsets.UTF_8);
            }
            return "";
        } catch (Exception e) {
            log.error("[AI] parse file failed: {}", file.getOriginalFilename(), e);
            return "";
        }
    }

    private String truncateText(String text, int maxLen) {
        if (text == null) return "";
        text = text.trim();
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }

    private int textLength(String text) {
        return text == null ? 0 : text.length();
    }

    List<Map<String, Object>> normalizeQuizItems(List<Map<String, Object>> rawItems, List<String> requestedTypes) {
        if (rawItems == null || rawItems.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> normalized = new ArrayList<>(rawItems.size());
        for (int i = 0; i < rawItems.size(); i++) {
            Map<String, Object> rawItem = rawItems.get(i);
            if (rawItem == null) {
                continue;
            }
            Map<String, Object> item = new HashMap<>(rawItem);
            String type = normalizeQuizType(item.get("type"), requestedTypes, item.get("options"));
            if (requestedTypes != null && !requestedTypes.isEmpty()) {
                type = requestedTypes.get(i % requestedTypes.size());
            }
            item.put("type", type);
            if ("truefalse".equals(type)) {
                item.put("options", List.of("正确", "错误"));
            } else if (isChoiceType(type)) {
                item.put("options", normalizeQuizOptions(item.get("options")));
            } else {
                item.put("options", List.of());
            }
            Object stem = item.get("stem");
            item.put("stem", stem == null ? "" : stem.toString().trim());
            Object answer = item.get("answer");
            if (answer != null) {
                item.put("answer", normalizeQuizAnswer(type, answer));
            }
            normalized.add(item);
        }
        return normalized;
    }

    private String normalizeQuizAnswer(String type, Object rawAnswer) {
        String answer = rawAnswer == null ? "" : rawAnswer.toString().trim();
        if ("truefalse".equals(type)) {
            String lower = answer.toLowerCase();
            if (lower.contains("false") || answer.contains("错") || "b".equals(lower)) {
                return "错误";
            }
            return "正确";
        }
        return answer;
    }

    private String normalizeQuizType(Object rawType, List<String> requestedTypes, Object rawOptions) {
        String type = rawType != null ? rawType.toString().trim() : "";
        if (!StringUtils.hasText(type)) {
            if (rawOptions instanceof List<?> options && !options.isEmpty()) {
                type = "choice";
            } else if (requestedTypes != null && !requestedTypes.isEmpty() && StringUtils.hasText(requestedTypes.get(0))) {
                type = requestedTypes.get(0);
            }
        }
        if (!StringUtils.hasText(type)) {
            return "text";
        }
        String lower = type.toLowerCase();
        return switch (lower) {
            case "single_choice", "single-choice", "multiple_choice", "multiple-choice", "multi_choice", "multi-choice",
                 "choice", "select", "radio", "checkbox" -> "choice";
            case "blank", "fill_blank", "fill-blank", "fill_in_blank", "fill-in-blank", "cloze" -> "blank";
            case "judge", "judgment", "truefalse", "true_false", "true-false", "boolean" -> "truefalse";
            case "essay", "text", "qa", "qna", "open", "open_answer", "short", "short_answer" -> "text";
            default -> lower;
        };
    }

    private boolean isChoiceType(String type) {
        if (!StringUtils.hasText(type)) {
            return false;
        }
        return switch (type.toLowerCase()) {
            case "choice", "single_choice", "single-choice", "multiple_choice", "multiple-choice", "multi_choice",
                 "multi-choice", "select", "radio", "checkbox" -> true;
            default -> false;
        };
    }

    List<String> normalizeQuizOptions(Object rawOptions) {
        if (rawOptions instanceof List<?> list) {
            List<String> result = new ArrayList<>();
            for (Object option : list) {
                if (option == null) {
                    continue;
                }
                if (option instanceof Map<?, ?> map) {
                    Object text = map.get("text");
                    if (text == null) {
                        text = map.get("label");
                    }
                    if (text == null && !map.isEmpty()) {
                        text = map.values().iterator().next();
                    }
                    if (text != null) {
                        result.add(text.toString().trim());
                    }
                } else {
                    result.add(option.toString().trim());
                }
            }
            return result;
        }
        if (rawOptions instanceof Map<?, ?> map) {
            List<String> result = new ArrayList<>();
            map.forEach((key, value) -> {
                if (value != null) {
                    result.add(value.toString().trim());
                } else if (key != null) {
                    result.add(key.toString().trim());
                }
            });
            return result;
        }
        if (rawOptions instanceof String str && StringUtils.hasText(str)) {
            return List.of(str.trim());
        }
        return List.of();
    }
}
