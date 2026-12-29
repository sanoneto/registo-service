-- Apply once after pilot341.sql, exclusively to an isolated DEV database.
-- Expand the closed fixture list without changing existing reservations.
BEGIN;
ALTER TABLE coach_pilot.reservation DROP CONSTRAINT reservation_fixture_check;
ALTER TABLE coach_pilot.reservation ADD CONSTRAINT reservation_fixture_check
    CHECK (fixture IN ('SINGLE','PAIR','SHORT','LEGS','REPEATS','CORE','CIRCUIT','SIDES','INTERVALS','FULL'));
COMMIT;
