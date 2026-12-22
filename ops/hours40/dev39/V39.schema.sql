--
-- PostgreSQL database dump
--


-- Dumped from database version 17.12
-- Dumped by pg_dump version 17.12

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: auditoria; Type: SCHEMA; Schema: -; Owner: user_postgres
--

CREATE SCHEMA auditoria;


ALTER SCHEMA auditoria OWNER TO user_postgres;

--
-- Name: auth; Type: SCHEMA; Schema: -; Owner: user_postgres
--

CREATE SCHEMA auth;


ALTER SCHEMA auth OWNER TO user_postgres;

--
-- Name: billing; Type: SCHEMA; Schema: -; Owner: user_postgres
--

CREATE SCHEMA billing;


ALTER SCHEMA billing OWNER TO user_postgres;

--
-- Name: proact_release; Type: SCHEMA; Schema: -; Owner: pa_horas_ddl
--

CREATE SCHEMA proact_release;


ALTER SCHEMA proact_release OWNER TO pa_horas_ddl;

--
-- Name: registos; Type: SCHEMA; Schema: -; Owner: user_postgres
--

CREATE SCHEMA registos;


ALTER SCHEMA registos OWNER TO user_postgres;

--
-- Name: security; Type: SCHEMA; Schema: -; Owner: user_postgres
--

CREATE SCHEMA security;


ALTER SCHEMA security OWNER TO user_postgres;

--
-- Name: lookup_training_session(text); Type: FUNCTION; Schema: registos; Owner: pa_horas_identity
--

CREATE FUNCTION registos.lookup_training_session(request_digest text) RETURNS TABLE(account_id uuid, account_name character varying, account_role character varying)
    LANGUAGE sql STABLE STRICT SECURITY DEFINER
    SET search_path TO 'pg_catalog', 'pg_temp'
    AS $_$
    SELECT u.public_id, u.username, u.role
    FROM security.jwt_token_users AS t
    JOIN auth.tb_users AS u ON u.id = t.users_id
    WHERE request_digest ~ '^[0-9a-f]{64}$'
      AND NOT t.revoked
      AND t.expires_at > pg_catalog.statement_timestamp()
      AND u.enabled
      AND t.token_digest = request_digest
    LIMIT 2
$_$;


ALTER FUNCTION registos.lookup_training_session(request_digest text) OWNER TO pa_horas_identity;

--
-- Name: read_own_profile(uuid, text); Type: FUNCTION; Schema: registos; Owner: pa_horas_identity
--

CREATE FUNCTION registos.read_own_profile(account uuid, request_digest text) RETURNS TABLE(username text, project_name text, email text, required_hours double precision, worked_hours numeric, profile_picture_url text, public_id uuid, telegram_chat_id text, mfa_enabled boolean)
    LANGUAGE sql STABLE STRICT SECURITY DEFINER
    SET search_path TO 'pg_catalog', 'pg_temp'
    AS $$
    WITH sessions AS (
        SELECT s.account_id, count(*) OVER () AS matches
        FROM registos.lookup_training_session(request_digest) s
    )
    SELECT u.username::text, COALESCE(p.project_name, 'Sem Projeto')::text,
           u.email::text, COALESCE(p.required_hours, 0)::double precision,
           COALESCE(round(sum(r.horas_trabalhadas)::numeric, 1), 0),
           u.profile_picture_url::text, u.public_id, u.telegram_chat_id::text,
           COALESCE(u.mfa_enabled, false)
    FROM sessions s
    JOIN auth.tb_users u ON u.public_id = s.account_id AND u.enabled
    LEFT JOIN auth.tb_projetos p ON p.users_id = u.id AND p.username = u.username
    LEFT JOIN registos.registos_horas r ON r.username = u.username
        AND (p.project_name IS NULL OR r.project_name = p.project_name)
    WHERE s.matches = 1 AND s.account_id = account
    GROUP BY u.username, u.email, p.required_hours, p.project_name,
             u.profile_picture_url, u.public_id, u.telegram_chat_id, u.mfa_enabled
$$;


ALTER FUNCTION registos.read_own_profile(account uuid, request_digest text) OWNER TO pa_horas_identity;

--
-- Name: update_audit_history_flag(); Type: FUNCTION; Schema: registos; Owner: user_postgres
--

CREATE FUNCTION registos.update_audit_history_flag() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    -- Atualiza a tabela principal (registos_horas)
UPDATE REGISTOS.registos_horas rh
SET has_audit_history = TRUE
-- O 'NEW' refere-se ao registo que acabou de ser INSERIDO na tabela REGISTO_HISTORICO
WHERE rh.public_id::text = NEW.registo_public_id;

-- Retorna NEW (necessário para triggers AFTER INSERT)
RETURN NEW;
END;
$$;


ALTER FUNCTION registos.update_audit_history_flag() OWNER TO user_postgres;

--
-- Name: set_jwt_token_digest(); Type: FUNCTION; Schema: security; Owner: pa_horas_ddl
--

CREATE FUNCTION security.set_jwt_token_digest() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path TO 'pg_catalog', 'pg_temp'
    AS $$
BEGIN
    NEW.token_digest := pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(NEW.token, 'UTF8')), 'hex');
    RETURN NEW;
END
$$;


ALTER FUNCTION security.set_jwt_token_digest() OWNER TO pa_horas_ddl;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: tb_emails; Type: TABLE; Schema: auditoria; Owner: user_postgres
--

CREATE TABLE auditoria.tb_emails (
    id bigint NOT NULL,
    created_date date,
    email_origin character varying(255),
    name character varying(255),
    reset_link character varying(255),
    email_from character varying(255),
    message text,
    sent_at timestamp(6) without time zone,
    subject character varying(255),
    email_to character varying(255)
);


ALTER TABLE auditoria.tb_emails OWNER TO user_postgres;

--
-- Name: tb_emails_id_seq; Type: SEQUENCE; Schema: auditoria; Owner: user_postgres
--

ALTER TABLE auditoria.tb_emails ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME auditoria.tb_emails_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: password_vault; Type: TABLE; Schema: auth; Owner: user_postgres
--

CREATE TABLE auth.password_vault (
    id bigint NOT NULL,
    account_username character varying(200),
    category character varying(60) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    encrypted_password character varying(2000) NOT NULL,
    favorite boolean NOT NULL,
    notes character varying(2000),
    owner_username character varying(120) NOT NULL,
    public_id uuid NOT NULL,
    title character varying(150) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    url character varying(500)
);


ALTER TABLE auth.password_vault OWNER TO user_postgres;

--
-- Name: password_vault_id_seq; Type: SEQUENCE; Schema: auth; Owner: user_postgres
--

ALTER TABLE auth.password_vault ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME auth.password_vault_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: tb_projetos; Type: TABLE; Schema: auth; Owner: pa_horas_ddl
--

CREATE TABLE auth.tb_projetos (
    id bigint NOT NULL,
    project_name character varying(255) NOT NULL,
    required_hours double precision NOT NULL,
    username character varying(255) NOT NULL,
    users_id bigint NOT NULL,
    hourly_rate double precision NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    total_value double precision
);


ALTER TABLE auth.tb_projetos OWNER TO pa_horas_ddl;

--
-- Name: tb_projetos_id_seq; Type: SEQUENCE; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE auth.tb_projetos ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME auth.tb_projetos_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: tb_users; Type: TABLE; Schema: auth; Owner: user_postgres
--

CREATE TABLE auth.tb_users (
    id bigint NOT NULL,
    email character varying(255) NOT NULL,
    password character varying(255) NOT NULL,
    profile_picture_url character varying(255),
    public_id uuid NOT NULL,
    role character varying(255) NOT NULL,
    username character varying(255) NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    verification_code character varying(255),
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    google_token character varying(1000),
    facebook_id character varying(255),
    telegram_chat_id character varying(255),
    mfa_enabled boolean DEFAULT false NOT NULL,
    mfa_secret character varying(255),
    recommended character varying(255),
    numero_socio character varying(255) NOT NULL,
    background_picture_url character varying(255),
    cover_picture_url character varying(255)
);


ALTER TABLE auth.tb_users OWNER TO user_postgres;

--
-- Name: tb_users_id_seq; Type: SEQUENCE; Schema: auth; Owner: user_postgres
--

ALTER TABLE auth.tb_users ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME auth.tb_users_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: user_allowed_modules; Type: TABLE; Schema: auth; Owner: user_postgres
--

CREATE TABLE auth.user_allowed_modules (
    user_id bigint NOT NULL,
    module_name character varying(255)
);


ALTER TABLE auth.user_allowed_modules OWNER TO user_postgres;

--
-- Name: user_profile_images; Type: TABLE; Schema: auth; Owner: pa_horas_ddl
--

CREATE TABLE auth.user_profile_images (
    id bigint NOT NULL,
    content_type character varying(100) NOT NULL,
    data bytea NOT NULL,
    image_type character varying(20) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    username character varying(120) NOT NULL,
    CONSTRAINT user_profile_images_image_type_check CHECK (((image_type)::text = ANY (ARRAY[('AVATAR'::character varying)::text, ('COVER'::character varying)::text, ('BACKGROUND'::character varying)::text])))
);


ALTER TABLE auth.user_profile_images OWNER TO pa_horas_ddl;

--
-- Name: user_profile_images_id_seq; Type: SEQUENCE; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE auth.user_profile_images ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME auth.user_profile_images_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: dashboard_subscriptions; Type: TABLE; Schema: billing; Owner: pa_horas_ddl
--

CREATE TABLE billing.dashboard_subscriptions (
    seq bigint NOT NULL,
    id uuid NOT NULL,
    scope_key text NOT NULL,
    account_id uuid NOT NULL,
    company_id uuid,
    plan character varying(32) NOT NULL,
    price_id character varying(120) NOT NULL,
    checkout_id character varying(160),
    stripe_subscription_id character varying(120),
    status character varying(32) NOT NULL,
    period_end timestamp with time zone,
    CONSTRAINT dashboard_subscription_scope CHECK (((((plan)::text = 'PROACT_PESSOAL'::text) AND (company_id IS NULL) AND (scope_key = ('account:'::text || account_id))) OR (((plan)::text = ANY (ARRAY[('GESTAO_FATURAS'::character varying)::text, ('PROACT_EMPRESAS'::character varying)::text, ('PROACT_SUITE'::character varying)::text])) AND (company_id IS NOT NULL) AND (scope_key = ('company:'::text || company_id)))))
);


ALTER TABLE billing.dashboard_subscriptions OWNER TO pa_horas_ddl;

--
-- Name: dashboard_subscriptions_seq_seq; Type: SEQUENCE; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE billing.dashboard_subscriptions ALTER COLUMN seq ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME billing.dashboard_subscriptions_seq_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: dashboard_trial_accounts; Type: VIEW; Schema: billing; Owner: pa_horas_ddl
--

CREATE VIEW billing.dashboard_trial_accounts AS
 SELECT public_id
   FROM auth.tb_users;


ALTER VIEW billing.dashboard_trial_accounts OWNER TO pa_horas_ddl;

--
-- Name: dashboard_trials; Type: TABLE; Schema: billing; Owner: pa_horas_ddl
--

CREATE TABLE billing.dashboard_trials (
    scope_key text NOT NULL,
    account_id uuid NOT NULL,
    company_id uuid,
    plan character varying(32) NOT NULL,
    granted_by uuid NOT NULL,
    started_at timestamp with time zone DEFAULT statement_timestamp() NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    CONSTRAINT dashboard_trials_check CHECK ((expires_at > started_at)),
    CONSTRAINT dashboard_trials_check1 CHECK (((((plan)::text = 'PROACT_PESSOAL'::text) AND (company_id IS NULL) AND (scope_key = ('account:'::text || account_id))) OR (((plan)::text = ANY (ARRAY[('PLANOS_TREINOS'::character varying)::text, ('GESTAO_HORAS'::character varying)::text, ('AGENDA'::character varying)::text])) AND (company_id IS NULL) AND (scope_key = ((('module:'::text || account_id) || ':'::text) || (plan)::text))) OR (((plan)::text = ANY (ARRAY[('GESTAO_FATURAS'::character varying)::text, ('PROACT_EMPRESAS'::character varying)::text, ('PROACT_SUITE'::character varying)::text])) AND (company_id IS NOT NULL) AND (scope_key = ('company:'::text || company_id)))))
);


ALTER TABLE billing.dashboard_trials OWNER TO pa_horas_ddl;

--
-- Name: stripe_webhook_receipt; Type: TABLE; Schema: billing; Owner: user_postgres
--

CREATE TABLE billing.stripe_webhook_receipt (
    event_id text NOT NULL,
    received_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT stripe_webhook_receipt_event_id_check CHECK ((length(TRIM(BOTH FROM event_id)) > 0))
);


ALTER TABLE billing.stripe_webhook_receipt OWNER TO user_postgres;

--
-- Name: tb_payment_history; Type: TABLE; Schema: billing; Owner: user_postgres
--

CREATE TABLE billing.tb_payment_history (
    id bigint NOT NULL,
    amount numeric(10,2) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    currency character varying(10) NOT NULL,
    description character varying(255),
    hosted_invoice_url text,
    invoice_pdf_url text,
    module_code character varying(60),
    paid_at timestamp(6) with time zone,
    plan_code character varying(50),
    status character varying(20) NOT NULL,
    stripe_event_id character varying(120),
    stripe_invoice_id character varying(120),
    stripe_payment_intent_id character varying(120),
    user_public_id uuid NOT NULL,
    username character varying(100) NOT NULL,
    subscription_id bigint,
    CONSTRAINT tb_payment_history_status_check CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('PAID'::character varying)::text, ('FAILED'::character varying)::text, ('REFUNDED'::character varying)::text])))
);


ALTER TABLE billing.tb_payment_history OWNER TO user_postgres;

--
-- Name: tb_payment_history_id_seq; Type: SEQUENCE; Schema: billing; Owner: user_postgres
--

ALTER TABLE billing.tb_payment_history ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME billing.tb_payment_history_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: tb_subscriptions; Type: TABLE; Schema: billing; Owner: user_postgres
--

CREATE TABLE billing.tb_subscriptions (
    id bigint NOT NULL,
    cancel_at_period_end boolean NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    current_period_end timestamp(6) with time zone,
    current_period_start timestamp(6) with time zone,
    last_processed_event_id character varying(120),
    module_code character varying(60),
    plan_code character varying(50) NOT NULL,
    status character varying(30) NOT NULL,
    stripe_customer_id character varying(120),
    stripe_price_id character varying(120),
    stripe_subscription_id character varying(120),
    updated_at timestamp(6) without time zone NOT NULL,
    user_email character varying(150) NOT NULL,
    user_public_id uuid NOT NULL,
    username character varying(100) NOT NULL,
    CONSTRAINT tb_subscriptions_status_check CHECK (((status)::text = ANY (ARRAY[('INCOMPLETE'::character varying)::text, ('ACTIVE'::character varying)::text, ('TRIALING'::character varying)::text, ('PAST_DUE'::character varying)::text, ('CANCELED'::character varying)::text, ('UNPAID'::character varying)::text])))
);


ALTER TABLE billing.tb_subscriptions OWNER TO user_postgres;

--
-- Name: tb_subscriptions_id_seq; Type: SEQUENCE; Schema: billing; Owner: user_postgres
--

ALTER TABLE billing.tb_subscriptions ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME billing.tb_subscriptions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: training_grant; Type: TABLE; Schema: billing; Owner: user_postgres
--

CREATE TABLE billing.training_grant (
    request_id uuid NOT NULL,
    plan_id uuid NOT NULL,
    actor uuid NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    source text NOT NULL,
    subscription_id bigint,
    payment_id bigint,
    expires_at timestamp with time zone,
    reason text NOT NULL,
    CONSTRAINT training_grant_check CHECK ((((source = 'MANUAL'::text) AND (subscription_id IS NULL) AND (payment_id IS NULL) AND (expires_at > created_at) AND (expires_at IS NOT NULL)) OR ((source = 'SUBSCRIPTION'::text) AND (subscription_id IS NOT NULL) AND (payment_id IS NULL) AND (expires_at IS NULL)) OR ((source = 'PURCHASE'::text) AND (subscription_id IS NULL) AND (payment_id IS NOT NULL) AND (expires_at > created_at) AND (expires_at IS NOT NULL)))),
    CONSTRAINT training_grant_reason_check CHECK (((length(TRIM(BOTH FROM reason)) >= 4) AND (length(TRIM(BOTH FROM reason)) <= 240))),
    CONSTRAINT training_grant_source_check CHECK ((source = ANY (ARRAY['MANUAL'::text, 'SUBSCRIPTION'::text, 'PURCHASE'::text])))
);


ALTER TABLE billing.training_grant OWNER TO user_postgres;

--
-- Name: training_refund; Type: TABLE; Schema: billing; Owner: user_postgres
--

CREATE TABLE billing.training_refund (
    payment_intent text NOT NULL,
    event_id text NOT NULL,
    fully_refunded boolean NOT NULL
);


ALTER TABLE billing.training_refund OWNER TO user_postgres;

--
-- Name: planos; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.planos (
    id uuid NOT NULL,
    data_create date NOT NULL,
    data_update date,
    especialista character varying(255),
    estado_pedido character varying(255),
    estado_plano character varying(255),
    link character varying(255),
    nome_aluno character varying(255) NOT NULL,
    objetivo text,
    recommended character varying(255),
    semana_ciclo integer DEFAULT 1 NOT NULL,
    deload boolean DEFAULT false NOT NULL,
    conta_associada boolean DEFAULT true NOT NULL,
    aluno_temp_id character varying(255),
    data_inicio date,
    data_fim date,
    data_fechado timestamp without time zone
);


ALTER TABLE registos.planos OWNER TO user_postgres;

--
-- Name: training_billing_subject; Type: VIEW; Schema: registos; Owner: user_postgres
--

CREATE VIEW registos.training_billing_subject AS
 SELECT p.id,
    u.public_id
   FROM (registos.planos p
     LEFT JOIN auth.tb_users u ON ((p.conta_associada AND (((u.username)::text = (p.nome_aluno)::text) OR (((u.public_id)::text = (p.nome_aluno)::text) AND (NOT (EXISTS ( SELECT 1
           FROM auth.tb_users a
          WHERE ((a.username)::text = (p.nome_aluno)::text)))))))));


ALTER VIEW registos.training_billing_subject OWNER TO user_postgres;

--
-- Name: training_access; Type: VIEW; Schema: billing; Owner: user_postgres
--

