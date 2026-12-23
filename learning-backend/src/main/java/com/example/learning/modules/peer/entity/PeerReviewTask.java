package com.example.learning.modules.peer.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

@Data
@TableName("peer_review_task")
public class PeerReviewTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long assignmentId;
    private Integer peerCount;
    private String rubric;
    private Integer maxScore;
    private String status;
    private Long createdBy;
    private OffsetDateTime createdAt;
}
