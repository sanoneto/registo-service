CREATE TABLE registos.nutrition_meal (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL, day date NOT NULL,
 slot varchar(24) NOT NULL, items jsonb NOT NULL CHECK (jsonb_typeof(items)='array'),
 revision bigint NOT NULL, UNIQUE(owner_id, day, slot)
);
CREATE TABLE registos.nutrition_ai_request (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL, request_key uuid NOT NULL,
 created_at timestamptz NOT NULL, confirmed boolean NOT NULL,
 provider varchar(32) NOT NULL CHECK(provider='mock-v1'), cost numeric(12,6) NOT NULL CHECK(cost=0),
 UNIQUE(owner_id, request_key)
);
CREATE INDEX nutrition_request_time ON registos.nutrition_ai_request(created_at);
CREATE TABLE registos.nutrition_quota_lock (id integer PRIMARY KEY CHECK(id=1));
INSERT INTO registos.nutrition_quota_lock VALUES (1);
CREATE TABLE registos.nutrition_water_log (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL, day date NOT NULL,
 ml integer NOT NULL CHECK(ml BETWEEN 1 AND 5000), revision bigint NOT NULL
);
CREATE INDEX nutrition_water_owner ON registos.nutrition_water_log(owner_id,day);