CREATE VIEW billing.training_access AS
 WITH evidence AS (
         SELECT g.plan_id,
            g.source,
            g.created_at,
            g.request_id,
            ((g.source <> 'MANUAL'::text) AND (t.public_id IS DISTINCT FROM COALESCE(s.user_public_id, h.user_public_id))) AS reassigned,
                CASE
                    WHEN (g.source = 'SUBSCRIPTION'::text) THEN s.current_period_end
                    ELSE g.expires_at
                END AS valid_until,
                CASE
                    WHEN (g.source = 'MANUAL'::text) THEN 'NOT_REQUIRED'::character varying
                    WHEN (r.fully_refunded OR ((h.status)::text = 'REFUNDED'::text)) THEN 'REFUNDED'::character varying
                    WHEN ((s.status)::text = ANY (ARRAY[('PAST_DUE'::character varying)::text, ('UNPAID'::character varying)::text])) THEN 'FAILED'::character varying
                    WHEN ((s.status)::text = 'INCOMPLETE'::text) THEN 'PENDING'::character varying
                    WHEN (r.fully_refunded = false) THEN 'PARTIAL_REFUND'::character varying
                    WHEN ((s.status)::text = 'TRIALING'::text) THEN 'TRIAL'::character varying
                    ELSE COALESCE(h.status, 'UNKNOWN'::character varying)
                END AS payment,
            s.status AS subscription_state,
            s.cancel_at_period_end AS cancelling
           FROM ((((billing.training_grant g
             JOIN registos.training_billing_subject t ON ((t.id = g.plan_id)))
             LEFT JOIN billing.tb_subscriptions s ON ((s.id = g.subscription_id)))
             LEFT JOIN LATERAL ( SELECT p.status,
                    p.stripe_payment_intent_id,
                    p.user_public_id
                   FROM billing.tb_payment_history p
                  WHERE ((p.id = g.payment_id) OR ((p.subscription_id = g.subscription_id) AND ((s.current_period_start IS NULL) OR (p.paid_at >= s.current_period_start))))
                  ORDER BY p.paid_at DESC NULLS LAST, p.id DESC
                 LIMIT 1) h ON (true))
             LEFT JOIN billing.training_refund r ON ((r.payment_intent = (h.stripe_payment_intent_id)::text)))
        ), classified AS (
         SELECT evidence.plan_id,
            evidence.source,
            evidence.created_at,
            evidence.request_id,
            evidence.reassigned,
            evidence.valid_until,
            evidence.payment,
            evidence.subscription_state,
            evidence.cancelling,
                CASE
                    WHEN evidence.reassigned THEN 'REVOKED'::text
                    WHEN ((evidence.payment)::text = 'REFUNDED'::text) THEN 'REVOKED'::text
                    WHEN ((evidence.subscription_state)::text = 'CANCELED'::text) THEN 'CANCELED'::text
                    WHEN (evidence.valid_until <= CURRENT_TIMESTAMP) THEN 'EXPIRED'::text
                    WHEN ((evidence.valid_until IS NULL) OR ((evidence.payment)::text = ANY (ARRAY[('FAILED'::character varying)::text, ('PENDING'::character varying)::text]))) THEN 'SUSPENDED'::text
                    WHEN ((evidence.source = 'MANUAL'::text) OR ((evidence.source = 'PURCHASE'::text) AND ((evidence.payment)::text = ANY (ARRAY[('PAID'::character varying)::text, ('PARTIAL_REFUND'::character varying)::text]))) OR ((evidence.subscription_state)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('TRIALING'::character varying)::text]))) THEN 'ACTIVE'::text
                    ELSE 'SUSPENDED'::text
                END AS access_state
           FROM evidence
        )
 SELECT DISTINCT ON (plan_id) plan_id,
    source,
        CASE
            WHEN reassigned THEN 'UNKNOWN'::character varying
            ELSE payment
        END AS payment,
    access_state,
        CASE
            WHEN (NOT reassigned) THEN valid_until
            ELSE NULL::timestamp with time zone
        END AS valid_until,
        CASE
            WHEN ((access_state = 'ACTIVE'::text) AND (NOT cancelling) AND ((subscription_state)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('TRIALING'::character varying)::text]))) THEN valid_until
            ELSE NULL::timestamp with time zone
        END AS renew_at
   FROM classified
  ORDER BY plan_id, (access_state = 'ACTIVE'::text) DESC,
        CASE
            WHEN (access_state = 'ACTIVE'::text) THEN valid_until
            ELSE NULL::timestamp with time zone
        END DESC, created_at DESC, request_id;


ALTER VIEW billing.training_access OWNER TO user_postgres;

--
-- Name: training_event_cursor; Type: TABLE; Schema: billing; Owner: user_postgres
--

CREATE TABLE billing.training_event_cursor (
    stream text NOT NULL,
    occurred bigint NOT NULL,
    priority integer NOT NULL
);


ALTER TABLE billing.training_event_cursor OWNER TO user_postgres;

--
-- Name: flyway_schema_history; Type: TABLE; Schema: proact_release; Owner: pa_horas_ddl
--

CREATE TABLE proact_release.flyway_schema_history (
    installed_rank integer NOT NULL,
    version character varying(50),
    description character varying(200) NOT NULL,
    type character varying(20) NOT NULL,
    script character varying(1000) NOT NULL,
    checksum integer,
    installed_by character varying(100) NOT NULL,
    installed_on timestamp without time zone DEFAULT now() NOT NULL,
    execution_time integer NOT NULL,
    success boolean NOT NULL
);


ALTER TABLE proact_release.flyway_schema_history OWNER TO pa_horas_ddl;

--
-- Name: absences; Type: TABLE; Schema: public; Owner: user_postgres
--

CREATE TABLE public.absences (
    id bigint NOT NULL,
    end_date date NOT NULL,
    public_id character varying(255) NOT NULL,
    reason character varying(255) NOT NULL,
    registration_date date NOT NULL,
    start_date date NOT NULL,
    status character varying(255) NOT NULL,
    type character varying(255) NOT NULL,
    user_name character varying(255) NOT NULL,
    CONSTRAINT absences_status_check CHECK (((status)::text = ANY (ARRAY[('PENDENTE'::character varying)::text, ('APROVADO'::character varying)::text, ('REJEITADO'::character varying)::text]))),
    CONSTRAINT absences_type_check CHECK (((type)::text = ANY (ARRAY[('FÉRIAS'::character varying)::text, ('LICENÇA_MÉDICA'::character varying)::text, ('FOLGA_COMPENSATÓRIA'::character varying)::text, ('OUTRA'::character varying)::text])))
);


ALTER TABLE public.absences OWNER TO user_postgres;

--
-- Name: absences_id_seq; Type: SEQUENCE; Schema: public; Owner: user_postgres
--

CREATE SEQUENCE public.absences_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


ALTER SEQUENCE public.absences_id_seq OWNER TO user_postgres;

--
-- Name: absences_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: user_postgres
--

ALTER SEQUENCE public.absences_id_seq OWNED BY public.absences.id;


--
-- Name: app_expenses; Type: TABLE; Schema: public; Owner: user_postgres
--

CREATE TABLE public.app_expenses (
    id bigint NOT NULL,
    amount double precision,
    created_by character varying(255),
    date timestamp(6) without time zone,
    service character varying(255)
);


ALTER TABLE public.app_expenses OWNER TO user_postgres;

--
-- Name: app_expenses_id_seq; Type: SEQUENCE; Schema: public; Owner: user_postgres
--

ALTER TABLE public.app_expenses ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.app_expenses_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: flyway_schema_history; Type: TABLE; Schema: public; Owner: user_postgres
--

CREATE TABLE public.flyway_schema_history (
    installed_rank integer NOT NULL,
    version character varying(50),
    description character varying(200) NOT NULL,
    type character varying(20) NOT NULL,
    script character varying(1000) NOT NULL,
    checksum integer,
    installed_by character varying(100) NOT NULL,
    installed_on timestamp without time zone DEFAULT now() NOT NULL,
    execution_time integer NOT NULL,
    success boolean NOT NULL
);


ALTER TABLE public.flyway_schema_history OWNER TO user_postgres;

--
-- Name: jogos_tv; Type: TABLE; Schema: public; Owner: user_postgres
--

CREATE TABLE public.jogos_tv (
    id bigint NOT NULL,
    canal character varying(255),
    competicao character varying(255),
    data_criacao timestamp(6) without time zone,
    equipas character varying(255) NOT NULL,
    hora character varying(255)
);


ALTER TABLE public.jogos_tv OWNER TO user_postgres;

--
-- Name: jogos_tv_id_seq; Type: SEQUENCE; Schema: public; Owner: user_postgres
--

ALTER TABLE public.jogos_tv ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.jogos_tv_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: orcamentos_mensais; Type: TABLE; Schema: public; Owner: user_postgres
--

CREATE TABLE public.orcamentos_mensais (
    id bigint NOT NULL,
    user_public_id uuid NOT NULL,
    mes_referencia character varying(16) NOT NULL,
    schema_version integer,
    snapshot_json text,
    client_updated_at timestamp with time zone,
    created_at timestamp with time zone,
    updated_at timestamp with time zone
);


ALTER TABLE public.orcamentos_mensais OWNER TO user_postgres;

--
-- Name: orcamentos_mensais_id_seq; Type: SEQUENCE; Schema: public; Owner: user_postgres
--

CREATE SEQUENCE public.orcamentos_mensais_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


ALTER SEQUENCE public.orcamentos_mensais_id_seq OWNER TO user_postgres;

--
-- Name: orcamentos_mensais_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: user_postgres
--

ALTER SEQUENCE public.orcamentos_mensais_id_seq OWNED BY public.orcamentos_mensais.id;


--
-- Name: app_expenses; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.app_expenses (
    id bigint NOT NULL,
    amount double precision,
    created_by character varying(255),
    date date NOT NULL,
    expiry_date character varying(255),
    service character varying(255)
);


ALTER TABLE registos.app_expenses OWNER TO user_postgres;

--
-- Name: app_expenses_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

ALTER TABLE registos.app_expenses ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.app_expenses_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: body_measurement; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.body_measurement (
    id uuid NOT NULL,
    practitioner uuid NOT NULL,
    recorder uuid NOT NULL,
    measured_on date NOT NULL,
    registered_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    report jsonb NOT NULL,
    fingerprint character varying(64) NOT NULL
);


ALTER TABLE registos.body_measurement OWNER TO pa_horas_ddl;

--
-- Name: dashboard_billing_entitlements; Type: VIEW; Schema: registos; Owner: pa_horas_ddl
--

CREATE VIEW registos.dashboard_billing_entitlements AS
 SELECT dashboard_subscriptions.company_id AS empresa_id
   FROM billing.dashboard_subscriptions
  WHERE ((dashboard_subscriptions.company_id IS NOT NULL) AND ((dashboard_subscriptions.status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('TRIALING'::character varying)::text])) AND (dashboard_subscriptions.period_end > now()))
UNION
 SELECT dashboard_trials.company_id AS empresa_id
   FROM billing.dashboard_trials
  WHERE ((dashboard_trials.company_id IS NOT NULL) AND (dashboard_trials.expires_at > now()));


ALTER VIEW registos.dashboard_billing_entitlements OWNER TO pa_horas_ddl;

--
-- Name: faturas_membro; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_membro (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    user_public_id uuid NOT NULL,
    papel character varying(20) NOT NULL,
    ativo boolean NOT NULL,
    CONSTRAINT faturas_membro_papel_check CHECK (((papel)::text = ANY (ARRAY[('PROPRIETARIO'::character varying)::text, ('GESTOR'::character varying)::text, ('OPERADOR'::character varying)::text, ('LEITOR'::character varying)::text])))
);


ALTER TABLE registos.faturas_membro OWNER TO pa_horas_ddl;

--
-- Name: dashboard_billing_members; Type: VIEW; Schema: registos; Owner: pa_horas_ddl
--

CREATE VIEW registos.dashboard_billing_members AS
 SELECT empresa_id,
    user_public_id,
    ((papel)::text = 'PROPRIETARIO'::text) AS proprietario
   FROM registos.faturas_membro
  WHERE ativo;


ALTER VIEW registos.dashboard_billing_members OWNER TO pa_horas_ddl;

--
-- Name: faturas_empresa; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_empresa (
    id uuid NOT NULL,
    denominacao character varying(200) NOT NULL,
    nif character varying(9) NOT NULL,
    subscricao_exigida boolean DEFAULT true NOT NULL,
    CONSTRAINT faturas_empresa_denominacao_check CHECK ((btrim((denominacao)::text) <> ''::text)),
    CONSTRAINT faturas_empresa_nif_check CHECK (((nif)::text ~ '^[0-9]{9}$'::text))
);


ALTER TABLE registos.faturas_empresa OWNER TO pa_horas_ddl;

--
-- Name: dashboard_trial_companies; Type: VIEW; Schema: registos; Owner: pa_horas_ddl
--

CREATE VIEW registos.dashboard_trial_companies AS
 SELECT id,
    denominacao
   FROM registos.faturas_empresa;


ALTER VIEW registos.dashboard_trial_companies OWNER TO pa_horas_ddl;

--
-- Name: eventos; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.eventos (
    id uuid NOT NULL,
    end_time time(6) without time zone,
    notes text,
    project character varying(255),
    reference_date date NOT NULL,
    send_alert boolean NOT NULL,
    start_time time(6) without time zone NOT NULL,
    title character varying(255) NOT NULL,
    username character varying(255) NOT NULL,
    alert_confirmed boolean DEFAULT false,
    google_event_id character varying(255)
);


ALTER TABLE registos.eventos OWNER TO user_postgres;

--
-- Name: exercise_catalog_change; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.exercise_catalog_change (
    id bigint NOT NULL,
    exercise_id bigint NOT NULL,
    changed_at timestamp with time zone NOT NULL,
    actor character varying(255) NOT NULL,
    action character varying(20) NOT NULL,
    detail character varying(500) NOT NULL,
    snapshot jsonb NOT NULL
);


ALTER TABLE registos.exercise_catalog_change OWNER TO pa_horas_ddl;

--
-- Name: exercise_catalog_change_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.exercise_catalog_change ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.exercise_catalog_change_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: exercise_catalog_metadata; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.exercise_catalog_metadata (
    exercise_id bigint NOT NULL,
    state character varying(20) DEFAULT 'PENDING_REVIEW'::character varying NOT NULL,
    metadata jsonb,
    revision bigint DEFAULT 0 NOT NULL,
    changed_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT exercise_catalog_metadata_state_check CHECK (((state)::text = ANY (ARRAY[('PENDING_REVIEW'::character varying)::text, ('PROPOSED'::character varying)::text, ('VERIFIED'::character varying)::text, ('REJECTED'::character varying)::text])))
);


ALTER TABLE registos.exercise_catalog_metadata OWNER TO pa_horas_ddl;

--
-- Name: exercise_catalog_relation; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.exercise_catalog_relation (
    exercise_id bigint NOT NULL,
    target_exercise_id bigint NOT NULL,
    kind character varying(20) NOT NULL,
    CONSTRAINT exercise_catalog_relation_check CHECK ((exercise_id <> target_exercise_id)),
    CONSTRAINT exercise_catalog_relation_kind_check CHECK (((kind)::text = ANY (ARRAY[('REGRESSION'::character varying)::text, ('PROGRESSION'::character varying)::text, ('EQUIVALENT'::character varying)::text])))
);


ALTER TABLE registos.exercise_catalog_relation OWNER TO pa_horas_ddl;

--
-- Name: exercise_classification_budget; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.exercise_classification_budget (
    id integer NOT NULL,
    CONSTRAINT exercise_classification_budget_id_check CHECK ((id = 1))
);


ALTER TABLE registos.exercise_classification_budget OWNER TO pa_horas_ddl;

--
-- Name: exercise_classification_proposal; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.exercise_classification_proposal (
    id bigint NOT NULL,
    batch_id uuid NOT NULL,
    exercise_id bigint NOT NULL,
    generated_at timestamp with time zone NOT NULL,
    actor character varying(255) NOT NULL,
    origin character varying(24) NOT NULL,
    version character varying(140) NOT NULL,
    baseline jsonb NOT NULL,
    proposal jsonb NOT NULL,
    rejected_at timestamp with time zone,
    rejected_by character varying(255),
    rejection character varying(500),
    CONSTRAINT exercise_classification_proposal_origin_check CHECK (((origin)::text = ANY (ARRAY[('MODEL_PROVIDER'::character varying)::text, ('ASSISTED_SAMPLE'::character varying)::text])))
);


ALTER TABLE registos.exercise_classification_proposal OWNER TO pa_horas_ddl;

--
-- Name: exercise_classification_proposal_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.exercise_classification_proposal ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.exercise_classification_proposal_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: exercise_history; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.exercise_history (
    id bigint NOT NULL,
    client_date character varying(255),
    exercise_name character varying(255),
    muscle_group character varying(255),
    plan_id character varying(255),
    public_id character varying(255) NOT NULL,
    registered_at timestamp(6) without time zone,
    username character varying(255),
    weight character varying(255)
);


ALTER TABLE registos.exercise_history OWNER TO user_postgres;

--
-- Name: exercise_history_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

ALTER TABLE registos.exercise_history ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.exercise_history_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: exercise_video_review; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.exercise_video_review (
    id bigint NOT NULL,
    exercise_id bigint NOT NULL,
    reference_hash character varying(32) NOT NULL,
    state character varying(32) NOT NULL,
    evidence character varying(1000) NOT NULL,
    reviewer character varying(255) NOT NULL,
    observed_at timestamp with time zone NOT NULL,
    CONSTRAINT exercise_video_review_state_check CHECK (((state)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('AVAILABLE_UNCONFIRMED'::character varying)::text, ('CONTENT_VERIFIED'::character varying)::text, ('UNAVAILABLE'::character varying)::text, ('POTENTIALLY_INCOMPATIBLE'::character varying)::text])))
);


ALTER TABLE registos.exercise_video_review OWNER TO pa_horas_ddl;

--
-- Name: exercise_video_review_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.exercise_video_review ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.exercise_video_review_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: exercises; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.exercises (
    id bigint NOT NULL,
    category character varying(255),
    name character varying(255) NOT NULL,
    video_url character varying(255) NOT NULL,
    subcategory character varying(255),
    clinical_indications character varying(500),
    equipaments character varying(255),
    archived boolean DEFAULT false NOT NULL,
    catalog_equipment character varying(80)
);


ALTER TABLE registos.exercises OWNER TO pa_horas_ddl;

--
-- Name: exercises_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.exercises ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.exercises_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: faturas_aprovisionamento_auditoria; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_aprovisionamento_auditoria (
    id bigint NOT NULL,
    utilizador_id uuid NOT NULL,
    autor_id uuid NOT NULL,
    permitido_antes boolean NOT NULL,
    permitido boolean NOT NULL,
    ocorrido_em timestamp with time zone NOT NULL,
    CONSTRAINT faturas_aprovisionamento_auditoria_check CHECK ((permitido_antes <> permitido))
);


ALTER TABLE registos.faturas_aprovisionamento_auditoria OWNER TO pa_horas_ddl;

--
-- Name: faturas_aprovisionamento_auditoria_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.faturas_aprovisionamento_auditoria ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.faturas_aprovisionamento_auditoria_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: faturas_auditoria; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_auditoria (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    importacao_id uuid NOT NULL,
    documento_id uuid,
    autor uuid NOT NULL,
    ocorrida_em timestamp with time zone NOT NULL,
    acao character varying(32) NOT NULL,
    CONSTRAINT faturas_auditoria_acao_check CHECK (((acao)::text = ANY (ARRAY[('IMPORTADA'::character varying)::text, ('ARQUIVO_INCOMPLETO'::character varying)::text, ('EM_REVISAO'::character varying)::text, ('CONFIRMADA'::character varying)::text, ('DOWNLOAD_AUTORIZADO'::character varying)::text, ('CATEGORIA_ALTERADA'::character varying)::text, ('ELIMINADA'::character varying)::text, ('DOCUMENTO_SUBSTITUIDO'::character varying)::text])))
);


