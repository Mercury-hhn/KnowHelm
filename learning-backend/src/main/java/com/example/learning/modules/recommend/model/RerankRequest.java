package com.example.learning.modules.recommend.model;

import java.util.List;

/**
 * AI ���Ź�����������Ϣ��
 */
public record RerankRequest(
    List<CourseSummary> candidates,
    String scene
) {

    public String sceneOrDefault() {
        return scene == null || scene.isBlank() ? "recommend:home:personal" : scene;
    }
}
