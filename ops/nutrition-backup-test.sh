#!/usr/bin/env bash
set -euo pipefail
cd /tmp
source /work/nutrition-backup.sh
db(){ "$@"; }
umask 077
root=/tmp/nutrition-30d
mkdir -m 700 "$root"
old="$root/nutrition-$(($(date +%s)-2592000)).dump.cms"
recent="$root/nutrition-$(($(date +%s)-2591000)).dump.cms"
touch "$old" "$recent" "$root/other.dump.cms"
ln -s "$recent" "$root/nutrition-1000000000.dump.cms"
nutrition_expire "$root"
[[ ! -e "$old" && -e "$recent" && -e "$root/other.dump.cms" && -L "$root/nutrition-1000000000.dump.cms" ]]
if nutrition_expire /tmp; then exit 6; fi
for who in owner recovery; do
  openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "/CN=$who" -keyout "$who.key" -out "$who.pem" 2>/dev/null
done
export PGDATA=/tmp/demo PGHOST=/tmp
initdb --auth-local=trust --auth-host=reject >/dev/null
pg_ctl -o "-k /tmp" -l /tmp/demo.log start
psql -X -v ON_ERROR_STOP=1 -d postgres -qc "create role user_postgres login superuser;create role pa_backup_pg;create schema registos;create table public.unrelated(i int);insert into unrelated values(42)"
for v in 51 52 55; do psql -X -v ON_ERROR_STOP=1 -d postgres -qf /work/V$v*.sql; done
psql -X -v ON_ERROR_STOP=1 -d postgres -qc "grant pg_read_all_data to pa_backup_pg;insert into registos.nutrition_invite(owner_id) values(gen_random_uuid())"
db_input(){ "$@"; }
enc(){ openssl cms -encrypt -binary -stream -aes-256-cbc -outform DER -out "$1.cms" owner.pem recovery.pem; }
nutrition_backup_pair "$root"
openssl cms -decrypt -binary -inform DER -recip recovery.pem -inkey recovery.key -in pg.cms >common.dump
createdb check_restore
pg_restore --exit-on-error --no-owner --no-acl -d check_restore common.dump
value(){ psql -XAtq -v ON_ERROR_STOP=1 -d check_restore -c "$1"; }
[[ $(value 'select count(*) from registos.nutrition_invite') == 0 && $(value 'select i from unrelated') == 42 ]]
for file in "$root"/nutrition-*.dump.cms; do
  [[ -s "$file" ]] || continue
  openssl cms -decrypt -binary -inform DER -recip owner.pem -inkey owner.key -in "$file" | pg_restore --exit-on-error --no-owner --no-acl -d check_restore
done
[[ $(value 'select count(*) from registos.nutrition_invite') == 1 && $(value 'select count(*) from registos.nutrition_quota_lock') == 1 ]]
echo BACKUP_EXPIRY_ISOLATION_RESTORE_OK
