#!/usr/bin/env bash
set -Eeuo pipefail

readonly PG_BIN_DIR="/usr/lib/postgresql/18/bin"
readonly COMPATIBILITY_SQL="src/test/resources/db/v6-test/compatibility_tests.sql"
readonly TEST_ENV_NAMES=(
  MEDICHANNEL_TEST_POSTGRES_URL
  MEDICHANNEL_TEST_POSTGRES_USERNAME
  MEDICHANNEL_TEST_POSTGRES_DATABASE
  MEDICHANNEL_TEST_POSTGRES_PORT
  MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY
  MEDICHANNEL_TEST_POSTGRES_CLUSTER_ROOT
)

if [[ "$(uname -s)" != "Linux" ]]; then
  printf '%s\n' "This CI PostgreSQL runner requires Linux." >&2
  exit 1
fi

if [[ -z "${RUNNER_TEMP:-}" || ! -d "$RUNNER_TEMP" ]]; then
  printf '%s\n' "RUNNER_TEMP must name an existing directory." >&2
  exit 1
fi

RUNNER_TEMP_DIR="$(realpath -e -- "$RUNNER_TEMP")"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$(cd -- "$SCRIPT_DIR/.." && pwd)"

cd "$BACKEND_DIR"

if [[ ! -f "$COMPATIBILITY_SQL" ]]; then
  printf 'Required compatibility SQL is missing: %s\n' "$COMPATIBILITY_SQL" >&2
  exit 1
fi

for utility in initdb pg_ctl psql createdb postgres; do
  if [[ ! -x "$PG_BIN_DIR/$utility" ]]; then
    printf 'Required PostgreSQL 18 utility is unavailable: %s\n' "$PG_BIN_DIR/$utility" >&2
    exit 1
  fi
done

for utility in mktemp realpath python3; do
  if ! command -v "$utility" >/dev/null 2>&1; then
    printf 'Required CI utility is unavailable: %s\n' "$utility" >&2
    exit 1
  fi
done

postgres_version="$("$PG_BIN_DIR/postgres" --version)"
if [[ "$postgres_version" != *"PostgreSQL) 18."* ]]; then
  printf 'PostgreSQL 18 is required; found: %s\n' "$postgres_version" >&2
  exit 1
fi

ACTIVE_STAGE=""
ACTIVE_ROOT=""
ACTIVE_DATA_DIR=""
ACTIVE_DATABASE=""
ACTIVE_PORT=""
ACTIVE_IDENTITY_VERIFIED=0
ACTIVE_CLEANUP_FAILED=0

fail_cleanup() {
  ACTIVE_CLEANUP_FAILED=1
  printf '%s\n' "$1" >&2
}

assert_safe_cluster_paths() {
  local expected_prefix="medichannel-${ACTIVE_STAGE}-postgres-"
  local canonical_root

  if [[ -z "$ACTIVE_ROOT" || -z "$ACTIVE_DATA_DIR" ]]; then
    return 1
  fi
  canonical_root="$(realpath -e -- "$ACTIVE_ROOT")" || return 1
  [[ "$canonical_root" == "$ACTIVE_ROOT" ]] || return 1
  [[ "$(dirname -- "$canonical_root")" == "$RUNNER_TEMP_DIR" ]] || return 1
  [[ "$(basename -- "$canonical_root")" == "$expected_prefix"* ]] || return 1
  [[ "$ACTIVE_DATA_DIR" == "$canonical_root/data" ]] || return 1
  [[ ! -e "$ACTIVE_DATA_DIR" || -d "$ACTIVE_DATA_DIR" ]]
}

psql_test_db() {
  local database="$1"
  shift
  "$PG_BIN_DIR/psql" \
    -X \
    -v ON_ERROR_STOP=1 \
    -h 127.0.0.1 \
    -p "$ACTIVE_PORT" \
    -U postgres \
    -d "$database" \
    "$@"
}

assert_database_identity() {
  local database="$1"
  local actual_identity
  local expected_identity

  actual_identity="$(psql_test_db "$database" -A -t -F '|' -c \
    "SELECT current_database(), COALESCE(host(inet_server_addr()), ''), inet_server_port(), current_setting('data_directory'), current_setting('server_version_num')::integer / 10000")" \
    || return 1
  expected_identity="${database}|127.0.0.1|${ACTIVE_PORT}|${ACTIVE_DATA_DIR}|18"

  if [[ "$actual_identity" != "$expected_identity" ]]; then
    printf 'PostgreSQL identity mismatch; expected "%s", got "%s".\n' \
      "$expected_identity" "$actual_identity" >&2
    return 1
  fi
}

