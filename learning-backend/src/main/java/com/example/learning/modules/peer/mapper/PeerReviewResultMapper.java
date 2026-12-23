package com.example.learning.modules.peer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.peer.entity.PeerReviewResult;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PeerReviewResultMapper extends BaseMapper<PeerReviewResult> {

    @Insert("""
        INSERT INTO peer_review_result(task_id, reviewer_id, submission_id, score, comment, submitted_at)
        VALUES(#{taskId}, #{reviewerId}, #{submissionId}, #{score}, #{comment}, #{submittedAt})
        ON CONFLICT (task_id, reviewer_id, submission_id) DO UPDATE
        SET score = EXCLUDED.score,
            comment = EXCLUDED.comment,
            submitted_at = EXCLUDED.submitted_at
        WHERE peer_review_result.submitted_at IS NULL
        """)
    int insertSubmittedIfAbsent(PeerReviewResult result);
}
