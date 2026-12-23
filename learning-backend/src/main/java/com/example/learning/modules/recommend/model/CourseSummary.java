package com.example.learning.modules.recommend.model;

import java.util.List;

/**
 * �����Ŀγ���Ϣ�����Ƽ��ӿڡ������Լ�ǰ�����ѡ�
 */
public record CourseSummary(
    Long id,
    String title,
    String description,
    String cover,
    String tags,
    Integer enrollCount,
    Integer viewCount,
    Integer progress,
    Boolean favored,
    Double baseScore,
    Double aiScore,
    String aiReason,
    List<String> tagList
) {

    public CourseSummary withAiMeta(Double score, String reason) {
        return new CourseSummary(
            id,
            title,
            description,
            cover,
            tags,
            enrollCount,
            viewCount,
            progress,
            favored,
            baseScore,
            score,
            reason,
            tagList
        );
    }
}
