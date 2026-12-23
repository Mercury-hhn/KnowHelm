package com.example.learning.modules.peer.model;
import lombok.Data;


import java.time.LocalDateTime;

@Data
public class PeerReviewTaskView {
    private Long taskId;
    private Long submissionId;
    private Long assignmentId;
    private String assignmentTitle;
    private LocalDateTime deadline;
    private String content;
    private LocalDateTime submittedAt;
    private String rubric;
    private Integer maxScore;
    private Boolean submitted;
    private Integer score;
    private String comment;
    private String status;
    private String taskStatus;
}
