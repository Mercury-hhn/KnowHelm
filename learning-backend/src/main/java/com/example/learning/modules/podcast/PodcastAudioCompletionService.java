package com.example.learning.modules.podcast;

import com.example.learning.storage.FileReferenceLockService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serialize audio-reference publication with reference-aware file cleanup. */
@Service
public class PodcastAudioCompletionService {
    private final JdbcTemplate jdbc;
    private final FileReferenceLockService references;

    public PodcastAudioCompletionService(JdbcTemplate jdbc, FileReferenceLockService references) {
        this.jdbc = jdbc;
        this.references = references;
    }

    @Transactional
    public boolean complete(Long podcastId, String audioUrl) {
        references.lockReferences(audioUrl);
        return jdbc.update(
            "UPDATE podcast SET status = 'completed', audio_url = ?, duration_seconds = NULL WHERE id = ? AND status = 'processing'",
            audioUrl, podcastId) == 1;
    }
}
