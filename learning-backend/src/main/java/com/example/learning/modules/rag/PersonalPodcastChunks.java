package com.example.learning.modules.rag;

/** Read boundary for personal podcast derivatives, including legacy course-visible rows. */
public final class PersonalPodcastChunks {
    private PersonalPodcastChunks() { }

    // Bind the requesting user ID once. NULL excludes personal derivatives altogether.
    // The source relation also covers old chunks without metadata, without rewriting stored data.
    public static final String READ_FILTER = """
         AND (qa_chunk.owner_id = ? OR NOT (
             qa_chunk.source LIKE 'podcast:%'
             OR qa_chunk.meta->>'podcastId' IS NOT NULL
             OR COALESCE(qa_chunk.meta->>'assetKind', '') = 'PODCAST_SCRIPT'
             OR EXISTS (
                 SELECT 1 FROM knowledge_asset podcast_asset
                 WHERE qa_chunk.source = 'asset:' || podcast_asset.id::text
                   AND (podcast_asset.podcast_id IS NOT NULL OR podcast_asset.asset_kind = 'PODCAST_SCRIPT')
             )
         ))
        """;
}
