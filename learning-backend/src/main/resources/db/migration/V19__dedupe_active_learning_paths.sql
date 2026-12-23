WITH ranked_active_paths AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY user_id, course_id
               ORDER BY updated_at DESC NULLS LAST, id DESC
           ) AS row_num
      FROM learning_path
     WHERE status = 'ACTIVE'
)
UPDATE learning_path path
   SET status = 'ABANDONED',
       updated_at = NOW()
  FROM ranked_active_paths ranked
 WHERE path.id = ranked.id
   AND ranked.row_num > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uk_learning_path_active_user_course
    ON learning_path (user_id, course_id)
    WHERE status = 'ACTIVE';
