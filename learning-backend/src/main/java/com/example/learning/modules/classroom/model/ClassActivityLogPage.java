package com.example.learning.modules.classroom.model;

import java.util.List;

public record ClassActivityLogPage(List<ClassActivityLogView> records, long total, int page, int size) {
}