ALTER TABLE registos.faturas_auditoria OWNER TO pa_horas_ddl;

--
-- Name: faturas_documento; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_documento (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    importacao_id uuid NOT NULL,
    ordem integer NOT NULL,
    tipo character varying(32) NOT NULL,
    paginas integer NOT NULL,
    tamanho integer NOT NULL,
    sha256 character varying(64) NOT NULL,
    chave character varying(80) NOT NULL,
    arquivado boolean NOT NULL,
    definitivo boolean NOT NULL,
    retirado_em timestamp with time zone,
    limpar_apos timestamp with time zone,
    CONSTRAINT ck_faturas_documento_retirado CHECK ((((retirado_em IS NULL) OR (NOT definitivo)) AND ((limpar_apos IS NULL) OR (retirado_em IS NOT NULL)))),
    CONSTRAINT faturas_documento_check CHECK (((NOT definitivo) OR arquivado)),
    CONSTRAINT faturas_documento_ordem_check CHECK ((ordem >= 0)),
    CONSTRAINT faturas_documento_paginas_check CHECK ((paginas > 0)),
    CONSTRAINT faturas_documento_sha256_check CHECK (((sha256)::text ~ '^[0-9a-f]{64}$'::text)),
    CONSTRAINT faturas_documento_tamanho_check CHECK ((tamanho > 0)),
    CONSTRAINT faturas_documento_tipo_check CHECK (((tipo)::text = ANY (ARRAY[('application/pdf'::character varying)::text, ('image/jpeg'::character varying)::text, ('image/png'::character varying)::text])))
);


ALTER TABLE registos.faturas_documento OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    autor uuid NOT NULL,
    reenvio_de uuid,
    inicio date NOT NULL,
    fim date NOT NULL,
    criado_em timestamp with time zone NOT NULL,
    aprovado_em timestamp with time zone,
    chave_automatica character varying(32),
    tipo character varying(16) NOT NULL,
    estado character varying(24) NOT NULL,
    relatorios jsonb NOT NULL,
    totais jsonb NOT NULL,
    quantidade_originais integer NOT NULL,
    CONSTRAINT faturas_envio_check CHECK ((fim >= inicio)),
    CONSTRAINT faturas_envio_estado_check CHECK (((estado)::text = ANY (ARRAY[('AGUARDA_APROVACAO'::character varying)::text, ('PREPARACAO'::character varying)::text, ('EM_ENVIO'::character varying)::text, ('FALHA_PREPARACAO'::character varying)::text, ('REVOGADO'::character varying)::text]))),
    CONSTRAINT faturas_envio_quantidade_originais_check CHECK ((quantidade_originais >= 0)),
    CONSTRAINT faturas_envio_tipo_check CHECK (((tipo)::text = ANY (ARRAY[('MANUAL'::character varying)::text, ('AUTOMATICO'::character varying)::text, ('COMPLEMENTAR'::character varying)::text, ('REENVIO'::character varying)::text])))
);


ALTER TABLE registos.faturas_envio OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio_auditoria; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio_auditoria (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    envio_id uuid,
    destinatario_id uuid,
    autor uuid,
    acao character varying(32) NOT NULL,
    momento timestamp with time zone NOT NULL,
    dados jsonb NOT NULL
);


ALTER TABLE registos.faturas_envio_auditoria OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio_config; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio_config (
    empresa_id uuid NOT NULL,
    autor uuid NOT NULL,
    periodicidade character varying(12) NOT NULL,
    dia integer NOT NULL,
    formatos jsonb NOT NULL,
    aprovacao_manual boolean NOT NULL,
    automatico boolean DEFAULT false NOT NULL,
    CONSTRAINT faturas_envio_config_dia_check CHECK (((dia >= 1) AND (dia <= 31))),
    CONSTRAINT faturas_envio_config_periodicidade_check CHECK (((periodicidade)::text = ANY (ARRAY[('MANUAL'::character varying)::text, ('MENSAL'::character varying)::text, ('TRIMESTRAL'::character varying)::text, ('ANUAL'::character varying)::text])))
);


ALTER TABLE registos.faturas_envio_config OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio_convite; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio_convite (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    envio_id uuid NOT NULL,
    destinatario_id uuid NOT NULL,
    email character varying(254) NOT NULL,
    nome character varying(120) NOT NULL,
    token_hash character varying(64),
    expira_em timestamp with time zone,
    revogado_em timestamp with time zone,
    primeiro_acesso timestamp with time zone,
    ultimo_download timestamp with time zone,
    entrega_id uuid,
    desafio_id uuid,
    desafio_hash character varying(64),
    desafio_expira timestamp with time zone,
    tentativas_codigo integer NOT NULL,
    janela_desafios timestamp with time zone,
    desafios_na_janela integer NOT NULL,
    sessao_hash character varying(64),
    sessao_expira timestamp with time zone,
    CONSTRAINT faturas_envio_convite_desafios_na_janela_check CHECK ((desafios_na_janela >= 0)),
    CONSTRAINT faturas_envio_convite_tentativas_codigo_check CHECK ((tentativas_codigo >= 0))
);


ALTER TABLE registos.faturas_envio_convite OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio_destinatario; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio_destinatario (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    nome character varying(120) NOT NULL,
    email character varying(254) NOT NULL,
    principal boolean NOT NULL,
    ativo boolean NOT NULL,
    verificado_em timestamp with time zone,
    verificacao_id uuid
);


ALTER TABLE registos.faturas_envio_destinatario OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio_evento; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio_evento (
    id character varying(120) NOT NULL,
    prestador_id character varying(100) NOT NULL,
    tipo character varying(40) NOT NULL,
    momento timestamp with time zone NOT NULL,
    chegada timestamp with time zone NOT NULL
);


ALTER TABLE registos.faturas_envio_evento OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio_item; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio_item (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    envio_id uuid NOT NULL,
    fatura_id uuid NOT NULL,
    revisao character varying(64) NOT NULL,
    apos_fecho boolean NOT NULL
);


ALTER TABLE registos.faturas_envio_item OWNER TO pa_horas_ddl;

--
-- Name: faturas_envio_outbox; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_envio_outbox (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    destinatario_id uuid NOT NULL,
    convite_id uuid,
    tipo character varying(14) NOT NULL,
    estado character varying(16) NOT NULL,
    criado_em timestamp with time zone NOT NULL,
    proxima_em timestamp with time zone NOT NULL,
    repetir_depois timestamp with time zone,
    expira_em timestamp with time zone NOT NULL,
    prova_hash character varying(64),
    publicacoes integer NOT NULL,
    tentativas integer NOT NULL,
    reserva uuid,
    iniciado_em timestamp with time zone,
    prestador_id character varying(100),
    aceite_em timestamp with time zone,
    entregue_em timestamp with time zone,
    ultimo_evento_em timestamp with time zone,
    erro character varying(48),
    CONSTRAINT faturas_envio_outbox_check CHECK ((((tipo)::text = 'VERIFICACAO'::text) = (convite_id IS NULL))),
    CONSTRAINT faturas_envio_outbox_estado_check CHECK (((estado)::text = ANY (ARRAY[('PENDENTE'::character varying)::text, ('A_ENVIAR'::character varying)::text, ('ACEITE'::character varying)::text, ('ENTREGUE'::character varying)::text, ('FALHA'::character varying)::text, ('INCERTO'::character varying)::text, ('CANCELADO'::character varying)::text]))),
    CONSTRAINT faturas_envio_outbox_publicacoes_check CHECK ((publicacoes >= 0)),
    CONSTRAINT faturas_envio_outbox_tentativas_check CHECK ((tentativas >= 0)),
    CONSTRAINT faturas_envio_outbox_tipo_check CHECK (((tipo)::text = ANY (ARRAY[('VERIFICACAO'::character varying)::text, ('CONVITE'::character varying)::text, ('CODIGO'::character varying)::text])))
);


ALTER TABLE registos.faturas_envio_outbox OWNER TO pa_horas_ddl;

--
-- Name: faturas_exportacao; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_exportacao (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    autor uuid NOT NULL,
    empresa_nome character varying(200) NOT NULL,
    empresa_nif character varying(9) NOT NULL,
    formato character varying(4) NOT NULL,
    estado character varying(16) NOT NULL,
    filtro jsonb NOT NULL,
    csv jsonb NOT NULL,
    quantidade integer NOT NULL,
    criada_em timestamp with time zone NOT NULL,
    gerada_em timestamp with time zone,
    expira_em timestamp with time zone,
    reserva_ate timestamp with time zone,
    reserva uuid,
    tentativas integer NOT NULL,
    chave character varying(150),
    erro character varying(48),
    CONSTRAINT faturas_exportacao_chave_check CHECK (((chave IS NULL) OR ((chave)::text ~~ 'relatorios/%'::text))),
    CONSTRAINT faturas_exportacao_check CHECK ((((estado)::text = 'A_PROCESSAR'::text) = ((reserva IS NOT NULL) AND (reserva_ate IS NOT NULL)))),
    CONSTRAINT faturas_exportacao_check1 CHECK ((((estado)::text = 'DISPONIVEL'::text) = ((chave IS NOT NULL) AND (gerada_em IS NOT NULL) AND (expira_em IS NOT NULL)))),
    CONSTRAINT faturas_exportacao_estado_check CHECK (((estado)::text = ANY (ARRAY[('PENDENTE'::character varying)::text, ('A_PROCESSAR'::character varying)::text, ('DISPONIVEL'::character varying)::text, ('FALHOU'::character varying)::text]))),
    CONSTRAINT faturas_exportacao_formato_check CHECK (((formato)::text = ANY (ARRAY[('XLSX'::character varying)::text, ('CSV'::character varying)::text, ('PDF'::character varying)::text, ('ZIP'::character varying)::text]))),
    CONSTRAINT faturas_exportacao_quantidade_check CHECK ((quantidade > 0)),
    CONSTRAINT faturas_exportacao_tentativas_check CHECK (((tentativas >= 0) AND (tentativas <= 2)))
);


ALTER TABLE registos.faturas_exportacao OWNER TO pa_horas_ddl;

--
-- Name: faturas_exportacao_item; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_exportacao_item (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    exportacao_id uuid NOT NULL,
    fatura_id uuid NOT NULL,
    ordem integer NOT NULL,
    snapshot jsonb NOT NULL,
    CONSTRAINT faturas_exportacao_item_ordem_check CHECK ((ordem >= 0))
);


ALTER TABLE registos.faturas_exportacao_item OWNER TO pa_horas_ddl;

--
-- Name: faturas_fatura; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_fatura (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    importacao_id uuid NOT NULL,
    autor uuid NOT NULL,
    confirmada_em timestamp with time zone NOT NULL,
    pais_emitente character varying(2) NOT NULL,
    nif_emitente character varying(32) NOT NULL,
    nome_emitente character varying(200),
    nif_adquirente character varying(32),
    tipo character varying(2) NOT NULL,
    numero character varying(120) NOT NULL,
    numero_normalizado character varying(120) NOT NULL,
    atcud character varying(70),
    data_emissao date NOT NULL,
    moeda character varying(3) NOT NULL,
    total numeric(19,4) NOT NULL,
    iva numeric(19,4) NOT NULL,
    confirmacao_sha256 character varying(64) NOT NULL,
    categoria character varying(80),
    CONSTRAINT faturas_fatura_categoria_check CHECK (((categoria IS NULL) OR (btrim((categoria)::text) <> ''::text))),
    CONSTRAINT faturas_fatura_confirmacao_sha256_check CHECK (((confirmacao_sha256)::text ~ '^[0-9a-f]{64}$'::text)),
    CONSTRAINT faturas_fatura_tipo_check CHECK (((tipo)::text = ANY (ARRAY[('FT'::character varying)::text, ('FS'::character varying)::text, ('FR'::character varying)::text, ('NC'::character varying)::text, ('ND'::character varying)::text])))
);


ALTER TABLE registos.faturas_fatura OWNER TO pa_horas_ddl;

--
-- Name: faturas_importacao; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_importacao (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    autor uuid NOT NULL,
    criada_em timestamp with time zone NOT NULL,
    estado character varying(24) NOT NULL,
    fatura_id uuid,
    extracao jsonb NOT NULL,
    CONSTRAINT faturas_importacao_check CHECK ((((estado)::text = 'CONFIRMADA'::text) = (fatura_id IS NOT NULL))),
    CONSTRAINT faturas_importacao_estado_check CHECK (((estado)::text = ANY (ARRAY[('PENDENTE_ARQUIVO'::character varying)::text, ('ARQUIVO_INCOMPLETO'::character varying)::text, ('EM_REVISAO'::character varying)::text, ('CONFIRMADA'::character varying)::text, ('ELIMINADA'::character varying)::text])))
);


ALTER TABLE registos.faturas_importacao OWNER TO pa_horas_ddl;

--
-- Name: faturas_iva; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_iva (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    fatura_id uuid NOT NULL,
    regiao character varying(12),
    regime character varying(24) NOT NULL,
    taxa numeric(7,4),
    base numeric(19,4) NOT NULL,
    imposto numeric(19,4) NOT NULL
);


ALTER TABLE registos.faturas_iva OWNER TO pa_horas_ddl;

--
-- Name: faturas_membro_auditoria; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.faturas_membro_auditoria (
    id uuid NOT NULL,
    empresa_id uuid NOT NULL,
    autor_user_public_id uuid NOT NULL,
    membro_user_public_id uuid NOT NULL,
    papel_anterior character varying(20),
    papel_atual character varying(20),
    ocorrido_em timestamp with time zone NOT NULL,
    CONSTRAINT ck_faturas_auditoria_alteracao CHECK (((papel_anterior)::text IS DISTINCT FROM (papel_atual)::text)),
    CONSTRAINT faturas_membro_auditoria_papel_anterior_check CHECK (((papel_anterior)::text = ANY (ARRAY[('PROPRIETARIO'::character varying)::text, ('GESTOR'::character varying)::text, ('OPERADOR'::character varying)::text, ('LEITOR'::character varying)::text]))),
    CONSTRAINT faturas_membro_auditoria_papel_atual_check CHECK (((papel_atual)::text = ANY (ARRAY[('PROPRIETARIO'::character varying)::text, ('GESTOR'::character varying)::text, ('OPERADOR'::character varying)::text, ('LEITOR'::character varying)::text])))
);


ALTER TABLE registos.faturas_membro_auditoria OWNER TO pa_horas_ddl;

--
-- Name: hours_business_entry; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.hours_business_entry (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    project_id uuid NOT NULL,
    author_id uuid NOT NULL,
    work_day date NOT NULL,
    started time without time zone NOT NULL,
    finished time without time zone NOT NULL,
    CONSTRAINT hours_business_entry_check CHECK ((finished > started))
);


ALTER TABLE registos.hours_business_entry OWNER TO user_postgres;

--
-- Name: hours_business_project; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.hours_business_project (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    name character varying(120) NOT NULL,
    client character varying(120) NOT NULL,
    budget integer NOT NULL,
    rate numeric(10,2) NOT NULL,
    cost numeric(10,2) NOT NULL,
    billable boolean NOT NULL,
    CONSTRAINT hours_business_project_budget_check CHECK ((budget > 0)),
    CONSTRAINT hours_business_project_client_check CHECK ((btrim((client)::text) <> ''::text)),
    CONSTRAINT hours_business_project_cost_check CHECK ((cost >= (0)::numeric)),
    CONSTRAINT hours_business_project_name_check CHECK ((btrim((name)::text) <> ''::text)),
    CONSTRAINT hours_business_project_rate_check CHECK ((rate >= (0)::numeric))
);


ALTER TABLE registos.hours_business_project OWNER TO user_postgres;

--
-- Name: hours_commercial; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.hours_commercial (
    owner_name character varying(100) NOT NULL,
    revision bigint NOT NULL,
    settings text NOT NULL
);


ALTER TABLE registos.hours_commercial OWNER TO user_postgres;

--
-- Name: jogos_tv; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.jogos_tv (
    id bigint NOT NULL,
    canal character varying(255),
    competicao character varying(255),
    data_criacao timestamp(6) without time zone,
    equipas character varying(255) NOT NULL,
    hora character varying(255)
);


ALTER TABLE registos.jogos_tv OWNER TO user_postgres;

--
-- Name: jogos_tv_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

ALTER TABLE registos.jogos_tv ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.jogos_tv_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: legacy_plan_read; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.legacy_plan_read (
    plan_id uuid NOT NULL,
    reader_id uuid NOT NULL,
    reader_kind character varying(12) NOT NULL,
    original_name text NOT NULL,
    original_link text NOT NULL,
    evidence text NOT NULL,
    recorded_by text DEFAULT CURRENT_USER NOT NULL,
    recorded_at timestamp with time zone DEFAULT now() NOT NULL,
    revoked_at timestamp with time zone,
    CONSTRAINT legacy_plan_read_evidence_check CHECK ((length(TRIM(BOTH FROM evidence)) > 0)),
    CONSTRAINT legacy_plan_read_original_name_check CHECK ((length(TRIM(BOTH FROM original_name)) > 0)),
    CONSTRAINT legacy_plan_read_reader_kind_check CHECK (((reader_kind)::text = ANY (ARRAY[('OWNER'::character varying)::text, ('SPECIALIST'::character varying)::text])))
);


ALTER TABLE registos.legacy_plan_read OWNER TO pa_horas_ddl;

--
-- Name: legacy_training_applied_operation; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.legacy_training_applied_operation (
    fingerprint character(64) NOT NULL
);


ALTER TABLE registos.legacy_training_applied_operation OWNER TO pa_horas_ddl;

--
-- Name: legacy_training_delegation; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.legacy_training_delegation (
    id bigint NOT NULL,
    professional_id uuid NOT NULL,
    practitioner_id uuid NOT NULL,
    operation character varying(32) NOT NULL,
    revoked_at timestamp with time zone,
    CONSTRAINT legacy_training_delegation_check CHECK ((professional_id <> practitioner_id)),
    CONSTRAINT legacy_training_delegation_operation_check CHECK (((operation)::text = ANY (ARRAY[('READ_RECORDS'::character varying)::text, ('CREATE_RECORD'::character varying)::text, ('EDIT_RECORD'::character varying)::text, ('READ_PAYMENT'::character varying)::text, ('CREATE_PAYMENT'::character varying)::text, ('RESEND_RECEIPT'::character varying)::text])))
);


ALTER TABLE registos.legacy_training_delegation OWNER TO pa_horas_ddl;

--
-- Name: legacy_training_delegation_audit; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.legacy_training_delegation_audit (
    id bigint NOT NULL,
    administrator_id uuid NOT NULL,
    professional_id uuid NOT NULL,
    practitioner_id uuid NOT NULL,
    operation character varying(32) NOT NULL,
    active boolean NOT NULL,
    evidence_reference character varying(120) NOT NULL,
    happened_at timestamp with time zone DEFAULT now() NOT NULL
);