verify_no_test_connections() {
  local remaining_connections

  remaining_connections="$(psql_test_db "$ACTIVE_DATABASE" -A -t -c \
    "SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database() AND pid <> pg_backend_pid();")" \
    || return 1

  if [[ "$remaining_connections" != "0" ]]; then
    printf 'Disposable database still has %s active connection(s).\n' \
      "$remaining_connections" >&2
    return 1
  fi
}

stop_active_cluster() {
  if ! "$PG_BIN_DIR/pg_ctl" -D "$ACTIVE_DATA_DIR" -m fast -w stop; then
    return 1
  fi
  if "$PG_BIN_DIR/pg_ctl" -D "$ACTIVE_DATA_DIR" status >/dev/null 2>&1 \
      || [[ -e "$ACTIVE_DATA_DIR/postmaster.pid" ]]; then
    return 1
  fi
}

cleanup_active_cluster() {
  local cluster_running=0

  [[ -n "$ACTIVE_ROOT" ]] || return 0
  if [[ "$ACTIVE_CLEANUP_FAILED" == "1" ]]; then
    return 1
  fi
  if ! assert_safe_cluster_paths; then
    fail_cleanup "Refusing cleanup because the disposable cluster path could not be verified; retaining ${ACTIVE_ROOT}."
    return 1
  fi

  if "$PG_BIN_DIR/pg_ctl" -D "$ACTIVE_DATA_DIR" status >/dev/null 2>&1; then
    cluster_running=1
  elif [[ -e "$ACTIVE_DATA_DIR/postmaster.pid" ]]; then
    fail_cleanup "Could not verify PostgreSQL shutdown state; retaining ${ACTIVE_ROOT}."
    return 1
  fi

  if [[ "$ACTIVE_IDENTITY_VERIFIED" != "1" ]]; then
    if [[ "$cluster_running" == "1" ]]; then
      if ! stop_active_cluster; then
        fail_cleanup "Could not verify shutdown of the unverified disposable cluster; retaining ${ACTIVE_ROOT}."
        return 1
      fi
    fi
    fail_cleanup "PostgreSQL identity was not verified; retaining ${ACTIVE_ROOT}."
    return 1
  fi

  if [[ "$cluster_running" == "1" ]]; then
    if ! assert_database_identity "$ACTIVE_DATABASE"; then
      if stop_active_cluster; then
        fail_cleanup "PostgreSQL identity could not be reverified; the cluster was stopped and its directory retained at ${ACTIVE_ROOT}."
      else
        fail_cleanup "PostgreSQL identity and shutdown could not be verified; retaining ${ACTIVE_ROOT}."
      fi
      return 1
    fi
    if ! verify_no_test_connections; then
      fail_cleanup "Test connections remain or could not be checked; retaining ${ACTIVE_ROOT}."
      return 1
    fi
    if ! stop_active_cluster; then
      fail_cleanup "Could not stop the disposable cluster; retaining ${ACTIVE_ROOT}."
      return 1
    fi
  fi

  if "$PG_BIN_DIR/pg_ctl" -D "$ACTIVE_DATA_DIR" status >/dev/null 2>&1 \
      || [[ -e "$ACTIVE_DATA_DIR/postmaster.pid" ]]; then
    fail_cleanup "PostgreSQL shutdown could not be confirmed; retaining ${ACTIVE_ROOT}."
    return 1
  fi

  if ! assert_safe_cluster_paths; then
    fail_cleanup "Cluster path changed before cleanup; retaining ${ACTIVE_ROOT}."
    return 1
  fi
  if ! rm -rf -- "$ACTIVE_ROOT"; then
    fail_cleanup "Could not remove the disposable cluster directory: ${ACTIVE_ROOT}."
    return 1
  fi
  if [[ -e "$ACTIVE_ROOT" ]]; then
    fail_cleanup "Disposable cluster directory removal could not be confirmed: ${ACTIVE_ROOT}."
    return 1
  fi

  printf 'Stopped and removed disposable %s PostgreSQL cluster.\n' "$ACTIVE_STAGE"
  ACTIVE_STAGE=""
  ACTIVE_ROOT=""
  ACTIVE_DATA_DIR=""
  ACTIVE_DATABASE=""
  ACTIVE_PORT=""
  ACTIVE_IDENTITY_VERIFIED=0
  ACTIVE_CLEANUP_FAILED=0
}

on_exit() {
  local exit_status=$?
  trap - EXIT

  if ! cleanup_active_cluster; then
    exit_status=1
  fi
  exit "$exit_status"
}

trap on_exit EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

