-- Preserve all source rows, including videos and names used by older plans.
CREATE VIEW registos.training_catalog_partition AS
WITH ranked AS (
    SELECT id, catalog_equipment IS NOT NULL AS professional,
        first_value(id) OVER (
            PARTITION BY regexp_replace(lower(name), '[^[:alnum:]]+', '', 'g')
            ORDER BY (catalog_equipment IS NOT NULL) DESC, (name = btrim(name)) DESC, id
        ) AS canonical_id
    FROM registos.exercises
)
SELECT id, canonical_id, CASE WHEN canonical_id <> id THEN 'ALIAS'
    WHEN professional THEN 'PROFESSIONAL' ELSE 'LEGACY' END AS scope
FROM ranked;

-- Standalone installations without the review module fail closed.
DO $reviews$
BEGIN
    IF to_regclass('registos.exercise_catalog_metadata') IS NOT NULL AND
       to_regclass('registos.exercise_video_review') IS NOT NULL AND
       to_regclass('registos.exercise_catalog_change') IS NOT NULL THEN
        CREATE VIEW registos.training_catalog_review AS
        SELECT e.id, coalesce(m.state = 'VERIFIED' AND m.metadata IS NOT NULL
            AND EXISTS (SELECT FROM registos.exercise_catalog_change c
                        WHERE c.exercise_id = e.id AND c.action = 'VERIFIED'), false) AS reviewed,
            coalesce(v.state = 'CONTENT_VERIFIED',false) AS video_reviewed
        FROM registos.exercises e
        LEFT JOIN registos.exercise_catalog_metadata m ON m.exercise_id=e.id
        LEFT JOIN LATERAL (
            SELECT state FROM registos.exercise_video_review
            WHERE exercise_id=e.id AND reference_hash=md5(e.video_url)
            ORDER BY observed_at DESC, id DESC LIMIT 1
        ) v ON true;
    ELSE
        CREATE VIEW registos.training_catalog_review AS
        SELECT id, false AS reviewed, false AS video_reviewed FROM registos.exercises;
    END IF;
END $reviews$;

CREATE VIEW registos.professional_exercises AS
SELECT e.id, e.name,
    CASE e.name WHEN 'Jump Squat' THEN 'PERNAS' WHEN 'Kettlebell Swing' THEN 'PERNAS'
        WHEN 'Cossack Squat' THEN 'PERNAS' WHEN 'Bear Crawl' THEN 'CORE' ELSE e.category END AS category,
    CASE e.name WHEN 'Pallof Press' THEN 'Anti-rotação' WHEN 'Cossack Squat' THEN 'Adutores'
        WHEN 'Deep Squat Hold' THEN 'Anca' WHEN 'Shin Box Get-Up' THEN 'Anca'
        ELSE e.subcategory END AS subcategory,
    CASE e.name WHEN 'Dead Bug' THEN 'Halteres' WHEN 'Dragon Flag' THEN 'Banco'
        WHEN 'Bodyweight Triceps Extension' THEN 'Barra fixa' WHEN 'Step-Down' THEN 'Step'
        WHEN 'Elevated Pike Push-Up' THEN 'Banco' WHEN 'Decline Push-Up' THEN 'Banco'
        WHEN 'Incline Push-Up' THEN 'Banco' WHEN 'Nordic Hamstring Curl' THEN 'Apoio para pés'
        ELSE e.catalog_equipment END AS catalog_equipment,
    CASE WHEN r.video_reviewed THEN e.video_url ELSE '' END AS video_url,
    e.clinical_indications, r.reviewed
FROM registos.exercises e
JOIN registos.training_catalog_partition p ON p.id=e.id AND p.scope='PROFESSIONAL'
JOIN registos.training_catalog_review r ON r.id=e.id
WHERE coalesce((to_jsonb(e)->>'archived')::boolean,false) = false;