ALTER TABLE registos.legacy_training_delegation_audit OWNER TO pa_horas_ddl;

--
-- Name: legacy_training_delegation_audit_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.legacy_training_delegation_audit ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.legacy_training_delegation_audit_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: legacy_training_delegation_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.legacy_training_delegation ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.legacy_training_delegation_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: legacy_training_purchase_replay; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.legacy_training_purchase_replay (
    request_key uuid NOT NULL,
    fingerprint character(64) NOT NULL
);


ALTER TABLE registos.legacy_training_purchase_replay OWNER TO pa_horas_ddl;

--
-- Name: legacy_training_write_guard; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.legacy_training_write_guard (
    member_number character varying(255) NOT NULL
);


ALTER TABLE registos.legacy_training_write_guard OWNER TO pa_horas_ddl;

--
-- Name: nutrition_clearance; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.nutrition_clearance (
    professional uuid NOT NULL,
    evidence_ref text NOT NULL,
    verified_by uuid NOT NULL,
    verified_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    valid_until timestamp with time zone NOT NULL,
    revoked_at timestamp with time zone,
    CONSTRAINT nutrition_clearance_check CHECK ((verified_by <> professional)),
    CONSTRAINT nutrition_clearance_evidence_ref_check CHECK ((length(TRIM(BOTH FROM evidence_ref)) > 0))
);


ALTER TABLE registos.nutrition_clearance OWNER TO pa_horas_ddl;

--
-- Name: nutrition_revision; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.nutrition_revision (
    id uuid NOT NULL,
    plan_id uuid NOT NULL,
    version integer NOT NULL,
    author uuid NOT NULL,
    subject text,
    recorded_at timestamp with time zone NOT NULL,
    status character varying(12) NOT NULL,
    payload jsonb NOT NULL,
    CONSTRAINT nutrition_revision_status_check CHECK (((status)::text = ANY (ARRAY[('DRAFT'::character varying)::text, ('VALIDATED'::character varying)::text, ('PUBLISHED'::character varying)::text]))),
    CONSTRAINT nutrition_revision_version_check CHECK ((version > 0))
);


ALTER TABLE registos.nutrition_revision OWNER TO pa_horas_ddl;

--
-- Name: pathologies; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.pathologies (
    id bigint NOT NULL,
    category character varying(50),
    name character varying(100) NOT NULL
);


ALTER TABLE registos.pathologies OWNER TO user_postgres;

--
-- Name: pathologies_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

ALTER TABLE registos.pathologies ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.pathologies_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: plano_dados; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.plano_dados (
    link text NOT NULL,
    dados jsonb NOT NULL,
    atualizado_em timestamp with time zone DEFAULT now() NOT NULL,
    username character varying(255)
);


ALTER TABLE registos.plano_dados OWNER TO user_postgres;

--
-- Name: plano_pagamento; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.plano_pagamento (
    id bigint NOT NULL,
    assinatura text,
    aulas_pack integer NOT NULL,
    data_pack date,
    no_socio character varying(255),
    nome_socio character varying(255),
    pack_name character varying(255),
    valor double precision NOT NULL,
    tipo_pack character varying(255),
    email_socio character varying(255)
);


ALTER TABLE registos.plano_pagamento OWNER TO user_postgres;

--
-- Name: plano_pagamento_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

ALTER TABLE registos.plano_pagamento ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.plano_pagamento_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: precopt; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.precopt (
    id bigint NOT NULL,
    descricao character varying(255),
    nome_pack character varying(255),
    tipo character varying(255),
    valor double precision NOT NULL
);


ALTER TABLE registos.precopt OWNER TO user_postgres;

--
-- Name: precopt_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

ALTER TABLE registos.precopt ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.precopt_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: training_catalog_partition; Type: VIEW; Schema: registos; Owner: pa_horas_ddl
--

CREATE VIEW registos.training_catalog_partition AS
 WITH ranked AS (
         SELECT exercises.id,
            (exercises.catalog_equipment IS NOT NULL) AS professional,
            first_value(exercises.id) OVER (PARTITION BY (regexp_replace(lower((exercises.name)::text), '[^[:alnum:]]+'::text, ''::text, 'g'::text)) ORDER BY (exercises.catalog_equipment IS NOT NULL) DESC, ((exercises.name)::text = btrim((exercises.name)::text)) DESC, exercises.id) AS canonical_id
           FROM registos.exercises
        )
 SELECT id,
    canonical_id,
        CASE
            WHEN (canonical_id <> id) THEN 'ALIAS'::text
            WHEN professional THEN 'PROFESSIONAL'::text
            ELSE 'LEGACY'::text
        END AS scope
   FROM ranked;


ALTER VIEW registos.training_catalog_partition OWNER TO pa_horas_ddl;

--
-- Name: training_catalog_review; Type: VIEW; Schema: registos; Owner: pa_horas_ddl
--

CREATE VIEW registos.training_catalog_review AS
 SELECT e.id,
    COALESCE((((m.state)::text = 'VERIFIED'::text) AND (m.metadata IS NOT NULL) AND (EXISTS ( SELECT
           FROM registos.exercise_catalog_change c
          WHERE ((c.exercise_id = e.id) AND ((c.action)::text = 'VERIFIED'::text))))), false) AS reviewed,
    COALESCE(((v.state)::text = 'CONTENT_VERIFIED'::text), false) AS video_reviewed
   FROM ((registos.exercises e
     LEFT JOIN registos.exercise_catalog_metadata m ON ((m.exercise_id = e.id)))
     LEFT JOIN LATERAL ( SELECT exercise_video_review.state
           FROM registos.exercise_video_review
          WHERE ((exercise_video_review.exercise_id = e.id) AND ((exercise_video_review.reference_hash)::text = md5(btrim((e.video_url)::text))))
          ORDER BY exercise_video_review.id DESC
         LIMIT 1) v ON (true));


ALTER VIEW registos.training_catalog_review OWNER TO pa_horas_ddl;

--
-- Name: professional_exercises; Type: VIEW; Schema: registos; Owner: pa_horas_ddl
--

CREATE VIEW registos.professional_exercises AS
 SELECT e.id,
    e.name,
        CASE e.name
            WHEN 'Jump Squat'::text THEN 'PERNAS'::character varying
            WHEN 'Kettlebell Swing'::text THEN 'PERNAS'::character varying
            WHEN 'Cossack Squat'::text THEN 'PERNAS'::character varying
            WHEN 'Bear Crawl'::text THEN 'CORE'::character varying
            ELSE e.category
        END AS category,
        CASE e.name
            WHEN 'Pallof Press'::text THEN 'Anti-rotação'::character varying
            WHEN 'Cossack Squat'::text THEN 'Adutores'::character varying
            WHEN 'Deep Squat Hold'::text THEN 'Anca'::character varying
            WHEN 'Shin Box Get-Up'::text THEN 'Anca'::character varying
            ELSE e.subcategory
        END AS subcategory,
        CASE e.name
            WHEN 'Dead Bug'::text THEN 'Halteres'::character varying
            WHEN 'Dragon Flag'::text THEN 'Banco'::character varying
            WHEN 'Bodyweight Triceps Extension'::text THEN 'Barra fixa'::character varying
            WHEN 'Step-Down'::text THEN 'Step'::character varying
            WHEN 'Elevated Pike Push-Up'::text THEN 'Banco'::character varying
            WHEN 'Decline Push-Up'::text THEN 'Banco'::character varying
            WHEN 'Incline Push-Up'::text THEN 'Banco'::character varying
            WHEN 'Nordic Hamstring Curl'::text THEN 'Apoio para pés'::character varying
            ELSE e.catalog_equipment
        END AS catalog_equipment,
        CASE
            WHEN r.video_reviewed THEN e.video_url
            ELSE ''::character varying
        END AS video_url,
    e.clinical_indications,
    r.reviewed
   FROM ((registos.exercises e
     JOIN registos.training_catalog_partition p ON (((p.id = e.id) AND (p.scope = 'PROFESSIONAL'::text))))
     JOIN registos.training_catalog_review r ON ((r.id = e.id)))
  WHERE (COALESCE(((to_jsonb(e.*) ->> 'archived'::text))::boolean, false) = false);


ALTER VIEW registos.professional_exercises OWNER TO pa_horas_ddl;

--
-- Name: registo_historico; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.registo_historico (
    public_id uuid NOT NULL,
    dados_anteriores_json text,
    data_alteracao timestamp(6) without time zone,
    operacao character varying(255),
    registo_public_id character varying(255),
    utilizador_alteracao character varying(255),
    CONSTRAINT registo_historico_operacao_check CHECK (((operacao)::text = ANY (ARRAY[('CREATE'::character varying)::text, ('UPDATE'::character varying)::text, ('DELETE'::character varying)::text])))
);


ALTER TABLE registos.registo_historico OWNER TO user_postgres;

--
-- Name: registo_treino; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.registo_treino (
    id bigint NOT NULL,
    assinatura text,
    aulas_feitas integer NOT NULL,
    aulas_pack integer NOT NULL,
    data date,
    hora character varying(255),
    no_socio character varying(255),
    nome_socio character varying(255),
    programa character varying(255),
    saldo integer NOT NULL,
    servico_id character varying(255),
    valor double precision NOT NULL,
    pack_valor double precision,
    plano_pagamento_id bigint,
    pack_name character varying(255),
    duracao_minutos integer
);


ALTER TABLE registos.registo_treino OWNER TO user_postgres;

--
-- Name: registo_treino_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

ALTER TABLE registos.registo_treino ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.registo_treino_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: registos_horas; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.registos_horas (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    data_registo date NOT NULL,
    descricao character varying(500),
    has_audit_history boolean,
    hora_entrada time(6) without time zone NOT NULL,
    hora_saida time(6) without time zone,
    horas_trabalhadas double precision,
    project_name character varying(255),
    public_id uuid NOT NULL,
    updated_at timestamp(6) without time zone,
    username character varying(100) NOT NULL
);


ALTER TABLE registos.registos_horas OWNER TO user_postgres;

--
-- Name: registos_horas_id_seq; Type: SEQUENCE; Schema: registos; Owner: user_postgres
--

CREATE SEQUENCE registos.registos_horas_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


ALTER SEQUENCE registos.registos_horas_id_seq OWNER TO user_postgres;

--
-- Name: registos_horas_id_seq; Type: SEQUENCE OWNED BY; Schema: registos; Owner: user_postgres
--

ALTER SEQUENCE registos.registos_horas_id_seq OWNED BY registos.registos_horas.id;


--
-- Name: training_access_notice; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.training_access_notice (
    plan_id uuid NOT NULL,
    valid_until timestamp with time zone NOT NULL,
    days_before smallint NOT NULL,
    claimed_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT training_access_notice_days_before_check CHECK ((days_before = ANY (ARRAY[0, 1, 5])))
);


ALTER TABLE registos.training_access_notice OWNER TO pa_horas_ddl;

--
-- Name: training_ai_daily_quota; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.training_ai_daily_quota (
    quota_day date NOT NULL,
    quota_scope character varying(64) NOT NULL,
    attempts integer NOT NULL,
    tokens integer NOT NULL,
    CONSTRAINT training_ai_daily_quota_attempts_check CHECK ((attempts >= 0)),
    CONSTRAINT training_ai_daily_quota_tokens_check CHECK ((tokens >= 0))
);


ALTER TABLE registos.training_ai_daily_quota OWNER TO pa_horas_ddl;

--
-- Name: training_catalog_event; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.training_catalog_event (
    id bigint NOT NULL,
    happened_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    environment character varying(32) NOT NULL,
    kind character varying(32) NOT NULL,
    subject character varying(80) NOT NULL,
    actor character varying(180),
    payload jsonb NOT NULL
);


ALTER TABLE registos.training_catalog_event OWNER TO pa_horas_ddl;

--
-- Name: training_catalog_event_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.training_catalog_event ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME registos.training_catalog_event_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: training_guide_progress; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.training_guide_progress (
    username character varying(255) NOT NULL,
    exercise_id character varying(80) NOT NULL
);


ALTER TABLE registos.training_guide_progress OWNER TO user_postgres;

--
-- Name: training_prescription_assignment; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.training_prescription_assignment (
    specialist_id uuid NOT NULL,
    practitioner_id uuid NOT NULL,
    granted_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    recorded_by text DEFAULT CURRENT_USER NOT NULL,
    evidence text NOT NULL,
    revoked_at timestamp with time zone,
    CONSTRAINT training_prescription_assignment_check CHECK ((specialist_id <> practitioner_id)),
    CONSTRAINT training_prescription_assignment_check1 CHECK (((revoked_at IS NULL) OR (revoked_at >= granted_at))),
    CONSTRAINT training_prescription_assignment_evidence_check CHECK ((length(TRIM(BOTH FROM evidence)) > 0))
);


ALTER TABLE registos.training_prescription_assignment OWNER TO pa_horas_ddl;

--
-- Name: training_session_observation; Type: TABLE; Schema: registos; Owner: pa_horas_ddl
--

CREATE TABLE registos.training_session_observation (
    id bigint NOT NULL,
    subject character varying(255) NOT NULL,
    session_key uuid NOT NULL,
    plan_id uuid NOT NULL,
    plan_version character varying(64) NOT NULL,
    day character varying(120) NOT NULL,
    performed_at timestamp with time zone NOT NULL,
    training_week date NOT NULL,
    recorded_at timestamp with time zone NOT NULL,
    recorded_by character varying(255) NOT NULL,
    request_digest character varying(64) NOT NULL,
    details jsonb NOT NULL
);


ALTER TABLE registos.training_session_observation OWNER TO pa_horas_ddl;

--
-- Name: training_session_observation_id_seq; Type: SEQUENCE; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE registos.training_session_observation ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME registos.training_session_observation_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: training_workout_session; Type: TABLE; Schema: registos; Owner: user_postgres
--

CREATE TABLE registos.training_workout_session (
    username text NOT NULL,
    plan_id uuid NOT NULL,
    plan_day character varying(120) NOT NULL,
    revision integer NOT NULL,
    history jsonb NOT NULL,
    CONSTRAINT training_workout_session_revision_check CHECK ((revision > 0))
);


ALTER TABLE registos.training_workout_session OWNER TO user_postgres;

--
-- Name: jwt_token_users; Type: TABLE; Schema: security; Owner: pa_horas_ddl
--

CREATE TABLE security.jwt_token_users (
    id bigint NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    issued_at timestamp(6) with time zone NOT NULL,
    public_id uuid NOT NULL,
    revoked boolean NOT NULL,
    token character varying(2000) NOT NULL,
    users_id bigint NOT NULL,
    token_digest text NOT NULL
);


ALTER TABLE security.jwt_token_users OWNER TO pa_horas_ddl;

--
-- Name: jwt_token_users_id_seq; Type: SEQUENCE; Schema: security; Owner: pa_horas_ddl
--

ALTER TABLE security.jwt_token_users ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME security.jwt_token_users_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: password_reset_tokens; Type: TABLE; Schema: security; Owner: user_postgres
--

CREATE TABLE security.password_reset_tokens (
    id bigint NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    token_hash character varying(64) NOT NULL,
    users_id bigint NOT NULL
);


ALTER TABLE security.password_reset_tokens OWNER TO user_postgres;

--
-- Name: password_reset_tokens_id_seq; Type: SEQUENCE; Schema: security; Owner: user_postgres
--

ALTER TABLE security.password_reset_tokens ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME security.password_reset_tokens_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: absences id; Type: DEFAULT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.absences ALTER COLUMN id SET DEFAULT nextval('public.absences_id_seq'::regclass);


--
-- Name: orcamentos_mensais id; Type: DEFAULT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.orcamentos_mensais ALTER COLUMN id SET DEFAULT nextval('public.orcamentos_mensais_id_seq'::regclass);


--
-- Name: registos_horas id; Type: DEFAULT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.registos_horas ALTER COLUMN id SET DEFAULT nextval('registos.registos_horas_id_seq'::regclass);


--
-- Name: tb_emails tb_emails_pkey; Type: CONSTRAINT; Schema: auditoria; Owner: user_postgres
--

ALTER TABLE ONLY auditoria.tb_emails
    ADD CONSTRAINT tb_emails_pkey PRIMARY KEY (id);


--
-- Name: password_vault idx_vault_public_id; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.password_vault
    ADD CONSTRAINT idx_vault_public_id UNIQUE (public_id);


--
-- Name: password_vault password_vault_pkey; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.password_vault
    ADD CONSTRAINT password_vault_pkey PRIMARY KEY (id);


--
-- Name: tb_projetos tb_projetos_pkey; Type: CONSTRAINT; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE ONLY auth.tb_projetos
    ADD CONSTRAINT tb_projetos_pkey PRIMARY KEY (id);


--
-- Name: tb_users tb_users_pkey; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.tb_users
    ADD CONSTRAINT tb_users_pkey PRIMARY KEY (id);


--
-- Name: tb_users tb_users_telegram_chat_id_key; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.tb_users
    ADD CONSTRAINT tb_users_telegram_chat_id_key UNIQUE (telegram_chat_id);


--
-- Name: tb_users uc_numero_socio; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.tb_users
    ADD CONSTRAINT uc_numero_socio UNIQUE (numero_socio);


--
-- Name: tb_users uk46vd8n7ps2aplnkegkfwftuuk; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.tb_users
    ADD CONSTRAINT uk46vd8n7ps2aplnkegkfwftuuk UNIQUE (facebook_id);


--
-- Name: tb_users uk8n82lwp7lflhwda2v2v3wckc9; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.tb_users
    ADD CONSTRAINT uk8n82lwp7lflhwda2v2v3wckc9 UNIQUE (username);


--
-- Name: tb_projetos uk_project_by_user; Type: CONSTRAINT; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE ONLY auth.tb_projetos
    ADD CONSTRAINT uk_project_by_user UNIQUE (username, project_name);


--
-- Name: tb_users ukgrd22228p1miaivbn9yg178pm; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.tb_users
    ADD CONSTRAINT ukgrd22228p1miaivbn9yg178pm UNIQUE (email);


--
-- Name: tb_users ukno8lguk8sl6f2etkd57gfvr5a; Type: CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.tb_users
    ADD CONSTRAINT ukno8lguk8sl6f2etkd57gfvr5a UNIQUE (public_id);


--
-- Name: user_profile_images ukrs5tyq3otir4i10id0h6ro0f; Type: CONSTRAINT; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE ONLY auth.user_profile_images
    ADD CONSTRAINT ukrs5tyq3otir4i10id0h6ro0f UNIQUE (username, image_type);


--
-- Name: user_profile_images user_profile_images_pkey; Type: CONSTRAINT; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE ONLY auth.user_profile_images
    ADD CONSTRAINT user_profile_images_pkey PRIMARY KEY (id);


--
-- Name: dashboard_subscriptions dashboard_subscriptions_checkout_id_key; Type: CONSTRAINT; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE ONLY billing.dashboard_subscriptions
    ADD CONSTRAINT dashboard_subscriptions_checkout_id_key UNIQUE (checkout_id);


