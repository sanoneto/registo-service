-- Só após restaurar os objetos anteriores e remover dependências. Nunca executar na linha ativa.
REVOKE SELECT (user_id,module_name) ON auth.user_allowed_modules FROM rc39_views;
REVOKE SELECT (user_public_id,module_code,plan_code,status,current_period_end) ON billing.tb_subscriptions FROM rc39_views;
