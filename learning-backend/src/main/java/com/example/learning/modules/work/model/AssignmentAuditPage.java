package com.example.learning.modules.work.model;

import java.util.List;

public record AssignmentAuditPage(List<AssignmentAuditView> records, long total, int page, int size) {
}
