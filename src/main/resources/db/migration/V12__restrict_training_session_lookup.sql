ALTER TABLE security.jwt_token_users ADD COLUMN token_digest text;

CREATE FUNCTION security.set_jwt_token_digest()
RETURNS trigger LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $digest$
BEGIN
    NEW.token_digest := pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(NEW.token, 'UTF8')), 'hex');
    RETURN NEW;
END
$digest$;

CREATE TRIGGER jwt_token_digest_write
    BEFORE INSERT OR UPDATE OF token, token_digest ON security.jwt_token_users
    FOR EACH ROW EXECUTE FUNCTION security.set_jwt_token_digest();
REVOKE ALL ON FUNCTION security.set_jwt_token_digest() FROM PUBLIC;

UPDATE security.jwt_token_users SET token_digest = NULL;
ALTER TABLE security.jwt_token_users ALTER COLUMN token_digest SET NOT NULL;
CREATE INDEX jwt_token_users_active_digest_idx
    ON security.jwt_token_users (token_digest) WHERE NOT revoked;

CREATE FUNCTION registos.lookup_training_session(request_digest text)
RETURNS TABLE(account_id uuid, account_name varchar, account_role varchar)
LANGUAGE sql STABLE STRICT SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $lookup$
    SELECT u.public_id, u.username, u.role
    FROM security.jwt_token_users AS t
    JOIN auth.tb_users AS u ON u.id = t.users_id
    WHERE request_digest ~ '^[0-9a-f]{64}$'
      AND NOT t.revoked
      AND t.expires_at > pg_catalog.statement_timestamp()
      AND u.enabled
      AND t.token_digest = request_digest
    LIMIT 2
$lookup$;

REVOKE ALL ON FUNCTION registos.lookup_training_session(text) FROM PUBLIC;
