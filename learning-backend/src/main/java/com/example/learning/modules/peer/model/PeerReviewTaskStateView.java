package com.example.learning.modules.peer.model;

/** Read-only snapshot of the unique task for an owned assignment. */
public record PeerReviewTaskStateView(Long id, Long assignmentId, String status,
                                     Integer peerCount, Integer maxScore, String rubric,
                                     long assignmentCount) {}
