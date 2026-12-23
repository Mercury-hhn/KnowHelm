package com.example.learning.modules.peer.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

@Data
@TableName("peer_review_result")
public class PeerReviewResult {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private Long reviewerId;
    private Long submissionId;
    private Integer score;
    private String comment;
    private OffsetDateTime submittedAt;
}
