package com.example.learning.modules.analytics.model;

import java.util.Collections;
import java.util.List;

public record AiRerankSummary(long total,
                              long success,
                              long skip,
                              long error,
                              double successRate,
                              double adoptionRate,
                              double averageCandidates,
                              double averageReturned,
                              List<SceneStat> scenes) {

    public AiRerankSummary {
        if (scenes == null) {
            scenes = Collections.emptyList();
        }
    }

    public record SceneStat(String scene, long total, long adopted) {
    }

    public static AiRerankSummary empty() {
        return new AiRerankSummary(0, 0, 0, 0, 0d, 0d, 0d, 0d, List.of());
    }
}