--
-- Name: dashboard_subscriptions dashboard_subscriptions_id_key; Type: CONSTRAINT; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE ONLY billing.dashboard_subscriptions
    ADD CONSTRAINT dashboard_subscriptions_id_key UNIQUE (id);


--
-- Name: dashboard_subscriptions dashboard_subscriptions_pkey; Type: CONSTRAINT; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE ONLY billing.dashboard_subscriptions
    ADD CONSTRAINT dashboard_subscriptions_pkey PRIMARY KEY (seq);


--
-- Name: dashboard_subscriptions dashboard_subscriptions_stripe_subscription_id_key; Type: CONSTRAINT; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE ONLY billing.dashboard_subscriptions
    ADD CONSTRAINT dashboard_subscriptions_stripe_subscription_id_key UNIQUE (stripe_subscription_id);


--
-- Name: dashboard_trials dashboard_trials_pkey; Type: CONSTRAINT; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE ONLY billing.dashboard_trials
    ADD CONSTRAINT dashboard_trials_pkey PRIMARY KEY (scope_key);


--
-- Name: stripe_webhook_receipt stripe_webhook_receipt_pkey; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.stripe_webhook_receipt
    ADD CONSTRAINT stripe_webhook_receipt_pkey PRIMARY KEY (event_id);


--
-- Name: tb_payment_history tb_payment_history_pkey; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.tb_payment_history
    ADD CONSTRAINT tb_payment_history_pkey PRIMARY KEY (id);


--
-- Name: tb_subscriptions tb_subscriptions_pkey; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.tb_subscriptions
    ADD CONSTRAINT tb_subscriptions_pkey PRIMARY KEY (id);


--
-- Name: training_event_cursor training_event_cursor_pkey; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.training_event_cursor
    ADD CONSTRAINT training_event_cursor_pkey PRIMARY KEY (stream);


--
-- Name: training_grant training_grant_payment_id_key; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.training_grant
    ADD CONSTRAINT training_grant_payment_id_key UNIQUE (payment_id);


--
-- Name: training_grant training_grant_pkey; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.training_grant
    ADD CONSTRAINT training_grant_pkey PRIMARY KEY (request_id);


--
-- Name: training_refund training_refund_event_id_key; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.training_refund
    ADD CONSTRAINT training_refund_event_id_key UNIQUE (event_id);


--
-- Name: training_refund training_refund_pkey; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.training_refund
    ADD CONSTRAINT training_refund_pkey PRIMARY KEY (payment_intent);


--
-- Name: tb_subscriptions uke8cio98v0nby9ad1ycj3vr21r; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.tb_subscriptions
    ADD CONSTRAINT uke8cio98v0nby9ad1ycj3vr21r UNIQUE (stripe_subscription_id);


--
-- Name: tb_payment_history ukrmdplwlomht38k2ffblde5tqg; Type: CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.tb_payment_history
    ADD CONSTRAINT ukrmdplwlomht38k2ffblde5tqg UNIQUE (stripe_event_id);


--
-- Name: flyway_schema_history flyway_schema_history_pk; Type: CONSTRAINT; Schema: proact_release; Owner: pa_horas_ddl
--

ALTER TABLE ONLY proact_release.flyway_schema_history
    ADD CONSTRAINT flyway_schema_history_pk PRIMARY KEY (installed_rank);


--
-- Name: absences absences_pkey; Type: CONSTRAINT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.absences
    ADD CONSTRAINT absences_pkey PRIMARY KEY (id);


--
-- Name: app_expenses app_expenses_pkey; Type: CONSTRAINT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.app_expenses
    ADD CONSTRAINT app_expenses_pkey PRIMARY KEY (id);


--
-- Name: flyway_schema_history flyway_schema_history_pk; Type: CONSTRAINT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.flyway_schema_history
    ADD CONSTRAINT flyway_schema_history_pk PRIMARY KEY (installed_rank);


--
-- Name: jogos_tv jogos_tv_pkey; Type: CONSTRAINT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.jogos_tv
    ADD CONSTRAINT jogos_tv_pkey PRIMARY KEY (id);


--
-- Name: orcamentos_mensais orcamentos_mensais_pkey; Type: CONSTRAINT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.orcamentos_mensais
    ADD CONSTRAINT orcamentos_mensais_pkey PRIMARY KEY (id);


--
-- Name: absences uk_ipwouxpo5jvxlcd4ob9kb15u5; Type: CONSTRAINT; Schema: public; Owner: user_postgres
--

ALTER TABLE ONLY public.absences
    ADD CONSTRAINT uk_ipwouxpo5jvxlcd4ob9kb15u5 UNIQUE (public_id);


--
-- Name: app_expenses app_expenses_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.app_expenses
    ADD CONSTRAINT app_expenses_pkey PRIMARY KEY (id);


--
-- Name: body_measurement body_measurement_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.body_measurement
    ADD CONSTRAINT body_measurement_pkey PRIMARY KEY (id);


--
-- Name: body_measurement body_measurement_practitioner_recorder_measured_on_fingerpr_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.body_measurement
    ADD CONSTRAINT body_measurement_practitioner_recorder_measured_on_fingerpr_key UNIQUE (practitioner, recorder, measured_on, fingerprint);


--
-- Name: eventos eventos_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.eventos
    ADD CONSTRAINT eventos_pkey PRIMARY KEY (id);


--
-- Name: exercise_catalog_change exercise_catalog_change_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_catalog_change
    ADD CONSTRAINT exercise_catalog_change_pkey PRIMARY KEY (id);


--
-- Name: exercise_catalog_metadata exercise_catalog_metadata_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_catalog_metadata
    ADD CONSTRAINT exercise_catalog_metadata_pkey PRIMARY KEY (exercise_id);


--
-- Name: exercise_catalog_relation exercise_catalog_relation_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_catalog_relation
    ADD CONSTRAINT exercise_catalog_relation_pkey PRIMARY KEY (exercise_id, target_exercise_id);


--
-- Name: exercise_classification_budget exercise_classification_budget_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_classification_budget
    ADD CONSTRAINT exercise_classification_budget_pkey PRIMARY KEY (id);


--
-- Name: exercise_classification_proposal exercise_classification_proposal_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_classification_proposal
    ADD CONSTRAINT exercise_classification_proposal_pkey PRIMARY KEY (id);


--
-- Name: exercise_history exercise_history_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.exercise_history
    ADD CONSTRAINT exercise_history_pkey PRIMARY KEY (id);


--
-- Name: exercise_video_review exercise_video_review_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_video_review
    ADD CONSTRAINT exercise_video_review_pkey PRIMARY KEY (id);


--
-- Name: exercises exercises_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercises
    ADD CONSTRAINT exercises_pkey PRIMARY KEY (id);


--
-- Name: faturas_aprovisionamento_auditoria faturas_aprovisionamento_auditoria_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_aprovisionamento_auditoria
    ADD CONSTRAINT faturas_aprovisionamento_auditoria_pkey PRIMARY KEY (id);


--
-- Name: faturas_auditoria faturas_auditoria_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_auditoria
    ADD CONSTRAINT faturas_auditoria_pkey PRIMARY KEY (id);


--
-- Name: faturas_documento faturas_documento_chave_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_documento
    ADD CONSTRAINT faturas_documento_chave_key UNIQUE (chave);


--
-- Name: faturas_documento faturas_documento_empresa_id_importacao_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_documento
    ADD CONSTRAINT faturas_documento_empresa_id_importacao_id_id_key UNIQUE (empresa_id, importacao_id, id);


--
-- Name: faturas_documento faturas_documento_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_documento
    ADD CONSTRAINT faturas_documento_pkey PRIMARY KEY (id);


--
-- Name: faturas_empresa faturas_empresa_nif_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_empresa
    ADD CONSTRAINT faturas_empresa_nif_key UNIQUE (nif);


--
-- Name: faturas_empresa faturas_empresa_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_empresa
    ADD CONSTRAINT faturas_empresa_pkey PRIMARY KEY (id);


--
-- Name: faturas_envio_auditoria faturas_envio_auditoria_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_auditoria
    ADD CONSTRAINT faturas_envio_auditoria_pkey PRIMARY KEY (id);


--
-- Name: faturas_envio_config faturas_envio_config_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_config
    ADD CONSTRAINT faturas_envio_config_pkey PRIMARY KEY (empresa_id);


--
-- Name: faturas_envio_convite faturas_envio_convite_empresa_id_envio_id_destinatario_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_convite
    ADD CONSTRAINT faturas_envio_convite_empresa_id_envio_id_destinatario_id_key UNIQUE (empresa_id, envio_id, destinatario_id);


--
-- Name: faturas_envio_convite faturas_envio_convite_empresa_id_id_destinatario_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_convite
    ADD CONSTRAINT faturas_envio_convite_empresa_id_id_destinatario_id_key UNIQUE (empresa_id, id, destinatario_id);


--
-- Name: faturas_envio_convite faturas_envio_convite_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_convite
    ADD CONSTRAINT faturas_envio_convite_pkey PRIMARY KEY (id);


--
-- Name: faturas_envio_destinatario faturas_envio_destinatario_empresa_id_email_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_destinatario
    ADD CONSTRAINT faturas_envio_destinatario_empresa_id_email_key UNIQUE (empresa_id, email);


--
-- Name: faturas_envio_destinatario faturas_envio_destinatario_empresa_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_destinatario
    ADD CONSTRAINT faturas_envio_destinatario_empresa_id_id_key UNIQUE (empresa_id, id);


--
-- Name: faturas_envio_destinatario faturas_envio_destinatario_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_destinatario
    ADD CONSTRAINT faturas_envio_destinatario_pkey PRIMARY KEY (id);


--
-- Name: faturas_envio faturas_envio_empresa_id_chave_automatica_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio
    ADD CONSTRAINT faturas_envio_empresa_id_chave_automatica_key UNIQUE (empresa_id, chave_automatica);


--
-- Name: faturas_envio faturas_envio_empresa_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio
    ADD CONSTRAINT faturas_envio_empresa_id_id_key UNIQUE (empresa_id, id);


--
-- Name: faturas_envio_evento faturas_envio_evento_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_evento
    ADD CONSTRAINT faturas_envio_evento_pkey PRIMARY KEY (id);


--
-- Name: faturas_envio_item faturas_envio_item_empresa_id_envio_id_fatura_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_item
    ADD CONSTRAINT faturas_envio_item_empresa_id_envio_id_fatura_id_key UNIQUE (empresa_id, envio_id, fatura_id);


--
-- Name: faturas_envio_item faturas_envio_item_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_item
    ADD CONSTRAINT faturas_envio_item_pkey PRIMARY KEY (id);


--
-- Name: faturas_envio_outbox faturas_envio_outbox_empresa_id_id_destinatario_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_outbox
    ADD CONSTRAINT faturas_envio_outbox_empresa_id_id_destinatario_id_key UNIQUE (empresa_id, id, destinatario_id);


--
-- Name: faturas_envio_outbox faturas_envio_outbox_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_outbox
    ADD CONSTRAINT faturas_envio_outbox_pkey PRIMARY KEY (id);


--
-- Name: faturas_envio_outbox faturas_envio_outbox_prestador_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_outbox
    ADD CONSTRAINT faturas_envio_outbox_prestador_id_key UNIQUE (prestador_id);


--
-- Name: faturas_envio faturas_envio_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio
    ADD CONSTRAINT faturas_envio_pkey PRIMARY KEY (id);


--
-- Name: faturas_exportacao faturas_exportacao_chave_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao
    ADD CONSTRAINT faturas_exportacao_chave_key UNIQUE (chave);


--
-- Name: faturas_exportacao faturas_exportacao_empresa_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao
    ADD CONSTRAINT faturas_exportacao_empresa_id_id_key UNIQUE (empresa_id, id);


--
-- Name: faturas_exportacao_item faturas_exportacao_item_empresa_id_exportacao_id_fatura_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao_item
    ADD CONSTRAINT faturas_exportacao_item_empresa_id_exportacao_id_fatura_id_key UNIQUE (empresa_id, exportacao_id, fatura_id);


--
-- Name: faturas_exportacao_item faturas_exportacao_item_empresa_id_exportacao_id_ordem_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao_item
    ADD CONSTRAINT faturas_exportacao_item_empresa_id_exportacao_id_ordem_key UNIQUE (empresa_id, exportacao_id, ordem);


--
-- Name: faturas_exportacao_item faturas_exportacao_item_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao_item
    ADD CONSTRAINT faturas_exportacao_item_pkey PRIMARY KEY (id);


--
-- Name: faturas_exportacao faturas_exportacao_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao
    ADD CONSTRAINT faturas_exportacao_pkey PRIMARY KEY (id);


--
-- Name: faturas_fatura faturas_fatura_empresa_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_fatura
    ADD CONSTRAINT faturas_fatura_empresa_id_id_key UNIQUE (empresa_id, id);


--
-- Name: faturas_fatura faturas_fatura_empresa_id_importacao_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_fatura
    ADD CONSTRAINT faturas_fatura_empresa_id_importacao_id_id_key UNIQUE (empresa_id, importacao_id, id);


--
-- Name: faturas_fatura faturas_fatura_empresa_id_importacao_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_fatura
    ADD CONSTRAINT faturas_fatura_empresa_id_importacao_id_key UNIQUE (empresa_id, importacao_id);


--
-- Name: faturas_fatura faturas_fatura_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_fatura
    ADD CONSTRAINT faturas_fatura_pkey PRIMARY KEY (id);


--
-- Name: faturas_importacao faturas_importacao_empresa_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_importacao
    ADD CONSTRAINT faturas_importacao_empresa_id_id_key UNIQUE (empresa_id, id);


--
-- Name: faturas_importacao faturas_importacao_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_importacao
    ADD CONSTRAINT faturas_importacao_pkey PRIMARY KEY (id);


--
-- Name: faturas_iva faturas_iva_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_iva
    ADD CONSTRAINT faturas_iva_pkey PRIMARY KEY (id);


--
-- Name: faturas_membro_auditoria faturas_membro_auditoria_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_membro_auditoria
    ADD CONSTRAINT faturas_membro_auditoria_pkey PRIMARY KEY (id);


--
-- Name: faturas_membro faturas_membro_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_membro
    ADD CONSTRAINT faturas_membro_pkey PRIMARY KEY (id);


--
-- Name: hours_business_entry hours_business_entry_company_id_project_id_author_id_work_d_key; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.hours_business_entry
    ADD CONSTRAINT hours_business_entry_company_id_project_id_author_id_work_d_key UNIQUE (company_id, project_id, author_id, work_day, started, finished);


--
-- Name: hours_business_entry hours_business_entry_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.hours_business_entry
    ADD CONSTRAINT hours_business_entry_pkey PRIMARY KEY (id);


--
-- Name: hours_business_project hours_business_project_company_id_id_key; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.hours_business_project
    ADD CONSTRAINT hours_business_project_company_id_id_key UNIQUE (company_id, id);


--
-- Name: hours_business_project hours_business_project_company_id_name_key; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.hours_business_project
    ADD CONSTRAINT hours_business_project_company_id_name_key UNIQUE (company_id, name);


--
-- Name: hours_business_project hours_business_project_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.hours_business_project
    ADD CONSTRAINT hours_business_project_pkey PRIMARY KEY (id);


--
-- Name: hours_commercial hours_commercial_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.hours_commercial
    ADD CONSTRAINT hours_commercial_pkey PRIMARY KEY (owner_name);


--
-- Name: jogos_tv jogos_tv_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.jogos_tv
    ADD CONSTRAINT jogos_tv_pkey PRIMARY KEY (id);


--
-- Name: legacy_plan_read legacy_plan_read_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_plan_read
    ADD CONSTRAINT legacy_plan_read_pkey PRIMARY KEY (plan_id, reader_id, reader_kind);


--
-- Name: legacy_training_applied_operation legacy_training_applied_operation_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_training_applied_operation
    ADD CONSTRAINT legacy_training_applied_operation_pkey PRIMARY KEY (fingerprint);


--
-- Name: legacy_training_delegation_audit legacy_training_delegation_audit_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_training_delegation_audit
    ADD CONSTRAINT legacy_training_delegation_audit_pkey PRIMARY KEY (id);


--
-- Name: legacy_training_delegation legacy_training_delegation_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_training_delegation
    ADD CONSTRAINT legacy_training_delegation_pkey PRIMARY KEY (id);


--
-- Name: legacy_training_delegation legacy_training_delegation_professional_id_practitioner_id__key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_training_delegation
    ADD CONSTRAINT legacy_training_delegation_professional_id_practitioner_id__key UNIQUE (professional_id, practitioner_id, operation);


--
-- Name: legacy_training_purchase_replay legacy_training_purchase_replay_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_training_purchase_replay
    ADD CONSTRAINT legacy_training_purchase_replay_pkey PRIMARY KEY (request_key);


--
-- Name: legacy_training_write_guard legacy_training_write_guard_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_training_write_guard
    ADD CONSTRAINT legacy_training_write_guard_pkey PRIMARY KEY (member_number);


--
-- Name: nutrition_clearance nutrition_clearance_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.nutrition_clearance
    ADD CONSTRAINT nutrition_clearance_pkey PRIMARY KEY (professional);


--
-- Name: nutrition_revision nutrition_revision_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.nutrition_revision
    ADD CONSTRAINT nutrition_revision_pkey PRIMARY KEY (id);


--
-- Name: nutrition_revision nutrition_revision_plan_id_version_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.nutrition_revision
    ADD CONSTRAINT nutrition_revision_plan_id_version_key UNIQUE (plan_id, version);


--
-- Name: pathologies pathologies_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.pathologies
    ADD CONSTRAINT pathologies_pkey PRIMARY KEY (id);


--
-- Name: plano_dados plano_dados_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.plano_dados
    ADD CONSTRAINT plano_dados_pkey PRIMARY KEY (link);


--
-- Name: plano_pagamento plano_pagamento_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.plano_pagamento
    ADD CONSTRAINT plano_pagamento_pkey PRIMARY KEY (id);


--
-- Name: planos planos_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.planos
    ADD CONSTRAINT planos_pkey PRIMARY KEY (id);


--
-- Name: precopt precopt_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.precopt
    ADD CONSTRAINT precopt_pkey PRIMARY KEY (id);


--
-- Name: registo_historico registo_historico_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.registo_historico
    ADD CONSTRAINT registo_historico_pkey PRIMARY KEY (public_id);


--
-- Name: registo_treino registo_treino_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.registo_treino
    ADD CONSTRAINT registo_treino_pkey PRIMARY KEY (id);


--
-- Name: registos_horas registos_horas_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.registos_horas
    ADD CONSTRAINT registos_horas_pkey PRIMARY KEY (id);


--
-- Name: training_access_notice training_access_notice_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.training_access_notice
    ADD CONSTRAINT training_access_notice_pkey PRIMARY KEY (plan_id, valid_until, days_before);


--
-- Name: training_ai_daily_quota training_ai_daily_quota_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.training_ai_daily_quota
    ADD CONSTRAINT training_ai_daily_quota_pkey PRIMARY KEY (quota_day, quota_scope);


