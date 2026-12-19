WITH variants(name, material) AS (VALUES
 ('Self-Resisted Single-Arm Row','Peso corporal'),
 ('Self-Resisted Single-Arm Lat Pulldown','Peso corporal'),
 ('Seated Resistance Band Row','Elástico'),
 ('Single-Arm Resistance Band Lat Pulldown','Elástico')
), added AS (
 INSERT INTO registos.exercises(name,category,subcategory,catalog_equipment,video_url)
 SELECT v.name,'COSTAS','Dorsais',v.material,'' FROM variants v
 WHERE NOT EXISTS (SELECT 1 FROM registos.exercises e WHERE
 regexp_replace(lower(e.name),'[^[:alnum:]]','','g') = regexp_replace(lower(v.name),'[^[:alnum:]]','','g'))
 RETURNING id
)
INSERT INTO registos.exercise_catalog_metadata(exercise_id) SELECT id FROM added;
