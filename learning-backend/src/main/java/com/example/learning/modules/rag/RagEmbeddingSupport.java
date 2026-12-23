package com.example.learning.modules.rag;
import lombok.Data;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * RAG 公共能力：向量生成、向量类型构造、JSON 序列化、文本规范化等。
 */
@Service
@Data
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class RagEmbeddingSupport {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int EMBEDDING_BATCH_SIZE = 10;

    private final EmbeddingModel embeddingModel;
    private final boolean mock;
    private final int embeddingDim;
    private final DataSize maxContentSize;
    private final AdminSettingsService adminSettingsService;
    private String embeddingModelName = "text-embedding-v4";

    public RagEmbeddingSupport(ObjectProvider<EmbeddingModel> embeddingModelProvider,
                              @Value("${rag.mock:true}") boolean mock,
                              @Value("${rag.embedding-dim:1536}") int embeddingDim,
                              @Value("${rag.max-content-size:1MB}") DataSize maxContentSize,
                              AdminSettingsService adminSettingsService) {
        this.embeddingModel = embeddingModelProvider.getIfAvailable();
        this.mock = mock;
        this.embeddingDim = Math.max(1, embeddingDim);
        this.maxContentSize = maxContentSize;
        this.adminSettingsService = Objects.requireNonNull(adminSettingsService);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setConfiguredEmbeddingModelName(
            @Value("${spring.ai.openai.embedding.options.model:text-embedding-v4}") String modelName) {
        if (StringUtils.hasText(modelName)) {
            this.embeddingModelName = modelName.trim();
        }
    }

    public boolean isMock() {
        return mock;
    }

    public String normalize(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.trim();
    }

    public void checkTotalSize(List<String> contents) {
        long total = contents.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .mapToLong(String::length)
            .sum();
        if (total > maxContentSize.toBytes()) {
            throw new BizException(400, "文本总长度超过限制");
        }
    }

    public List<List<Double>> generateEmbeddings(List<String> texts) {
        adminSettingsService.requireAiEnabled();
        if (mock) {
            throw new BizException(503, "RAG 向量能力当前未接入真实 Embedding 模型");
        }
        if (embeddingModel == null) {
            throw new BizException(503, "RAG 向量能力当前未配置 Embedding 模型");
        }
        try {
            List<float[]> embeddings = new ArrayList<>(texts.size());
            for (int from = 0; from < texts.size(); from += EMBEDDING_BATCH_SIZE) {
                int to = Math.min(from + EMBEDDING_BATCH_SIZE, texts.size());
                adminSettingsService.requireAiEnabled();
                embeddings.addAll(embeddingModel.embed(texts.subList(from, to)));
            }
            if (CollectionUtils.isEmpty(embeddings) || embeddings.size() != texts.size()) {
                throw new BizException(500, "向量生成失败");
            }
            List<List<Double>> vectors = new ArrayList<>(embeddings.size());
            for (float[] embedding : embeddings) {
                if (embedding == null || embedding.length == 0) {
                    throw new BizException(500, "向量结果为空");
                }
                if (embedding.length != embeddingDim) {
                    throw new BizException(503, "Embedding 向量维度不匹配，期望 " + embeddingDim + "，实际 " + embedding.length);
                }
                List<Double> vector = new ArrayList<>(embedding.length);
                for (float v : embedding) {
                    vector.add((double) v);
                }
                vectors.add(vector);
            }
            return vectors;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            if (isAuthFailure(ex)) {
                throw new BizException(503, "RAG 向量提供方鉴权失败，请检查 EMBEDDING_API_KEY 或 EMBEDDING_BASE_URL 配置");
            }
            if (isProviderUnavailable(ex)) {
                throw new BizException(503, "RAG 向量提供方当前不可用，请检查网络连通性或 EMBEDDING_BASE_URL 配置");
            }
            throw new BizException(500, "调用 EmbeddingModel 失败：" + ex.getMessage());
        }
    }

    public String toPgVector(List<Double> values) {
        if (values == null || values.isEmpty()) {
            throw new BizException(400, "向量为空");
        }
        if (values.size() != embeddingDim) {
            throw new BizException(400, "向量维度不匹配，期望 " + embeddingDim + "，实际 " + values.size());
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            double v = values.get(i) == null ? 0d : values.get(i);
            sb.append(String.format(Locale.ROOT, "%.8f", v));
        }
        sb.append("]");
        return sb.toString();
    }

    public String toJson(Map<String, Object> meta) {
        try {
            return MAPPER.writeValueAsString(meta);
        } catch (Exception ex) {
            throw new BizException(500, "元数据序列化失败");
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> readJson(String json) {
        if (!StringUtils.hasText(json)) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, Map.class);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private boolean isAuthFailure(Throwable throwable) {
        return containsMessage(throwable,
            "authentication",
            "unauthorized",
            "401",
            "invalid api key",
            "invalid_api_key",
            "forbidden",
            "403");
    }

    private boolean isProviderUnavailable(Throwable throwable) {
        return containsMessage(throwable,
            "connection refused",
            "connect timed out",
            "read timed out",
            "timeout",
            "temporarily unavailable",
            "service unavailable",
            "unknownhostexception");
    }

    private boolean containsMessage(Throwable throwable, String... tokens) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lowered = message.toLowerCase(Locale.ROOT);
                for (String token : tokens) {
                    if (lowered.contains(token)) {
                        return true;
                    }
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