--
-- Name: training_catalog_event training_catalog_event_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.training_catalog_event
    ADD CONSTRAINT training_catalog_event_pkey PRIMARY KEY (id);


--
-- Name: training_guide_progress training_guide_progress_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.training_guide_progress
    ADD CONSTRAINT training_guide_progress_pkey PRIMARY KEY (username, exercise_id);


--
-- Name: training_prescription_assignment training_prescription_assignment_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.training_prescription_assignment
    ADD CONSTRAINT training_prescription_assignment_pkey PRIMARY KEY (specialist_id, practitioner_id, granted_at);


--
-- Name: training_session_observation training_session_observation_pkey; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.training_session_observation
    ADD CONSTRAINT training_session_observation_pkey PRIMARY KEY (id);


--
-- Name: training_workout_session training_workout_session_pkey; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.training_workout_session
    ADD CONSTRAINT training_workout_session_pkey PRIMARY KEY (username, plan_id, plan_day);


--
-- Name: exercise_history uk1fdnjmglatitm1pygf3hxdl0o; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.exercise_history
    ADD CONSTRAINT uk1fdnjmglatitm1pygf3hxdl0o UNIQUE (public_id);


--
-- Name: registos_horas uk_cqw8np2h7rop964jyteuhbuiy; Type: CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.registos_horas
    ADD CONSTRAINT uk_cqw8np2h7rop964jyteuhbuiy UNIQUE (public_id);


--
-- Name: exercises ukc514au7a6fgk8ahyfws1y84jm; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercises
    ADD CONSTRAINT ukc514au7a6fgk8ahyfws1y84jm UNIQUE (name);


--
-- Name: faturas_fatura uq_faturas_identidade; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_fatura
    ADD CONSTRAINT uq_faturas_identidade UNIQUE (empresa_id, pais_emitente, nif_emitente, tipo, numero_normalizado);


--
-- Name: faturas_membro uq_faturas_membro_empresa_utilizador; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_membro
    ADD CONSTRAINT uq_faturas_membro_empresa_utilizador UNIQUE (empresa_id, user_public_id);


--
-- Name: training_session_observation uq_training_observation_key; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.training_session_observation
    ADD CONSTRAINT uq_training_observation_key UNIQUE (subject, plan_id, session_key);


--
-- Name: training_session_observation uq_training_observation_occurrence; Type: CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.training_session_observation
    ADD CONSTRAINT uq_training_observation_occurrence UNIQUE (subject, plan_id, day, performed_at);


--
-- Name: jwt_token_users jwt_token_users_pkey; Type: CONSTRAINT; Schema: security; Owner: pa_horas_ddl
--

ALTER TABLE ONLY security.jwt_token_users
    ADD CONSTRAINT jwt_token_users_pkey PRIMARY KEY (id);


--
-- Name: password_reset_tokens password_reset_tokens_pkey; Type: CONSTRAINT; Schema: security; Owner: user_postgres
--

ALTER TABLE ONLY security.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_pkey PRIMARY KEY (id);


--
-- Name: password_reset_tokens ukajre85ybxavf1tt4omkrs5p6g; Type: CONSTRAINT; Schema: security; Owner: user_postgres
--

ALTER TABLE ONLY security.password_reset_tokens
    ADD CONSTRAINT ukajre85ybxavf1tt4omkrs5p6g UNIQUE (token_hash);


--
-- Name: jwt_token_users ukfmwud2aq14q53q8eg9b8ey7wd; Type: CONSTRAINT; Schema: security; Owner: pa_horas_ddl
--

ALTER TABLE ONLY security.jwt_token_users
    ADD CONSTRAINT ukfmwud2aq14q53q8eg9b8ey7wd UNIQUE (public_id);


--
-- Name: idx_vault_owner; Type: INDEX; Schema: auth; Owner: user_postgres
--

CREATE INDEX idx_vault_owner ON auth.password_vault USING btree (owner_username);


--
-- Name: dashboard_subscriptions_company; Type: INDEX; Schema: billing; Owner: pa_horas_ddl
--

CREATE INDEX dashboard_subscriptions_company ON billing.dashboard_subscriptions USING btree (company_id) WHERE (company_id IS NOT NULL);


--
-- Name: dashboard_subscriptions_scope_order; Type: INDEX; Schema: billing; Owner: pa_horas_ddl
--

CREATE INDEX dashboard_subscriptions_scope_order ON billing.dashboard_subscriptions USING btree (scope_key, seq DESC);


--
-- Name: dashboard_subscriptions_suite; Type: INDEX; Schema: billing; Owner: pa_horas_ddl
--

CREATE INDEX dashboard_subscriptions_suite ON billing.dashboard_subscriptions USING btree (account_id, period_end) WHERE ((plan)::text = 'PROACT_SUITE'::text);


--
-- Name: dashboard_trials_suite_account; Type: INDEX; Schema: billing; Owner: pa_horas_ddl
--

CREATE INDEX dashboard_trials_suite_account ON billing.dashboard_trials USING btree (account_id) WHERE ((plan)::text = 'PROACT_SUITE'::text);


--
-- Name: idx_payment_stripe_invoice; Type: INDEX; Schema: billing; Owner: user_postgres
--

CREATE INDEX idx_payment_stripe_invoice ON billing.tb_payment_history USING btree (stripe_invoice_id);


--
-- Name: idx_payment_user_public_id; Type: INDEX; Schema: billing; Owner: user_postgres
--

CREATE INDEX idx_payment_user_public_id ON billing.tb_payment_history USING btree (user_public_id);


--
-- Name: idx_sub_stripe_customer; Type: INDEX; Schema: billing; Owner: user_postgres
--

CREATE INDEX idx_sub_stripe_customer ON billing.tb_subscriptions USING btree (stripe_customer_id);


--
-- Name: idx_sub_stripe_subscription; Type: INDEX; Schema: billing; Owner: user_postgres
--

CREATE INDEX idx_sub_stripe_subscription ON billing.tb_subscriptions USING btree (stripe_subscription_id);


--
-- Name: idx_sub_user_public_id; Type: INDEX; Schema: billing; Owner: user_postgres
--

CREATE INDEX idx_sub_user_public_id ON billing.tb_subscriptions USING btree (user_public_id);


--
-- Name: training_grant_plan; Type: INDEX; Schema: billing; Owner: user_postgres
--

CREATE INDEX training_grant_plan ON billing.training_grant USING btree (plan_id);


--
-- Name: flyway_schema_history_s_idx; Type: INDEX; Schema: proact_release; Owner: pa_horas_ddl
--

CREATE INDEX flyway_schema_history_s_idx ON proact_release.flyway_schema_history USING btree (success);


--
-- Name: flyway_schema_history_s_idx; Type: INDEX; Schema: public; Owner: user_postgres
--

CREATE INDEX flyway_schema_history_s_idx ON public.flyway_schema_history USING btree (success);


--
-- Name: idx_orcamentos_mensais_user_mes; Type: INDEX; Schema: public; Owner: user_postgres
--

CREATE INDEX idx_orcamentos_mensais_user_mes ON public.orcamentos_mensais USING btree (user_public_id, mes_referencia);


--
-- Name: body_measurement_series; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX body_measurement_series ON registos.body_measurement USING btree (practitioner, measured_on DESC);


--
-- Name: idx_planos_aluno_temp_id; Type: INDEX; Schema: registos; Owner: user_postgres
--

CREATE INDEX idx_planos_aluno_temp_id ON registos.planos USING btree (aluno_temp_id);


--
-- Name: ix_classification_proposal_exercise; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_classification_proposal_exercise ON registos.exercise_classification_proposal USING btree (exercise_id, id DESC);


--
-- Name: ix_exercise_catalog_change_history; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_exercise_catalog_change_history ON registos.exercise_catalog_change USING btree (exercise_id, id DESC);


--
-- Name: ix_exercise_video_review_latest; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_exercise_video_review_latest ON registos.exercise_video_review USING btree (exercise_id, reference_hash, id DESC);


--
-- Name: ix_faturas_aprovisionamento_utilizador; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_aprovisionamento_utilizador ON registos.faturas_aprovisionamento_auditoria USING btree (utilizador_id, id DESC);


--
-- Name: ix_faturas_auditoria_empresa_data; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_auditoria_empresa_data ON registos.faturas_membro_auditoria USING btree (empresa_id, ocorrido_em);


--
-- Name: ix_faturas_auditoria_importacao; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_auditoria_importacao ON registos.faturas_auditoria USING btree (empresa_id, importacao_id, ocorrida_em);


--
-- Name: ix_faturas_consulta_empresa_data; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_consulta_empresa_data ON registos.faturas_fatura USING btree (empresa_id, data_emissao, id);


--
-- Name: ix_faturas_documento_limpeza; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_documento_limpeza ON registos.faturas_documento USING btree (limpar_apos, id) WHERE (limpar_apos IS NOT NULL);


--
-- Name: ix_faturas_envio_auditoria_config; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_envio_auditoria_config ON registos.faturas_envio_auditoria USING btree (empresa_id, momento DESC);


--
-- Name: ix_faturas_envio_evento_prestador; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_envio_evento_prestador ON registos.faturas_envio_evento USING btree (prestador_id, momento);


--
-- Name: ix_faturas_envio_historico; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_envio_historico ON registos.faturas_envio USING btree (empresa_id, criado_em DESC);


--
-- Name: ix_faturas_envio_item_fatura; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_envio_item_fatura ON registos.faturas_envio_item USING btree (empresa_id, fatura_id);


--
-- Name: ix_faturas_envio_outbox_pendente; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_envio_outbox_pendente ON registos.faturas_envio_outbox USING btree (proxima_em, id) WHERE ((estado)::text = 'PENDENTE'::text);


--
-- Name: ix_faturas_envio_outbox_reserva; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_envio_outbox_reserva ON registos.faturas_envio_outbox USING btree (iniciado_em, id) WHERE ((estado)::text = 'A_ENVIAR'::text);


--
-- Name: ix_faturas_envio_preparacao; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_envio_preparacao ON registos.faturas_envio USING btree (criado_em, id) WHERE ((estado)::text = 'PREPARACAO'::text);


--
-- Name: ix_faturas_exportacao_empresa_data; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_exportacao_empresa_data ON registos.faturas_exportacao USING btree (empresa_id, criada_em DESC, id DESC);


--
-- Name: ix_faturas_exportacao_fila; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_exportacao_fila ON registos.faturas_exportacao USING btree (criada_em, id) WHERE ((estado)::text = ANY (ARRAY[('PENDENTE'::character varying)::text, ('A_PROCESSAR'::character varying)::text]));


--
-- Name: ix_faturas_importacao_empresa_data; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_importacao_empresa_data ON registos.faturas_importacao USING btree (empresa_id, criada_em DESC, id DESC);


--
-- Name: ix_faturas_iva_fatura; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_iva_fatura ON registos.faturas_iva USING btree (empresa_id, fatura_id);


--
-- Name: ix_faturas_membro_utilizador_ativo; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_faturas_membro_utilizador_ativo ON registos.faturas_membro USING btree (user_public_id, empresa_id) WHERE ativo;


--
-- Name: ix_training_observation_plan_time; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_training_observation_plan_time ON registos.training_session_observation USING btree (subject, plan_id, performed_at DESC, id DESC);


--
-- Name: ix_training_observation_subject_time; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX ix_training_observation_subject_time ON registos.training_session_observation USING btree (subject, performed_at DESC, id DESC);


--
-- Name: training_catalog_event_scope; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX training_catalog_event_scope ON registos.training_catalog_event USING btree (environment, id DESC);


--
-- Name: training_catalog_event_subject; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE INDEX training_catalog_event_subject ON registos.training_catalog_event USING btree (environment, subject);


--
-- Name: training_prescription_active; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE UNIQUE INDEX training_prescription_active ON registos.training_prescription_assignment USING btree (specialist_id, practitioner_id) WHERE (revoked_at IS NULL);


--
-- Name: uq_faturas_atcud; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE UNIQUE INDEX uq_faturas_atcud ON registos.faturas_fatura USING btree (empresa_id, pais_emitente, nif_emitente, atcud) WHERE (atcud IS NOT NULL);


--
-- Name: uq_faturas_documento_ordem_atual; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE UNIQUE INDEX uq_faturas_documento_ordem_atual ON registos.faturas_documento USING btree (empresa_id, importacao_id, ordem) WHERE (retirado_em IS NULL);


--
-- Name: uq_faturas_documento_sha256; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE UNIQUE INDEX uq_faturas_documento_sha256 ON registos.faturas_documento USING btree (empresa_id, sha256) WHERE definitivo;


--
-- Name: ux_faturas_destinatario_principal; Type: INDEX; Schema: registos; Owner: pa_horas_ddl
--

CREATE UNIQUE INDEX ux_faturas_destinatario_principal ON registos.faturas_envio_destinatario USING btree (empresa_id) WHERE (ativo AND principal);


--
-- Name: jwt_token_users_active_digest_idx; Type: INDEX; Schema: security; Owner: pa_horas_ddl
--

CREATE INDEX jwt_token_users_active_digest_idx ON security.jwt_token_users USING btree (token_digest) WHERE (NOT revoked);


--
-- Name: registo_historico trg_after_insert_registo_historico; Type: TRIGGER; Schema: registos; Owner: user_postgres
--

CREATE TRIGGER trg_after_insert_registo_historico AFTER INSERT ON registos.registo_historico FOR EACH ROW EXECUTE FUNCTION registos.update_audit_history_flag();


--
-- Name: jwt_token_users jwt_token_digest_write; Type: TRIGGER; Schema: security; Owner: pa_horas_ddl
--

CREATE TRIGGER jwt_token_digest_write BEFORE INSERT OR UPDATE OF token, token_digest ON security.jwt_token_users FOR EACH ROW EXECUTE FUNCTION security.set_jwt_token_digest();


--
-- Name: user_allowed_modules fk9p6n23m8f24fw2agesal72w5i; Type: FK CONSTRAINT; Schema: auth; Owner: user_postgres
--

ALTER TABLE ONLY auth.user_allowed_modules
    ADD CONSTRAINT fk9p6n23m8f24fw2agesal72w5i FOREIGN KEY (user_id) REFERENCES auth.tb_users(id);


--
-- Name: tb_projetos fkhl0mb6fl8ci41j7kc14xrxvv3; Type: FK CONSTRAINT; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE ONLY auth.tb_projetos
    ADD CONSTRAINT fkhl0mb6fl8ci41j7kc14xrxvv3 FOREIGN KEY (username) REFERENCES auth.tb_users(username);


--
-- Name: tb_projetos fkssghj14q66w8ubi8d7mf6r151; Type: FK CONSTRAINT; Schema: auth; Owner: pa_horas_ddl
--

ALTER TABLE ONLY auth.tb_projetos
    ADD CONSTRAINT fkssghj14q66w8ubi8d7mf6r151 FOREIGN KEY (users_id) REFERENCES auth.tb_users(id);


