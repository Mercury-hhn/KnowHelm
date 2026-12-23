package com.example.learning.modules.work.service;

import com.example.learning.modules.work.entity.AssignmentAudit;

import java.util.List;

public interface AssignmentAuditService {

    void record(AssignmentAudit audit);

    void recordBatch(List<AssignmentAudit> audits);

    AssignmentAuditPage query(Long assignmentId, Long submissionId, Long operatorId, int page, int size);

    record AssignmentAuditPage(List<AssignmentAudit> records, long total, int page, int size) {
    }
}
