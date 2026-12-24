DO $$ BEGIN IF current_database()<>'proact_lab' THEN RAISE EXCEPTION 'DEV only'; END IF; END $$;
CREATE OR REPLACE VIEW hybrid_review_dev.approved30 AS
SELECT c.item,c.document->>'original' AS exercise_name,(c.document->>'exerciseId')::bigint AS exercise_id,
 c.document->>'devRevision' AS source_revision,d.fields,d.revision,d.recorded_at,d.reviewer
FROM hybrid_review_dev.cards c
JOIN LATERAL (SELECT e.* FROM hybrid_review_dev.events e
 WHERE e.batch=c.batch AND e.item=c.item ORDER BY revision DESC LIMIT 1) d ON true
WHERE c.batch='review30-v1' AND d.status='Aprovada';