--
-- Name: dashboard_subscriptions dashboard_subscriptions_company_id_fkey; Type: FK CONSTRAINT; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE ONLY billing.dashboard_subscriptions
    ADD CONSTRAINT dashboard_subscriptions_company_id_fkey FOREIGN KEY (company_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: dashboard_trials dashboard_trials_company_id_fkey; Type: FK CONSTRAINT; Schema: billing; Owner: pa_horas_ddl
--

ALTER TABLE ONLY billing.dashboard_trials
    ADD CONSTRAINT dashboard_trials_company_id_fkey FOREIGN KEY (company_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: tb_payment_history fkmyajps5avt5jsmk9dmlhw4w3; Type: FK CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.tb_payment_history
    ADD CONSTRAINT fkmyajps5avt5jsmk9dmlhw4w3 FOREIGN KEY (subscription_id) REFERENCES billing.tb_subscriptions(id);


--
-- Name: training_grant training_grant_payment_id_fkey; Type: FK CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.training_grant
    ADD CONSTRAINT training_grant_payment_id_fkey FOREIGN KEY (payment_id) REFERENCES billing.tb_payment_history(id);


--
-- Name: training_grant training_grant_subscription_id_fkey; Type: FK CONSTRAINT; Schema: billing; Owner: user_postgres
--

ALTER TABLE ONLY billing.training_grant
    ADD CONSTRAINT training_grant_subscription_id_fkey FOREIGN KEY (subscription_id) REFERENCES billing.tb_subscriptions(id);


--
-- Name: exercise_catalog_metadata exercise_catalog_metadata_exercise_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_catalog_metadata
    ADD CONSTRAINT exercise_catalog_metadata_exercise_id_fkey FOREIGN KEY (exercise_id) REFERENCES registos.exercises(id) ON DELETE CASCADE;


--
-- Name: exercise_catalog_relation exercise_catalog_relation_exercise_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_catalog_relation
    ADD CONSTRAINT exercise_catalog_relation_exercise_id_fkey FOREIGN KEY (exercise_id) REFERENCES registos.exercise_catalog_metadata(exercise_id) ON DELETE CASCADE;


--
-- Name: exercise_catalog_relation exercise_catalog_relation_target_exercise_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_catalog_relation
    ADD CONSTRAINT exercise_catalog_relation_target_exercise_id_fkey FOREIGN KEY (target_exercise_id) REFERENCES registos.exercises(id) ON DELETE CASCADE;


--
-- Name: exercise_classification_proposal exercise_classification_proposal_exercise_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_classification_proposal
    ADD CONSTRAINT exercise_classification_proposal_exercise_id_fkey FOREIGN KEY (exercise_id) REFERENCES registos.exercises(id) ON DELETE CASCADE;


--
-- Name: exercise_video_review exercise_video_review_exercise_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.exercise_video_review
    ADD CONSTRAINT exercise_video_review_exercise_id_fkey FOREIGN KEY (exercise_id) REFERENCES registos.exercises(id) ON DELETE CASCADE;


--
-- Name: faturas_auditoria faturas_auditoria_empresa_id_autor_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_auditoria
    ADD CONSTRAINT faturas_auditoria_empresa_id_autor_fkey FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_auditoria faturas_auditoria_empresa_id_importacao_id_documento_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_auditoria
    ADD CONSTRAINT faturas_auditoria_empresa_id_importacao_id_documento_id_fkey FOREIGN KEY (empresa_id, importacao_id, documento_id) REFERENCES registos.faturas_documento(empresa_id, importacao_id, id);


--
-- Name: faturas_auditoria faturas_auditoria_empresa_id_importacao_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_auditoria
    ADD CONSTRAINT faturas_auditoria_empresa_id_importacao_id_fkey FOREIGN KEY (empresa_id, importacao_id) REFERENCES registos.faturas_importacao(empresa_id, id);


--
-- Name: faturas_documento faturas_documento_empresa_id_importacao_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_documento
    ADD CONSTRAINT faturas_documento_empresa_id_importacao_id_fkey FOREIGN KEY (empresa_id, importacao_id) REFERENCES registos.faturas_importacao(empresa_id, id);


--
-- Name: faturas_envio_auditoria faturas_envio_auditoria_empresa_id_autor_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_auditoria
    ADD CONSTRAINT faturas_envio_auditoria_empresa_id_autor_fkey FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_envio_auditoria faturas_envio_auditoria_empresa_id_destinatario_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_auditoria
    ADD CONSTRAINT faturas_envio_auditoria_empresa_id_destinatario_id_fkey FOREIGN KEY (empresa_id, destinatario_id) REFERENCES registos.faturas_envio_destinatario(empresa_id, id);


--
-- Name: faturas_envio_auditoria faturas_envio_auditoria_empresa_id_envio_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_auditoria
    ADD CONSTRAINT faturas_envio_auditoria_empresa_id_envio_id_fkey FOREIGN KEY (empresa_id, envio_id) REFERENCES registos.faturas_envio(empresa_id, id);


--
-- Name: faturas_envio_auditoria faturas_envio_auditoria_empresa_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_auditoria
    ADD CONSTRAINT faturas_envio_auditoria_empresa_id_fkey FOREIGN KEY (empresa_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: faturas_envio_config faturas_envio_config_empresa_id_autor_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_config
    ADD CONSTRAINT faturas_envio_config_empresa_id_autor_fkey FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_envio_config faturas_envio_config_empresa_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_config
    ADD CONSTRAINT faturas_envio_config_empresa_id_fkey FOREIGN KEY (empresa_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: faturas_envio_convite faturas_envio_convite_empresa_id_destinatario_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_convite
    ADD CONSTRAINT faturas_envio_convite_empresa_id_destinatario_id_fkey FOREIGN KEY (empresa_id, destinatario_id) REFERENCES registos.faturas_envio_destinatario(empresa_id, id);


--
-- Name: faturas_envio_convite faturas_envio_convite_empresa_id_envio_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_convite
    ADD CONSTRAINT faturas_envio_convite_empresa_id_envio_id_fkey FOREIGN KEY (empresa_id, envio_id) REFERENCES registos.faturas_envio(empresa_id, id);


--
-- Name: faturas_envio_destinatario faturas_envio_destinatario_empresa_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_destinatario
    ADD CONSTRAINT faturas_envio_destinatario_empresa_id_fkey FOREIGN KEY (empresa_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: faturas_envio faturas_envio_empresa_id_autor_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio
    ADD CONSTRAINT faturas_envio_empresa_id_autor_fkey FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_envio faturas_envio_empresa_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio
    ADD CONSTRAINT faturas_envio_empresa_id_fkey FOREIGN KEY (empresa_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: faturas_envio faturas_envio_empresa_id_reenvio_de_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio
    ADD CONSTRAINT faturas_envio_empresa_id_reenvio_de_fkey FOREIGN KEY (empresa_id, reenvio_de) REFERENCES registos.faturas_envio(empresa_id, id);


--
-- Name: faturas_envio_item faturas_envio_item_empresa_id_envio_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_item
    ADD CONSTRAINT faturas_envio_item_empresa_id_envio_id_fkey FOREIGN KEY (empresa_id, envio_id) REFERENCES registos.faturas_envio(empresa_id, id);


--
-- Name: faturas_envio_item faturas_envio_item_empresa_id_fatura_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_item
    ADD CONSTRAINT faturas_envio_item_empresa_id_fatura_id_fkey FOREIGN KEY (empresa_id, fatura_id) REFERENCES registos.faturas_fatura(empresa_id, id);


--
-- Name: faturas_envio_outbox faturas_envio_outbox_empresa_id_convite_id_destinatario_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_outbox
    ADD CONSTRAINT faturas_envio_outbox_empresa_id_convite_id_destinatario_id_fkey FOREIGN KEY (empresa_id, convite_id, destinatario_id) REFERENCES registos.faturas_envio_convite(empresa_id, id, destinatario_id);


--
-- Name: faturas_envio_outbox faturas_envio_outbox_empresa_id_destinatario_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_outbox
    ADD CONSTRAINT faturas_envio_outbox_empresa_id_destinatario_id_fkey FOREIGN KEY (empresa_id, destinatario_id) REFERENCES registos.faturas_envio_destinatario(empresa_id, id);


--
-- Name: faturas_exportacao faturas_exportacao_empresa_id_autor_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao
    ADD CONSTRAINT faturas_exportacao_empresa_id_autor_fkey FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_exportacao faturas_exportacao_empresa_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao
    ADD CONSTRAINT faturas_exportacao_empresa_id_fkey FOREIGN KEY (empresa_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: faturas_exportacao_item faturas_exportacao_item_empresa_id_exportacao_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao_item
    ADD CONSTRAINT faturas_exportacao_item_empresa_id_exportacao_id_fkey FOREIGN KEY (empresa_id, exportacao_id) REFERENCES registos.faturas_exportacao(empresa_id, id);


--
-- Name: faturas_exportacao_item faturas_exportacao_item_empresa_id_fatura_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_exportacao_item
    ADD CONSTRAINT faturas_exportacao_item_empresa_id_fatura_id_fkey FOREIGN KEY (empresa_id, fatura_id) REFERENCES registos.faturas_fatura(empresa_id, id);


--
-- Name: faturas_fatura faturas_fatura_empresa_id_autor_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_fatura
    ADD CONSTRAINT faturas_fatura_empresa_id_autor_fkey FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_fatura faturas_fatura_empresa_id_importacao_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_fatura
    ADD CONSTRAINT faturas_fatura_empresa_id_importacao_id_fkey FOREIGN KEY (empresa_id, importacao_id) REFERENCES registos.faturas_importacao(empresa_id, id);


--
-- Name: faturas_importacao faturas_importacao_empresa_id_autor_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_importacao
    ADD CONSTRAINT faturas_importacao_empresa_id_autor_fkey FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_importacao faturas_importacao_empresa_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_importacao
    ADD CONSTRAINT faturas_importacao_empresa_id_fkey FOREIGN KEY (empresa_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: faturas_iva faturas_iva_empresa_id_fatura_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_iva
    ADD CONSTRAINT faturas_iva_empresa_id_fatura_id_fkey FOREIGN KEY (empresa_id, fatura_id) REFERENCES registos.faturas_fatura(empresa_id, id);


--
-- Name: faturas_membro faturas_membro_empresa_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_membro
    ADD CONSTRAINT faturas_membro_empresa_id_fkey FOREIGN KEY (empresa_id) REFERENCES registos.faturas_empresa(id);


--
-- Name: faturas_membro_auditoria fk_faturas_auditoria_autor; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_membro_auditoria
    ADD CONSTRAINT fk_faturas_auditoria_autor FOREIGN KEY (empresa_id, autor_user_public_id) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_membro_auditoria fk_faturas_auditoria_membro; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_membro_auditoria
    ADD CONSTRAINT fk_faturas_auditoria_membro FOREIGN KEY (empresa_id, membro_user_public_id) REFERENCES registos.faturas_membro(empresa_id, user_public_id);


--
-- Name: faturas_envio_convite fk_faturas_desafio; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_convite
    ADD CONSTRAINT fk_faturas_desafio FOREIGN KEY (empresa_id, desafio_id, destinatario_id) REFERENCES registos.faturas_envio_outbox(empresa_id, id, destinatario_id);


--
-- Name: faturas_envio_convite fk_faturas_entrega; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_convite
    ADD CONSTRAINT fk_faturas_entrega FOREIGN KEY (empresa_id, entrega_id, destinatario_id) REFERENCES registos.faturas_envio_outbox(empresa_id, id, destinatario_id);


--
-- Name: faturas_importacao fk_faturas_importacao_resultado; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_importacao
    ADD CONSTRAINT fk_faturas_importacao_resultado FOREIGN KEY (empresa_id, id, fatura_id) REFERENCES registos.faturas_fatura(empresa_id, importacao_id, id);


--
-- Name: faturas_envio_destinatario fk_faturas_verificacao; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.faturas_envio_destinatario
    ADD CONSTRAINT fk_faturas_verificacao FOREIGN KEY (empresa_id, verificacao_id, id) REFERENCES registos.faturas_envio_outbox(empresa_id, id, destinatario_id);


--
-- Name: registo_treino fkkbq4hs4jisnq6n4consqtpdsy; Type: FK CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.registo_treino
    ADD CONSTRAINT fkkbq4hs4jisnq6n4consqtpdsy FOREIGN KEY (plano_pagamento_id) REFERENCES registos.plano_pagamento(id);


--
-- Name: hours_business_entry hours_business_entry_company_id_project_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: user_postgres
--

ALTER TABLE ONLY registos.hours_business_entry
    ADD CONSTRAINT hours_business_entry_company_id_project_id_fkey FOREIGN KEY (company_id, project_id) REFERENCES registos.hours_business_project(company_id, id);


--
-- Name: legacy_plan_read legacy_plan_read_plan_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.legacy_plan_read
    ADD CONSTRAINT legacy_plan_read_plan_id_fkey FOREIGN KEY (plan_id) REFERENCES registos.planos(id);


--
-- Name: nutrition_revision nutrition_revision_plan_id_fkey; Type: FK CONSTRAINT; Schema: registos; Owner: pa_horas_ddl
--

ALTER TABLE ONLY registos.nutrition_revision
    ADD CONSTRAINT nutrition_revision_plan_id_fkey FOREIGN KEY (plan_id) REFERENCES registos.planos(id);


--
-- Name: password_reset_tokens fk3y8vjdh227167n8321ygs4m5i; Type: FK CONSTRAINT; Schema: security; Owner: user_postgres
--

ALTER TABLE ONLY security.password_reset_tokens
    ADD CONSTRAINT fk3y8vjdh227167n8321ygs4m5i FOREIGN KEY (users_id) REFERENCES auth.tb_users(id) ON DELETE CASCADE;


--
-- Name: jwt_token_users fkq4k3hmodhirfrre3v10vx6xgo; Type: FK CONSTRAINT; Schema: security; Owner: pa_horas_ddl
--

ALTER TABLE ONLY security.jwt_token_users
    ADD CONSTRAINT fkq4k3hmodhirfrre3v10vx6xgo FOREIGN KEY (users_id) REFERENCES auth.tb_users(id);


--
-- Name: SCHEMA auditoria; Type: ACL; Schema: -; Owner: user_postgres
--

GRANT USAGE ON SCHEMA auditoria TO pa_backup_pg;
GRANT USAGE ON SCHEMA auditoria TO pa_horas_email;


--
-- Name: SCHEMA auth; Type: ACL; Schema: -; Owner: user_postgres
--

GRANT USAGE ON SCHEMA auth TO pa_backup_pg;
GRANT USAGE ON SCHEMA auth TO pa_horas_auth;
GRANT USAGE ON SCHEMA auth TO pa_horas_backend;
GRANT USAGE ON SCHEMA auth TO pa_horas_ddl;
GRANT USAGE ON SCHEMA auth TO pa_horas_identity;


--
-- Name: SCHEMA billing; Type: ACL; Schema: -; Owner: user_postgres
--

GRANT USAGE ON SCHEMA billing TO pa_backup_pg;
GRANT USAGE ON SCHEMA billing TO pa_horas_billing;
GRANT USAGE ON SCHEMA billing TO pa_horas_ddl;
GRANT USAGE ON SCHEMA billing TO pa_horas_backend;


--
-- Name: SCHEMA proact_release; Type: ACL; Schema: -; Owner: pa_horas_ddl
--

GRANT USAGE ON SCHEMA proact_release TO pa_backup_pg;


--
-- Name: SCHEMA public; Type: ACL; Schema: -; Owner: pg_database_owner
--

GRANT USAGE ON SCHEMA public TO pa_backup_pg;
GRANT USAGE ON SCHEMA public TO pa_horas_backend;
GRANT USAGE ON SCHEMA public TO pa_horas_ddl;


--
-- Name: SCHEMA registos; Type: ACL; Schema: -; Owner: user_postgres
--

GRANT USAGE ON SCHEMA registos TO pa_backup_pg;
GRANT USAGE ON SCHEMA registos TO pa_backup_planos;
GRANT USAGE ON SCHEMA registos TO pa_horas_backend;
GRANT USAGE ON SCHEMA registos TO pa_horas_ddl;
GRANT USAGE ON SCHEMA registos TO pa_horas_identity;
GRANT USAGE ON SCHEMA registos TO pa_horas_billing;


--
-- Name: SCHEMA security; Type: ACL; Schema: -; Owner: user_postgres
--

GRANT USAGE ON SCHEMA security TO pa_backup_pg;
GRANT USAGE ON SCHEMA security TO pa_horas_auth;
GRANT USAGE ON SCHEMA security TO pa_horas_ddl;
GRANT USAGE ON SCHEMA security TO pa_horas_identity;


--
-- Name: FUNCTION lookup_training_session(request_digest text); Type: ACL; Schema: registos; Owner: pa_horas_identity
--

REVOKE ALL ON FUNCTION registos.lookup_training_session(request_digest text) FROM PUBLIC;
GRANT ALL ON FUNCTION registos.lookup_training_session(request_digest text) TO pa_horas_backend;


--
-- Name: FUNCTION read_own_profile(account uuid, request_digest text); Type: ACL; Schema: registos; Owner: pa_horas_identity
--

REVOKE ALL ON FUNCTION registos.read_own_profile(account uuid, request_digest text) FROM PUBLIC;
GRANT ALL ON FUNCTION registos.read_own_profile(account uuid, request_digest text) TO pa_horas_backend;


--
-- Name: FUNCTION set_jwt_token_digest(); Type: ACL; Schema: security; Owner: pa_horas_ddl
--

REVOKE ALL ON FUNCTION security.set_jwt_token_digest() FROM PUBLIC;


--
-- Name: TABLE tb_emails; Type: ACL; Schema: auditoria; Owner: user_postgres
--

GRANT SELECT ON TABLE auditoria.tb_emails TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE auditoria.tb_emails TO pa_horas_email;


--
-- Name: SEQUENCE tb_emails_id_seq; Type: ACL; Schema: auditoria; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE auditoria.tb_emails_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE auditoria.tb_emails_id_seq TO pa_horas_email;


--
-- Name: TABLE password_vault; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT ON TABLE auth.password_vault TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE auth.password_vault TO pa_horas_auth;


--
-- Name: SEQUENCE password_vault_id_seq; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE auth.password_vault_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE auth.password_vault_id_seq TO pa_horas_auth;


--
-- Name: TABLE tb_projetos; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE auth.tb_projetos TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE auth.tb_projetos TO pa_horas_auth;


--
-- Name: COLUMN tb_projetos.project_name; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT(project_name) ON TABLE auth.tb_projetos TO pa_horas_identity;


--
-- Name: COLUMN tb_projetos.required_hours; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT(required_hours) ON TABLE auth.tb_projetos TO pa_horas_identity;


--
-- Name: COLUMN tb_projetos.username; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT(username) ON TABLE auth.tb_projetos TO pa_horas_identity;


--
-- Name: COLUMN tb_projetos.users_id; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT(users_id) ON TABLE auth.tb_projetos TO pa_horas_identity;


--
-- Name: SEQUENCE tb_projetos_id_seq; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT ON SEQUENCE auth.tb_projetos_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE auth.tb_projetos_id_seq TO pa_horas_auth;


--
-- Name: TABLE tb_users; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT ON TABLE auth.tb_users TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE auth.tb_users TO pa_horas_auth;


--
-- Name: COLUMN tb_users.id; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(id) ON TABLE auth.tb_users TO pa_horas_backend;
GRANT SELECT(id),REFERENCES(id) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(id) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.email; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(email) ON TABLE auth.tb_users TO pa_horas_backend;
GRANT SELECT(email) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(email) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.profile_picture_url; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(profile_picture_url) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(profile_picture_url) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.public_id; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(public_id) ON TABLE auth.tb_users TO pa_horas_backend;
GRANT SELECT(public_id) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(public_id) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.role; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(role) ON TABLE auth.tb_users TO pa_horas_backend;
GRANT SELECT(role) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(role) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.username; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(username) ON TABLE auth.tb_users TO pa_horas_backend;
GRANT SELECT(username) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(username) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.enabled; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(enabled) ON TABLE auth.tb_users TO pa_horas_backend;
GRANT SELECT(enabled) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(enabled) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.telegram_chat_id; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(telegram_chat_id) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(telegram_chat_id) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.mfa_enabled; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(mfa_enabled) ON TABLE auth.tb_users TO pa_horas_ddl;
GRANT SELECT(mfa_enabled) ON TABLE auth.tb_users TO pa_horas_identity;


--
-- Name: COLUMN tb_users.numero_socio; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT(numero_socio) ON TABLE auth.tb_users TO pa_horas_backend;


--
-- Name: SEQUENCE tb_users_id_seq; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE auth.tb_users_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE auth.tb_users_id_seq TO pa_horas_auth;


--
-- Name: TABLE user_allowed_modules; Type: ACL; Schema: auth; Owner: user_postgres
--

GRANT SELECT ON TABLE auth.user_allowed_modules TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE ON TABLE auth.user_allowed_modules TO pa_horas_auth;


--
-- Name: TABLE user_profile_images; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE auth.user_profile_images TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE auth.user_profile_images TO pa_horas_auth;


--
-- Name: SEQUENCE user_profile_images_id_seq; Type: ACL; Schema: auth; Owner: pa_horas_ddl
--

GRANT SELECT ON SEQUENCE auth.user_profile_images_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE auth.user_profile_images_id_seq TO pa_horas_auth;


--
-- Name: TABLE dashboard_subscriptions; Type: ACL; Schema: billing; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE billing.dashboard_subscriptions TO pa_horas_billing;


--
-- Name: SEQUENCE dashboard_subscriptions_seq_seq; Type: ACL; Schema: billing; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE billing.dashboard_subscriptions_seq_seq TO pa_horas_billing;


--
-- Name: TABLE dashboard_trial_accounts; Type: ACL; Schema: billing; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE billing.dashboard_trial_accounts TO pa_horas_billing;


--
-- Name: TABLE dashboard_trials; Type: ACL; Schema: billing; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE billing.dashboard_trials TO pa_horas_billing;


--
-- Name: COLUMN stripe_webhook_receipt.event_id; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT(event_id),INSERT(event_id) ON TABLE billing.stripe_webhook_receipt TO pa_horas_billing;


--
-- Name: TABLE tb_payment_history; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT ON TABLE billing.tb_payment_history TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE billing.tb_payment_history TO pa_horas_billing;


--
-- Name: SEQUENCE tb_payment_history_id_seq; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE billing.tb_payment_history_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE billing.tb_payment_history_id_seq TO pa_horas_billing;


--
-- Name: TABLE tb_subscriptions; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT ON TABLE billing.tb_subscriptions TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE billing.tb_subscriptions TO pa_horas_billing;


--
-- Name: SEQUENCE tb_subscriptions_id_seq; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE billing.tb_subscriptions_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE billing.tb_subscriptions_id_seq TO pa_horas_billing;


--
-- Name: TABLE training_grant; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT,INSERT ON TABLE billing.training_grant TO pa_horas_billing;


--
-- Name: TABLE training_refund; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT,INSERT,UPDATE ON TABLE billing.training_refund TO pa_horas_billing;


--
-- Name: TABLE planos; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.planos TO pa_backup_pg;
GRANT SELECT ON TABLE registos.planos TO pa_backup_planos;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.planos TO pa_horas_backend;


--
-- Name: COLUMN planos.id; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT REFERENCES(id) ON TABLE registos.planos TO pa_horas_ddl;


--
-- Name: TABLE training_billing_subject; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.training_billing_subject TO pa_horas_billing;


--
-- Name: TABLE training_access; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT ON TABLE billing.training_access TO pa_horas_backend;


--
-- Name: TABLE training_event_cursor; Type: ACL; Schema: billing; Owner: user_postgres
--

GRANT SELECT,INSERT,UPDATE ON TABLE billing.training_event_cursor TO pa_horas_billing;


--
-- Name: TABLE flyway_schema_history; Type: ACL; Schema: proact_release; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE proact_release.flyway_schema_history TO pa_backup_pg;


--
-- Name: TABLE absences; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON TABLE public.absences TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE public.absences TO pa_horas_backend;


--
-- Name: SEQUENCE absences_id_seq; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE public.absences_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE public.absences_id_seq TO pa_horas_backend;


--
-- Name: TABLE app_expenses; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON TABLE public.app_expenses TO pa_backup_pg;


--
-- Name: SEQUENCE app_expenses_id_seq; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE public.app_expenses_id_seq TO pa_backup_pg;


--
-- Name: TABLE flyway_schema_history; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON TABLE public.flyway_schema_history TO pa_backup_pg;
GRANT SELECT ON TABLE public.flyway_schema_history TO pa_horas_ddl;


--
-- Name: TABLE jogos_tv; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON TABLE public.jogos_tv TO pa_backup_pg;


--
-- Name: SEQUENCE jogos_tv_id_seq; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE public.jogos_tv_id_seq TO pa_backup_pg;


--
-- Name: TABLE orcamentos_mensais; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON TABLE public.orcamentos_mensais TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE public.orcamentos_mensais TO pa_horas_backend;


--
-- Name: SEQUENCE orcamentos_mensais_id_seq; Type: ACL; Schema: public; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE public.orcamentos_mensais_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE public.orcamentos_mensais_id_seq TO pa_horas_backend;


--
-- Name: TABLE app_expenses; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.app_expenses TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.app_expenses TO pa_horas_backend;


--
-- Name: SEQUENCE app_expenses_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.app_expenses_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.app_expenses_id_seq TO pa_horas_backend;


--
-- Name: TABLE body_measurement; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.body_measurement TO pa_horas_backend;
GRANT SELECT ON TABLE registos.body_measurement TO pa_backup_pg;


--
-- Name: TABLE dashboard_billing_entitlements; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE registos.dashboard_billing_entitlements TO pa_horas_backend;


--
-- Name: TABLE faturas_membro; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_membro TO pa_horas_backend;


--
-- Name: TABLE dashboard_billing_members; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE registos.dashboard_billing_members TO pa_horas_billing;


--
-- Name: TABLE faturas_empresa; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_empresa TO pa_horas_backend;


--
-- Name: TABLE dashboard_trial_companies; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE registos.dashboard_trial_companies TO pa_horas_billing;


--
-- Name: TABLE eventos; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.eventos TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.eventos TO pa_horas_backend;


--
-- Name: TABLE exercise_catalog_change; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.exercise_catalog_change TO pa_horas_backend;
GRANT SELECT ON TABLE registos.exercise_catalog_change TO pa_backup_pg;


--
-- Name: SEQUENCE exercise_catalog_change_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.exercise_catalog_change_id_seq TO pa_horas_backend;
GRANT SELECT ON SEQUENCE registos.exercise_catalog_change_id_seq TO pa_backup_pg;


--
-- Name: TABLE exercise_catalog_metadata; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.exercise_catalog_metadata TO pa_horas_backend;
GRANT SELECT ON TABLE registos.exercise_catalog_metadata TO pa_backup_pg;


--
-- Name: TABLE exercise_catalog_relation; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,DELETE ON TABLE registos.exercise_catalog_relation TO pa_horas_backend;
GRANT SELECT ON TABLE registos.exercise_catalog_relation TO pa_backup_pg;


--
-- Name: TABLE exercise_classification_budget; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.exercise_classification_budget TO pa_horas_backend;
GRANT SELECT ON TABLE registos.exercise_classification_budget TO pa_backup_pg;


--
-- Name: TABLE exercise_classification_proposal; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.exercise_classification_proposal TO pa_horas_backend;
GRANT SELECT ON TABLE registos.exercise_classification_proposal TO pa_backup_pg;


--
-- Name: SEQUENCE exercise_classification_proposal_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.exercise_classification_proposal_id_seq TO pa_horas_backend;
GRANT SELECT ON SEQUENCE registos.exercise_classification_proposal_id_seq TO pa_backup_pg;


--
-- Name: TABLE exercise_history; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.exercise_history TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE registos.exercise_history TO pa_horas_backend;


--
-- Name: SEQUENCE exercise_history_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.exercise_history_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.exercise_history_id_seq TO pa_horas_backend;


--
-- Name: TABLE exercise_video_review; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.exercise_video_review TO pa_horas_backend;
GRANT SELECT ON TABLE registos.exercise_video_review TO pa_backup_pg;


--
-- Name: SEQUENCE exercise_video_review_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.exercise_video_review_id_seq TO pa_horas_backend;
GRANT SELECT ON SEQUENCE registos.exercise_video_review_id_seq TO pa_backup_pg;


--
-- Name: TABLE exercises; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE registos.exercises TO pa_backup_pg;
GRANT SELECT ON TABLE registos.exercises TO pa_horas_backend;


--
-- Name: COLUMN exercises.category; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT INSERT(category),UPDATE(category) ON TABLE registos.exercises TO pa_horas_backend;


--
-- Name: COLUMN exercises.name; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT INSERT(name) ON TABLE registos.exercises TO pa_horas_backend;


--
-- Name: COLUMN exercises.video_url; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT INSERT(video_url),UPDATE(video_url) ON TABLE registos.exercises TO pa_horas_backend;


--
-- Name: COLUMN exercises.subcategory; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT INSERT(subcategory),UPDATE(subcategory) ON TABLE registos.exercises TO pa_horas_backend;


--
-- Name: COLUMN exercises.clinical_indications; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT INSERT(clinical_indications),UPDATE(clinical_indications) ON TABLE registos.exercises TO pa_horas_backend;


--
-- Name: COLUMN exercises.archived; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT INSERT(archived),UPDATE(archived) ON TABLE registos.exercises TO pa_horas_backend;


--
-- Name: SEQUENCE exercises_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON SEQUENCE registos.exercises_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.exercises_id_seq TO pa_horas_backend;


--
-- Name: TABLE faturas_aprovisionamento_auditoria; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_aprovisionamento_auditoria TO pa_horas_backend;


--
-- Name: SEQUENCE faturas_aprovisionamento_auditoria_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.faturas_aprovisionamento_auditoria_id_seq TO pa_horas_backend;


--
-- Name: TABLE faturas_auditoria; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_auditoria TO pa_horas_backend;


--
-- Name: TABLE faturas_documento; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_documento TO pa_horas_backend;


--
-- Name: TABLE faturas_envio; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_envio TO pa_horas_backend;


--
-- Name: TABLE faturas_envio_auditoria; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_envio_auditoria TO pa_horas_backend;


--
-- Name: TABLE faturas_envio_config; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_envio_config TO pa_horas_backend;


--
-- Name: TABLE faturas_envio_convite; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_envio_convite TO pa_horas_backend;


--
-- Name: TABLE faturas_envio_destinatario; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_envio_destinatario TO pa_horas_backend;


--
-- Name: TABLE faturas_envio_evento; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_envio_evento TO pa_horas_backend;


--
-- Name: TABLE faturas_envio_item; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_envio_item TO pa_horas_backend;


--
-- Name: TABLE faturas_envio_outbox; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_envio_outbox TO pa_horas_backend;


--
-- Name: TABLE faturas_exportacao; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_exportacao TO pa_horas_backend;


--
-- Name: TABLE faturas_exportacao_item; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_exportacao_item TO pa_horas_backend;


--
-- Name: TABLE faturas_fatura; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_fatura TO pa_horas_backend;


--
-- Name: TABLE faturas_importacao; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.faturas_importacao TO pa_horas_backend;


--
-- Name: TABLE faturas_iva; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_iva TO pa_horas_backend;


--
-- Name: TABLE faturas_membro_auditoria; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.faturas_membro_auditoria TO pa_horas_backend;


--
-- Name: TABLE hours_business_entry; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT,INSERT ON TABLE registos.hours_business_entry TO pa_horas_backend;


--
-- Name: TABLE hours_business_project; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT,INSERT ON TABLE registos.hours_business_project TO pa_horas_backend;


--
-- Name: TABLE hours_commercial; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.hours_commercial TO pa_horas_backend;


--
-- Name: TABLE jogos_tv; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.jogos_tv TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.jogos_tv TO pa_horas_backend;


--
-- Name: SEQUENCE jogos_tv_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.jogos_tv_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.jogos_tv_id_seq TO pa_horas_backend;


--
-- Name: TABLE legacy_plan_read; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE registos.legacy_plan_read TO pa_horas_backend;
GRANT SELECT ON TABLE registos.legacy_plan_read TO pa_backup_pg;


--
-- Name: TABLE legacy_training_applied_operation; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.legacy_training_applied_operation TO pa_horas_backend;
GRANT SELECT ON TABLE registos.legacy_training_applied_operation TO pa_backup_pg;


--
-- Name: TABLE legacy_training_delegation; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.legacy_training_delegation TO pa_horas_backend;
GRANT SELECT ON TABLE registos.legacy_training_delegation TO pa_backup_pg;


--
-- Name: TABLE legacy_training_delegation_audit; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.legacy_training_delegation_audit TO pa_horas_backend;
GRANT SELECT ON TABLE registos.legacy_training_delegation_audit TO pa_backup_pg;


--
-- Name: SEQUENCE legacy_training_delegation_audit_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.legacy_training_delegation_audit_id_seq TO pa_horas_backend;
GRANT SELECT ON SEQUENCE registos.legacy_training_delegation_audit_id_seq TO pa_backup_pg;


--
-- Name: SEQUENCE legacy_training_delegation_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.legacy_training_delegation_id_seq TO pa_horas_backend;
GRANT SELECT ON SEQUENCE registos.legacy_training_delegation_id_seq TO pa_backup_pg;


--
-- Name: TABLE legacy_training_purchase_replay; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.legacy_training_purchase_replay TO pa_horas_backend;
GRANT SELECT ON TABLE registos.legacy_training_purchase_replay TO pa_backup_pg;


--
-- Name: TABLE legacy_training_write_guard; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.legacy_training_write_guard TO pa_horas_backend;
GRANT SELECT ON TABLE registos.legacy_training_write_guard TO pa_backup_pg;


--
-- Name: TABLE nutrition_clearance; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE registos.nutrition_clearance TO pa_backup_pg;


--
-- Name: COLUMN nutrition_clearance.professional; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(professional) ON TABLE registos.nutrition_clearance TO pa_horas_backend;


--
-- Name: COLUMN nutrition_clearance.verified_at; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(verified_at) ON TABLE registos.nutrition_clearance TO pa_horas_backend;


--
-- Name: COLUMN nutrition_clearance.valid_until; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(valid_until) ON TABLE registos.nutrition_clearance TO pa_horas_backend;


--
-- Name: COLUMN nutrition_clearance.revoked_at; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(revoked_at) ON TABLE registos.nutrition_clearance TO pa_horas_backend;


--
-- Name: TABLE nutrition_revision; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.nutrition_revision TO pa_horas_backend;
GRANT SELECT ON TABLE registos.nutrition_revision TO pa_backup_pg;


--
-- Name: TABLE pathologies; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.pathologies TO pa_backup_pg;
GRANT SELECT ON TABLE registos.pathologies TO pa_horas_backend;


--
-- Name: SEQUENCE pathologies_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.pathologies_id_seq TO pa_backup_pg;


--
-- Name: TABLE plano_dados; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.plano_dados TO pa_backup_pg;
GRANT SELECT ON TABLE registos.plano_dados TO pa_backup_planos;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.plano_dados TO pa_horas_backend;


--
-- Name: TABLE plano_pagamento; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.plano_pagamento TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE registos.plano_pagamento TO pa_horas_backend;


--
-- Name: SEQUENCE plano_pagamento_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.plano_pagamento_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.plano_pagamento_id_seq TO pa_horas_backend;


--
-- Name: TABLE precopt; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.precopt TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.precopt TO pa_horas_backend;


--
-- Name: SEQUENCE precopt_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.precopt_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.precopt_id_seq TO pa_horas_backend;


--
-- Name: TABLE registo_historico; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.registo_historico TO pa_backup_pg;
GRANT SELECT,INSERT ON TABLE registos.registo_historico TO pa_horas_backend;


--
-- Name: TABLE registo_treino; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.registo_treino TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE registos.registo_treino TO pa_horas_backend;


--
-- Name: SEQUENCE registo_treino_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.registo_treino_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.registo_treino_id_seq TO pa_horas_backend;


--
-- Name: TABLE registos_horas; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.registos_horas TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.registos_horas TO pa_horas_backend;


--
-- Name: COLUMN registos_horas.horas_trabalhadas; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT(horas_trabalhadas) ON TABLE registos.registos_horas TO pa_horas_ddl;
GRANT SELECT(horas_trabalhadas) ON TABLE registos.registos_horas TO pa_horas_identity;


--
-- Name: COLUMN registos_horas.project_name; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT(project_name) ON TABLE registos.registos_horas TO pa_horas_ddl;
GRANT SELECT(project_name) ON TABLE registos.registos_horas TO pa_horas_identity;


--
-- Name: COLUMN registos_horas.username; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT(username) ON TABLE registos.registos_horas TO pa_horas_ddl;
GRANT SELECT(username) ON TABLE registos.registos_horas TO pa_horas_identity;


--
-- Name: SEQUENCE registos_horas_id_seq; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE registos.registos_horas_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE registos.registos_horas_id_seq TO pa_horas_backend;


--
-- Name: TABLE training_access_notice; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.training_access_notice TO pa_horas_backend;


--
-- Name: TABLE training_ai_daily_quota; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.training_ai_daily_quota TO pa_horas_backend;
GRANT SELECT ON TABLE registos.training_ai_daily_quota TO pa_backup_pg;


--
-- Name: TABLE training_catalog_event; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT ON TABLE registos.training_catalog_event TO pa_horas_backend;
GRANT SELECT ON TABLE registos.training_catalog_event TO pa_backup_pg;


--
-- Name: SEQUENCE training_catalog_event_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.training_catalog_event_id_seq TO pa_horas_backend;
GRANT SELECT ON SEQUENCE registos.training_catalog_event_id_seq TO pa_backup_pg;


--
-- Name: TABLE training_guide_progress; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.training_guide_progress TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE registos.training_guide_progress TO pa_horas_backend;
GRANT SELECT ON TABLE registos.training_guide_progress TO pa_horas_ddl;


--
-- Name: TABLE training_prescription_assignment; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE registos.training_prescription_assignment TO pa_backup_pg;


--
-- Name: COLUMN training_prescription_assignment.specialist_id; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(specialist_id) ON TABLE registos.training_prescription_assignment TO pa_horas_backend;


--
-- Name: COLUMN training_prescription_assignment.practitioner_id; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(practitioner_id) ON TABLE registos.training_prescription_assignment TO pa_horas_backend;


--
-- Name: COLUMN training_prescription_assignment.granted_at; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(granted_at) ON TABLE registos.training_prescription_assignment TO pa_horas_backend;


--
-- Name: COLUMN training_prescription_assignment.revoked_at; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT(revoked_at) ON TABLE registos.training_prescription_assignment TO pa_horas_backend;


--
-- Name: TABLE training_session_observation; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT SELECT,INSERT,UPDATE ON TABLE registos.training_session_observation TO pa_horas_backend;
GRANT SELECT ON TABLE registos.training_session_observation TO pa_backup_pg;


--
-- Name: SEQUENCE training_session_observation_id_seq; Type: ACL; Schema: registos; Owner: pa_horas_ddl
--

GRANT USAGE ON SEQUENCE registos.training_session_observation_id_seq TO pa_horas_backend;
GRANT SELECT ON SEQUENCE registos.training_session_observation_id_seq TO pa_backup_pg;


--
-- Name: TABLE training_workout_session; Type: ACL; Schema: registos; Owner: user_postgres
--

GRANT SELECT ON TABLE registos.training_workout_session TO pa_backup_pg;
GRANT SELECT,INSERT,UPDATE ON TABLE registos.training_workout_session TO pa_horas_backend;
GRANT SELECT ON TABLE registos.training_workout_session TO pa_horas_ddl;


--
-- Name: TABLE jwt_token_users; Type: ACL; Schema: security; Owner: pa_horas_ddl
--

GRANT SELECT ON TABLE security.jwt_token_users TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE security.jwt_token_users TO pa_horas_auth;


--
-- Name: COLUMN jwt_token_users.expires_at; Type: ACL; Schema: security; Owner: pa_horas_ddl
--

GRANT SELECT(expires_at) ON TABLE security.jwt_token_users TO pa_horas_identity;


--
-- Name: COLUMN jwt_token_users.revoked; Type: ACL; Schema: security; Owner: pa_horas_ddl
--

GRANT SELECT(revoked) ON TABLE security.jwt_token_users TO pa_horas_identity;


--
-- Name: COLUMN jwt_token_users.users_id; Type: ACL; Schema: security; Owner: pa_horas_ddl
--

GRANT SELECT(users_id) ON TABLE security.jwt_token_users TO pa_horas_identity;


--
-- Name: COLUMN jwt_token_users.token_digest; Type: ACL; Schema: security; Owner: pa_horas_ddl
--

GRANT SELECT(token_digest) ON TABLE security.jwt_token_users TO pa_horas_identity;


--
-- Name: SEQUENCE jwt_token_users_id_seq; Type: ACL; Schema: security; Owner: pa_horas_ddl
--

GRANT SELECT ON SEQUENCE security.jwt_token_users_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE security.jwt_token_users_id_seq TO pa_horas_auth;


--
-- Name: TABLE password_reset_tokens; Type: ACL; Schema: security; Owner: user_postgres
--

GRANT SELECT ON TABLE security.password_reset_tokens TO pa_backup_pg;
GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE security.password_reset_tokens TO pa_horas_auth;


--
-- Name: SEQUENCE password_reset_tokens_id_seq; Type: ACL; Schema: security; Owner: user_postgres
--

GRANT SELECT ON SEQUENCE security.password_reset_tokens_id_seq TO pa_backup_pg;
GRANT USAGE ON SEQUENCE security.password_reset_tokens_id_seq TO pa_horas_auth;


--
-- Name: DEFAULT PRIVILEGES FOR FUNCTIONS; Type: DEFAULT ACL; Schema: -; Owner: pa_horas_ddl
--

ALTER DEFAULT PRIVILEGES FOR ROLE pa_horas_ddl REVOKE ALL ON FUNCTIONS FROM PUBLIC;


--
-- PostgreSQL database dump complete
--
