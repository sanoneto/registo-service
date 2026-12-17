ALTER TABLE registos.exercises ADD COLUMN archived boolean NOT NULL DEFAULT false;
CREATE TABLE registos.training_catalog_event (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  happened_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  environment varchar(32) NOT NULL,
  kind varchar(32) NOT NULL,
  subject varchar(80) NOT NULL,
  actor varchar(180),
  payload jsonb NOT NULL
);
CREATE INDEX training_catalog_event_scope ON registos.training_catalog_event(environment,id DESC);
CREATE INDEX training_catalog_event_subject ON registos.training_catalog_event(environment,subject);
DO $permissions$
BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='pa_horas_backend') THEN
 GRANT INSERT(name,category,subcategory,video_url,clinical_indications,archived), UPDATE(category,subcategory,clinical_indications,archived) ON registos.exercises TO pa_horas_backend;
 GRANT USAGE ON SEQUENCE registos.exercises_id_seq TO pa_horas_backend;
 GRANT SELECT, INSERT ON registos.training_catalog_event TO pa_horas_backend;
 GRANT USAGE ON SEQUENCE registos.training_catalog_event_id_seq TO pa_horas_backend;
 END IF;
END $permissions$;