create_active_cluster() {
  local stage="$1"
  local cluster_prefix
  local cluster_suffix
  local public_table_count
  local startup_status

  ACTIVE_STAGE="$stage"
  cluster_prefix="medichannel-${stage}-postgres-"
  ACTIVE_ROOT="$(mktemp -d "${RUNNER_TEMP_DIR}/${cluster_prefix}XXXXXXXX")"
  ACTIVE_DATA_DIR="${ACTIVE_ROOT}/data"
  cluster_suffix="${ACTIVE_ROOT##*-}"
  ACTIVE_DATABASE="medichannel_${stage}_${cluster_suffix}"
  ACTIVE_PORT="$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1]); s.close()')"
  ACTIVE_IDENTITY_VERIFIED=0
  ACTIVE_CLEANUP_FAILED=0

  if [[ ! "$ACTIVE_PORT" =~ ^[0-9]+$ ]]; then
    printf 'Could not select a valid loopback port: %s\n' "$ACTIVE_PORT" >&2
    return 1
  fi
  if ! assert_safe_cluster_paths; then
    printf 'Unsafe disposable cluster path: %s\n' "$ACTIVE_ROOT" >&2
    return 1
  fi

  "$PG_BIN_DIR/initdb" \
    -D "$ACTIVE_DATA_DIR" \
    -U postgres \
    --auth=trust \
    --encoding=UTF8 \
    --no-locale

  if "$PG_BIN_DIR/pg_ctl" \
      -D "$ACTIVE_DATA_DIR" \
      -l "$ACTIVE_ROOT/postgres.log" \
      -o "-h 127.0.0.1 -p ${ACTIVE_PORT} -c listen_addresses=127.0.0.1 -c unix_socket_directories=${ACTIVE_ROOT}" \
      -w start; then
    :
  else
    startup_status=$?
    printf 'PostgreSQL startup failed for cluster_root=%s port=%s\n' \
      "$ACTIVE_ROOT" "$ACTIVE_PORT" >&2
    if [[ -f "$ACTIVE_ROOT/postgres.log" ]]; then
      if ! cat -- "$ACTIVE_ROOT/postgres.log" >&2; then
        printf 'Could not read PostgreSQL startup log: %s/postgres.log\n' \
          "$ACTIVE_ROOT" >&2
      fi
    fi
    return "$startup_status"
  fi

  assert_database_identity postgres
  "$PG_BIN_DIR/createdb" \
    -h 127.0.0.1 \
    -p "$ACTIVE_PORT" \
    -U postgres \
    "$ACTIVE_DATABASE"
  assert_database_identity "$ACTIVE_DATABASE"

  public_table_count="$(psql_test_db "$ACTIVE_DATABASE" -A -t -c \
    "SELECT COUNT(*) FROM pg_tables WHERE schemaname = 'public';")"
  if [[ "$public_table_count" != "0" ]]; then
    printf 'New disposable database is not empty; refusing to run tests.\n' >&2
    return 1
  fi

  ACTIVE_IDENTITY_VERIFIED=1
  export MEDICHANNEL_TEST_POSTGRES_URL="jdbc:postgresql://127.0.0.1:${ACTIVE_PORT}/${ACTIVE_DATABASE}"
  export MEDICHANNEL_TEST_POSTGRES_USERNAME="postgres"
  export MEDICHANNEL_TEST_POSTGRES_DATABASE="$ACTIVE_DATABASE"
  export MEDICHANNEL_TEST_POSTGRES_PORT="$ACTIVE_PORT"
  export MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY="$ACTIVE_DATA_DIR"
  export MEDICHANNEL_TEST_POSTGRES_CLUSTER_ROOT="$ACTIVE_ROOT"

  printf 'Verified disposable %s cluster: database=%s port=%s data_directory=%s PostgreSQL=18 public_tables=0\n' \
    "$stage" "$ACTIVE_DATABASE" "$ACTIVE_PORT" "$ACTIVE_DATA_DIR"
}

clear_test_environment() {
  local name
  for name in "${TEST_ENV_NAMES[@]}"; do
    unset "$name"
  done
}

create_active_cluster stage2d
./mvnw -B clean -Dtest=StaffActivationPostgresMigrationTest test
assert_database_identity "$ACTIVE_DATABASE"
psql_test_db "$ACTIVE_DATABASE" -f "$COMPATIBILITY_SQL"
assert_database_identity "$ACTIVE_DATABASE"
./mvnw -B -Dtest=StaffActivationPostgresIntegrationTest test
cleanup_active_cluster

create_active_cluster stage2e
./mvnw -B -Dtest=RateLimitPostgresIntegrationTest test
cleanup_active_cluster
clear_test_environment

./mvnw -B \
  -Dtest='!StaffActivationPostgresMigrationTest,!StaffActivationPostgresIntegrationTest,!RateLimitPostgresIntegrationTest' \
  verify
