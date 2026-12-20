#!/bin/bash
set -eu
: "${PP_TEST_CP:?Provide the test dependencies on PP_TEST_CP}"
B="${MARIADB_HOME:-/usr}"
mkdir -p build
D=$(mktemp -d "$PWD/build/points-db.XXXXXX")
"$B/bin/mariadb-install-db" --no-defaults --basedir="$B" --datadir="$D/data" > "$D/setup" 2>&1 || { head "$D/setup"; exit 1; }
PORT=$(python3 -c 'import socket;s=socket.socket();s.bind(("127.0.0.1",0));print(s.getsockname()[1])')
"$B/sbin/mariadbd" --no-defaults --basedir="$B" --datadir="$D/data" --socket="$D/test.sock" --pid-file="$D/test.pid" --bind-address=127.0.0.1 --port="$PORT" --skip-name-resolve >"$D/log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; wait "$pid" || true' EXIT
for n in {1..100}; do [ -S "$D/test.sock" ] && break; sleep .1; done
export PP_TEST_PASSWORD=$(openssl rand -hex 12)
"$B/bin/mariadb" --no-defaults -S "$D/test.sock" test <<SQL
SELECT VERSION();
CREATE DATABASE andline_fixture;
USE andline_fixture;
CREATE TABLE users(id bigint unsigned auto_increment primary key,uuid char(36) UNIQUE, name varchar(16) NOT NULL, souls bigint unsigned NOT NULL DEFAULT 0, unrelated varchar(10) default 'unchanged') ENGINE=InnoDB CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
INSERT INTO users(uuid,name,souls) VALUES('00000000-0000-3000-8000-000000000001','TESTALPHA',100),('00000000-0000-3000-8000-000000000002','TestBeta',100),(NULL,'NoUUID',10);
ALTER TABLE users ADD CONSTRAINT fixture_rollback CHECK (name <> 'TestBeta' OR souls <> 777);
CREATE USER 'testwallet'@'127.0.0.1' IDENTIFIED BY '$PP_TEST_PASSWORD';
GRANT SELECT(uuid,name,souls),UPDATE(souls) ON andline_fixture.users TO 'testwallet'@'127.0.0.1';
SQL
CP="${1:-build/libs/AndlinePlayerPoints-3.3.0-andline.1.jar}:$PP_TEST_CP"
mkdir -p build/it
javac -proc:none -cp "$CP" -d build/it tools/WalletIT.java
java -XX:+EnableDynamicAgentLoading -classpath "build/it:$CP" WalletIT "$PORT"
"$B/bin/mariadb" --no-defaults -S "$D/test.sock" andline_fixture -e 'show tables; select name,souls,unrelated from users'
