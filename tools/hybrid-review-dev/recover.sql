\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN IF current_database()<>'proact_lab' OR (SELECT count(*) FROM hybrid_review_dev.approved30)<>30 THEN RAISE EXCEPTION 'DEV snapshot changed';END IF;END $$;
CREATE TABLE IF NOT EXISTS hybrid_review_dev.identity30(
 item text PRIMARY KEY, exercise_id bigint UNIQUE NOT NULL REFERENCES registos.exercises(id),source_revision integer NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now());
LOCK TABLE registos.exercises IN SHARE ROW EXCLUSIVE MODE;
CREATE TEMP TABLE pending_identity ON COMMIT DROP AS
SELECT a.item,a.revision,a.exercise_name,v.* FROM hybrid_review_dev.approved30 a JOIN (VALUES
 ('D627228994',627228994,'COSTAS','Dorsais','Peso corporal'),
 ('D627228995',627228995,'COSTAS','Dorsais','Elástico'),
 ('D627228996',627228996,'COSTAS','Dorsais','Elástico'),
 ('V1',627228997,'PERNAS','Anca','Bastão, parede'),
 ('V2',627228998,'COSTAS','Dorsais','Cadeira estável, elástico, ancoragem alta'),
 ('V3',627228999,'PERNAS','Anca e joelho','Barra hexagonal de pegas altas, discos'),
 ('V4',627229000,'PEITO','Pressão horizontal','Bola medicinal, apoio posterior, zona livre')
) v(k,i,cat,sub,kit) ON a.item=v.k
WHERE NOT EXISTS(SELECT 1 FROM hybrid_review_dev.identity30 l WHERE l.item=a.item);
DO $$ BEGIN IF EXISTS(SELECT FROM pending_identity a JOIN registos.exercises e ON e.id=a.i OR regexp_replace(lower(e.name),'[^[:alnum:]]','','g')=regexp_replace(lower(a.exercise_name),'[^[:alnum:]]','','g')) THEN RAISE EXCEPTION 'Identity collision';END IF; END $$;
INSERT INTO registos.exercises(id,name,category,subcategory,catalog_equipment,video_url) SELECT i,exercise_name,cat,sub,kit,'' FROM pending_identity;
INSERT INTO registos.exercise_catalog_metadata(exercise_id,state,revision,changed_at) SELECT i,'PENDING_REVIEW',0,now() FROM pending_identity;
INSERT INTO hybrid_review_dev.identity30(item,exercise_id,source_revision) SELECT item,i,revision FROM pending_identity;
DO $$ BEGIN IF (SELECT count(*) FROM hybrid_review_dev.identity30 i JOIN registos.training_catalog_partition p ON p.id=i.exercise_id AND p.canonical_id=p.id AND p.scope='PROFESSIONAL')<>7 THEN RAISE EXCEPTION 'Invalid mappings'; END IF;END $$;
CREATE OR REPLACE VIEW hybrid_review_dev.resolved30 AS SELECT a.item,coalesce(a.exercise_id,i.exercise_id) AS exercise_id,a.revision,a.exercise_name,a.fields,a.reviewer,a.recorded_at,
CASE WHEN i.item IS NOT NULL THEN 'IDENTIFIED' ELSE a.disposition END AS disposition
FROM hybrid_review_dev.catalog30 a LEFT JOIN hybrid_review_dev.identity30 i ON i.item=a.item AND i.source_revision=a.revision;
COMMIT;
SELECT count(*),count(distinct exercise_id) FROM hybrid_review_dev.resolved30;