-- Use the same revision order and reference as ExerciseVideoReviewRepository.latestFor.
        CREATE OR REPLACE VIEW registos.training_catalog_review AS
        SELECT e.id, coalesce(m.state = 'VERIFIED' AND m.metadata IS NOT NULL
            AND EXISTS (SELECT FROM registos.exercise_catalog_change c
                        WHERE c.exercise_id = e.id AND c.action = 'VERIFIED'), false) AS reviewed,
            coalesce(v.state = 'CONTENT_VERIFIED',false) AS video_reviewed
        FROM registos.exercises e
        LEFT JOIN registos.exercise_catalog_metadata m ON m.exercise_id=e.id
        LEFT JOIN LATERAL (
            SELECT state FROM registos.exercise_video_review
            WHERE exercise_id=e.id AND reference_hash=md5(btrim(e.video_url))
            ORDER BY id DESC LIMIT 1
        ) v ON true;
