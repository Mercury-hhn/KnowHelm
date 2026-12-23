package com.example.learning.modules.learn.model;

import com.example.learning.ai.EvidenceItem;
import java.util.List;

/**
 * 错题解析返回值。
 */
public record WrongQuestionExplainView(String explanation, List<EvidenceItem> evidence) {
}
