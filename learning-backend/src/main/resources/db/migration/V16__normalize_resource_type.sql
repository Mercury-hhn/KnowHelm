UPDATE resource
SET type = LOWER(REGEXP_REPLACE(SPLIT_PART(url, '?', 1), '^.*\.([^.]+)$', '\1'))
WHERE url IS NOT NULL
  AND url LIKE '%.%'
  AND (type IS NULL OR LOWER(type) IN ('pdf', 'video', 'audio', 'image', 'doc'));
