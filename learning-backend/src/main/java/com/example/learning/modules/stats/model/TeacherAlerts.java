package com.example.learning.modules.stats.model;

import com.example.learning.modules.profile.model.TeacherAlertSettings;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

public record TeacherAlerts(TeacherAlertSettings settings, List<AlertItem> alerts) {

    public TeacherAlerts {
        if (alerts == null) {
            alerts = Collections.emptyList();
        }
    }

    public record AlertItem(String type,
                            String title,
                            String summary,
                            Integer importance,
                            LocalDateTime occurredAt,
                            String payload) {
    }

    public static TeacherAlerts empty() {
        return new TeacherAlerts(new TeacherAlertSettings(), List.of());
    }
}
