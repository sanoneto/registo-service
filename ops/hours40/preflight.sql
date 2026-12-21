BEGIN READ ONLY;
DO $verify$
BEGIN
 IF EXISTS (
 WITH expected(src,version,script,checksum,success) AS (VALUES
('proact_release','1','V1__verificar_legado_producao.sql',104023604,true),
('proact_release','5','V5__add_exercise_catalog_metadata.sql',-925676762,true),
('proact_release','6','V6__stage_exercise_classification_proposals.sql',-1919310722,true),
('proact_release','7','V7__track_exercise_video_review.sql',1494229678,true),
('proact_release','8','V8__record_training_session_observations.sql',-182706859,true),
('proact_release','9','V9__add_training_ai_daily_quota.sql',613475443,true),
('proact_release','10','V10__add_legacy_training_delegation.sql',1114946318,true),
('proact_release','11','V11__add_legacy_training_purchase_replay.sql',-608213375,true),
('proact_release','12','V12__restrict_training_session_lookup.sql',1082347547,true),
('proact_release','13','V13__secure_account_profile.sql',87505725,true),
('proact_release','14','V14__legacy_plan_read.sql',892783710,true),
('proact_release','15','V15__training_prescription_assignment.sql',-1125926530,true),
('proact_release','16','V16__body_measurement.sql',-304898786,true),
('proact_release','17','V17__nutrition_revisions.sql',2108919816,true),
('proact_release','18','V18__catalog_operations.sql',-190342780,true),
('proact_release','23','V23__create_faturas_empresas.sql',1060877912,true),
('proact_release','24','V24__create_faturas_arquivo.sql',4846413,true),
('proact_release','25','V25__create_faturas_exportacoes.sql',618048092,true),
('proact_release','26','V26__create_faturas_envios.sql',-278566587,true),
('proact_release','27','V27__permitir_retirar_importacoes_fiscais.sql',-1762706573,true),
('proact_release','28','V28__autorizar_criacao_empresas.sql',1733854835,true),
('proact_release','29','V29__subscricoes_dashboards.sql',-49735860,true),
('proact_release','30','V30__avaliacoes_dashboards.sql',-804869884,true),
('proact_release','31','V31__professional_exercise_catalog.sql',1796969174,true),
('proact_release','32','V32__separate_professional_catalog.sql',1511841706,true),
('proact_release','33','V33__catalog_media_availability.sql',1316356074,true),
('proact_release','34','V34__align_catalog_video_revision.sql',-1659458899,true),
('proact_release','35','V35__home_pulling_variants.sql',2063062960,true),
('proact_release','36','V36__training_access_notice.sql',-110936311,true),
('proact_release','37','V37__hours_commercial.sql',-2010479567,true),
('proact_release','38','V38__hours_runtime.sql',1174721129,true),
('proact_release','39','V39__business_hours.sql',1854772930,true),
('public','1','<< Flyway Baseline >>',NULL,true),
('public','2','V2__create_audit_trigger.sql',969912544,true)
 ), actual AS (
 SELECT 'public' AS src, version, script, checksum, success FROM public.flyway_schema_history
 UNION ALL SELECT 'proact_release',version,script,checksum,success FROM proact_release.flyway_schema_history
 )
 SELECT * FROM ((TABLE expected EXCEPT ALL TABLE actual) UNION ALL (TABLE actual EXCEPT ALL TABLE expected)) drift
 ) THEN RAISE EXCEPTION 'Histórico diferente da referência V39. Interromper e rever.';
 END IF;
 IF to_regclass('registos.expired_module_trials') IS NOT NULL OR
 NOT has_table_privilege('pa_horas_backend','registos.faturas_empresa','SELECT') OR
 NOT has_table_privilege('pa_horas_backend','registos.faturas_membro','SELECT') OR
 NOT has_schema_privilege('pa_horas_backend','registos','USAGE')
 THEN RAISE EXCEPTION 'Vista existente ou permissões divergentes.'; END IF;
END $verify$;
ROLLBACK;
