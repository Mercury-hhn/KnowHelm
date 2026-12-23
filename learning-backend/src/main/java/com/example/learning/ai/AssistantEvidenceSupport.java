package com.example.learning.ai;
import lombok.Data;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 助手消息 evidence JSON 序列化工具。
 */
@Data
@Component
public class AssistantEvidenceSupport {

    private final ObjectMapper objectMapper;

    public AssistantEvidenceSupport(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String toJson(List<EvidenceItem> evidence) {
        try {
            return objectMapper.writeValueAsString(evidence == null ? List.of() : evidence);
        } catch (Exception ex) {
            return "[]";
        }
    }

    public List<EvidenceItem> fromJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(raw, new TypeReference<List<EvidenceItem>>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }
}
