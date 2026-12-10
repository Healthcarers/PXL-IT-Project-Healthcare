#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Automated PostgreSQL Outage & Recovery Test (Chapter 10 Storingstest)
# ==============================================================================
# Tests baseline health, stops Azure PostgreSQL Flexible Server while the API
# keeps running, records user/monitoring impact, restarts PostgreSQL, and
# measures automatic API recovery time.
# ==============================================================================

WEB_URL="${WEB_URL:-}"
WEB_URL="${WEB_URL%/}"
RG_NAME="${RG_NAME:-pxl-healthcare-rg}"
DB_HOST="${DB_HOST:-}"
DB_SERVER="${DB_SERVER:-${DB_HOST%%.*}}"
TEST_EMAIL="${TEST_EMAIL:-cursist@pxl.be}"
TEST_PASSWORD="${TEST_PASSWORD:-}"
OUTAGE_WAIT_SECONDS="${OUTAGE_WAIT_SECONDS:-60}"
RECOVERY_TIMEOUT_SECONDS="${RECOVERY_TIMEOUT_SECONDS:-300}"
RESULTS_DIR="${RESULTS_DIR:-outage-test/results}"

if [ -z "$WEB_URL" ]; then
  echo "ERROR: WEB_URL is required." >&2
  exit 1
fi
if [ -z "$DB_SERVER" ]; then
  echo "ERROR: DB_SERVER or DB_HOST is required." >&2
  exit 1
fi
if [ -z "$TEST_PASSWORD" ]; then
  echo "ERROR: TEST_PASSWORD is required." >&2
  exit 1
fi

mkdir -p "$RESULTS_DIR"
REPORT_MD="${RESULTS_DIR}/db-outage-report.md"
REPORT_JSON="${RESULTS_DIR}/db-outage-report.json"

DB_STOPPED=0
cleanup() {
  if [ "$DB_STOPPED" = "1" ]; then
    echo ""
    echo ">>> Safety trap: ensuring PostgreSQL server '$DB_SERVER' is started..."
    az postgres flexible-server start \
      --resource-group "$RG_NAME" \
      --name "$DB_SERVER" >/dev/null 2>&1 || true
    DB_STOPPED=0
  fi
}
trap cleanup EXIT

LAST_HTTP_CODE="000"
LAST_TIME_TOTAL="0"
LAST_BODY=""

http_probe() {
  local method="$1"
  local url="$2"
  local body="${3:-}"
  local tmp_body
  tmp_body="$(mktemp)"

  local meta
  if [ -n "$body" ]; then
    meta=$(curl -sS -o "$tmp_body" -w "%{http_code}|%{time_total}" \
      --max-time 30 \
      -X "$method" \
      -H "Content-Type: application/json" \
      -d "$body" \
      "$url" 2>/dev/null) || meta="000|0"
  else
    meta=$(curl -sS -o "$tmp_body" -w "%{http_code}|%{time_total}" \
      --max-time 30 \
      -X "$method" \
      "$url" 2>/dev/null) || meta="000|0"
  fi

  LAST_HTTP_CODE="${meta%%|*}"
  LAST_TIME_TOTAL="${meta##*|}"
  LAST_BODY="$(head -c 300 "$tmp_body" | tr '\r\n' ' ' | sed 's/  */ /g')"
  rm -f "$tmp_body"
}

LOGIN_PAYLOAD="$(jq -nc --arg email "$TEST_EMAIL" --arg pw "$TEST_PASSWORD" '{email:$email,password:$pw}')"

echo "================================================================="
echo "PXL Healthcare - PostgreSQL Outage & Recovery Test"
echo "WEB_URL            : $WEB_URL"
echo "RG_NAME            : $RG_NAME"
echo "DB_SERVER          : $DB_SERVER"
echo "OUTAGE_WAIT_SECONDS: $OUTAGE_WAIT_SECONDS"
echo "RECOVERY_TIMEOUT   : $RECOVERY_TIMEOUT_SECONDS"
echo "================================================================="

# ------------------------------------------------------------------------------
# Phase 1: Baseline Health Check
# ------------------------------------------------------------------------------
echo ""
echo "[Phase 1/4] Checking baseline health..."
http_probe GET "${WEB_URL}/api/channels"
BASELINE_CHANNELS_CODE="$LAST_HTTP_CODE"
BASELINE_CHANNELS_TIME="$LAST_TIME_TOTAL"
echo "  GET /api/channels    -> HTTP ${BASELINE_CHANNELS_CODE} (${BASELINE_CHANNELS_TIME}s)"

http_probe GET "${WEB_URL}/api/health"
BASELINE_HEALTH_CODE="$LAST_HTTP_CODE"
BASELINE_HEALTH_TIME="$LAST_TIME_TOTAL"
echo "  GET /api/health      -> HTTP ${BASELINE_HEALTH_CODE} (${BASELINE_HEALTH_TIME}s)"

http_probe POST "${WEB_URL}/api/auth/login" "$LOGIN_PAYLOAD"
BASELINE_LOGIN_CODE="$LAST_HTTP_CODE"
BASELINE_LOGIN_TIME="$LAST_TIME_TOTAL"
echo "  POST /api/auth/login -> HTTP ${BASELINE_LOGIN_CODE} (${BASELINE_LOGIN_TIME}s)"

if [ "$BASELINE_CHANNELS_CODE" != "200" ] || [ "$BASELINE_HEALTH_CODE" != "200" ] || [ "$BASELINE_LOGIN_CODE" != "200" ]; then
  echo "ERROR: Baseline failed (channels=${BASELINE_CHANNELS_CODE}, health=${BASELINE_HEALTH_CODE}, login=${BASELINE_LOGIN_CODE}). Aborting." >&2
  exit 1
fi

BASELINE_API_STATUS="$(az containerapp show -g "$RG_NAME" -n pxl-healthcare-api --query "properties.runningStatus" -o tsv 2>/dev/null || echo "Unknown")"
echo "  API runningStatus    -> ${BASELINE_API_STATUS}"

# ------------------------------------------------------------------------------
# Phase 2: Stop PostgreSQL Flexible Server (T0)
# ------------------------------------------------------------------------------
echo ""
echo "[Phase 2/4] Stopping PostgreSQL server '$DB_SERVER'..."
T0_EPOCH="$(date -u +%s)"
T0_ISO="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
DB_STOPPED=1

az postgres flexible-server stop \
  --resource-group "$RG_NAME" \
  --name "$DB_SERVER" >/dev/null

T_STOP_DONE_EPOCH="$(date -u +%s)"
DB_STOP_SECONDS="$((T_STOP_DONE_EPOCH - T0_EPOCH))"
DB_STATE_OUTAGE="$(az postgres flexible-server show -g "$RG_NAME" -n "$DB_SERVER" --query "state" -o tsv 2>/dev/null || echo "Stopped")"
echo "  T0 = ${T0_ISO} | DB stopped in ${DB_STOP_SECONDS}s (state: ${DB_STATE_OUTAGE})"

# ------------------------------------------------------------------------------
# Phase 3: Measure Impact & Detection During Outage
# ------------------------------------------------------------------------------
echo ""
echo "[Phase 3/4] Measuring outage impact & waiting ${OUTAGE_WAIT_SECONDS}s for detection..."

http_probe POST "${WEB_URL}/api/auth/login" "$LOGIN_PAYLOAD"
OUTAGE_LOGIN_CODE_IMMEDIATE="$LAST_HTTP_CODE"
OUTAGE_LOGIN_TIME_IMMEDIATE="$LAST_TIME_TOTAL"
OUTAGE_LOGIN_BODY_IMMEDIATE="$LAST_BODY"
echo "  [Immediate] POST /api/auth/login -> HTTP ${OUTAGE_LOGIN_CODE_IMMEDIATE} (${OUTAGE_LOGIN_TIME_IMMEDIATE}s)"

http_probe GET "${WEB_URL}/api/health"
OUTAGE_HEALTH_CODE_IMMEDIATE="$LAST_HTTP_CODE"
OUTAGE_HEALTH_TIME_IMMEDIATE="$LAST_TIME_TOTAL"
OUTAGE_HEALTH_BODY_IMMEDIATE="$LAST_BODY"
echo "  [Immediate] GET /api/health      -> HTTP ${OUTAGE_HEALTH_CODE_IMMEDIATE} (${OUTAGE_HEALTH_TIME_IMMEDIATE}s)"

http_probe GET "${WEB_URL}/api/channels"
OUTAGE_CHANNELS_CODE_IMMEDIATE="$LAST_HTTP_CODE"
OUTAGE_CHANNELS_TIME_IMMEDIATE="$LAST_TIME_TOTAL"
echo "  [Immediate] GET /api/channels    -> HTTP ${OUTAGE_CHANNELS_CODE_IMMEDIATE} (${OUTAGE_CHANNELS_TIME_IMMEDIATE}s)"

ELAPSED_WAIT=0
while [ "$ELAPSED_WAIT" -lt "$OUTAGE_WAIT_SECONDS" ]; do
  STEP=15
  REMAINING="$((OUTAGE_WAIT_SECONDS - ELAPSED_WAIT))"
  if [ "$REMAINING" -lt "$STEP" ]; then
    STEP="$REMAINING"
  fi
  sleep "$STEP"
  ELAPSED_WAIT="$((ELAPSED_WAIT + STEP))"
  echo "  ... outage elapsed: ${ELAPSED_WAIT}/${OUTAGE_WAIT_SECONDS}s"
done

http_probe POST "${WEB_URL}/api/auth/login" "$LOGIN_PAYLOAD"
OUTAGE_LOGIN_CODE_END="$LAST_HTTP_CODE"
OUTAGE_LOGIN_TIME_END="$LAST_TIME_TOTAL"
OUTAGE_LOGIN_BODY_END="$LAST_BODY"
echo "  [End wait]  POST /api/auth/login -> HTTP ${OUTAGE_LOGIN_CODE_END} (${OUTAGE_LOGIN_TIME_END}s)"

http_probe GET "${WEB_URL}/api/health"
OUTAGE_HEALTH_CODE_END="$LAST_HTTP_CODE"
OUTAGE_HEALTH_TIME_END="$LAST_TIME_TOTAL"
OUTAGE_HEALTH_BODY_END="$LAST_BODY"
echo "  [End wait]  GET /api/health      -> HTTP ${OUTAGE_HEALTH_CODE_END} (${OUTAGE_HEALTH_TIME_END}s)"

http_probe GET "${WEB_URL}/api/channels"
OUTAGE_CHANNELS_CODE_END="$LAST_HTTP_CODE"
OUTAGE_CHANNELS_TIME_END="$LAST_TIME_TOTAL"
echo "  [End wait]  GET /api/channels    -> HTTP ${OUTAGE_CHANNELS_CODE_END} (${OUTAGE_CHANNELS_TIME_END}s)"

OUTAGE_API_STATUS="$(az containerapp show -g "$RG_NAME" -n pxl-healthcare-api --query "properties.runningStatus" -o tsv 2>/dev/null || echo "Unknown")"
OUTAGE_API_REPLICAS="$(az containerapp replica list -g "$RG_NAME" -n pxl-healthcare-api --query "length(@)" -o tsv 2>/dev/null || echo "Unknown")"
ACTIVITY_EVENTS_JSON="$(az monitor activity-log list -g "$RG_NAME" --start-time "$T0_ISO" --query "[].{time:eventTimestamp,op:operationName.localizedValue,status:status.localizedValue}" -o json 2>/dev/null || echo "[]")"
echo "  API runningStatus during outage: ${OUTAGE_API_STATUS} (replicas: ${OUTAGE_API_REPLICAS})"

# ------------------------------------------------------------------------------
# Phase 4: Restart PostgreSQL (T1) & Measure Recovery (T2)
# ------------------------------------------------------------------------------
echo ""
echo "[Phase 4/4] Starting PostgreSQL server '$DB_SERVER' and measuring recovery..."
T1_EPOCH="$(date -u +%s)"
T1_ISO="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"

az postgres flexible-server start \
  --resource-group "$RG_NAME" \
  --name "$DB_SERVER" >/dev/null
DB_STOPPED=0

T_DB_READY_EPOCH="$(date -u +%s)"
T_DB_READY_ISO="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
DB_START_SECONDS="$((T_DB_READY_EPOCH - T1_EPOCH))"
echo "  DB started in ${DB_START_SECONDS}s (${T_DB_READY_ISO}). Polling POST /api/auth/login and GET /api/health..."

RECOVERED=0
T2_EPOCH=0
T2_ISO="N/A"
POST_RECOVERY_LOGIN_CODE="000"
POST_RECOVERY_HEALTH_CODE="000"

while true; do
  NOW_EPOCH="$(date -u +%s)"
  ELAPSED_RECOVERY="$((NOW_EPOCH - T1_EPOCH))"

  http_probe GET "${WEB_URL}/api/health"
  POST_RECOVERY_HEALTH_CODE="$LAST_HTTP_CODE"

  http_probe POST "${WEB_URL}/api/auth/login" "$LOGIN_PAYLOAD"
  POST_RECOVERY_LOGIN_CODE="$LAST_HTTP_CODE"
  if [ "$POST_RECOVERY_LOGIN_CODE" = "200" ] && [ "$POST_RECOVERY_HEALTH_CODE" = "200" ]; then
    T2_EPOCH="$NOW_EPOCH"
    T2_ISO="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
    RECOVERED=1
    break
  fi

  if [ "$ELAPSED_RECOVERY" -ge "$RECOVERY_TIMEOUT_SECONDS" ]; then
    echo "  ERROR: Timed out after ${RECOVERY_TIMEOUT_SECONDS}s waiting for recovery (login=${POST_RECOVERY_LOGIN_CODE}, health=${POST_RECOVERY_HEALTH_CODE})."
    break
  fi

  echo "  [${ELAPSED_RECOVERY}s] login -> HTTP ${POST_RECOVERY_LOGIN_CODE}, health -> HTTP ${POST_RECOVERY_HEALTH_CODE}, retrying in 5s..."
  sleep 5
done

if [ "$RECOVERED" = "1" ]; then
  TOTAL_RECOVERY_SECONDS="$((T2_EPOCH - T1_EPOCH))"
  API_RECONNECT_SECONDS="$((T2_EPOCH - T_DB_READY_EPOCH))"
else
  TOTAL_RECOVERY_SECONDS="-1"
  API_RECONNECT_SECONDS="-1"
fi

RECOVERY_API_STATUS="$(az containerapp show -g "$RG_NAME" -n pxl-healthcare-api --query "properties.runningStatus" -o tsv 2>/dev/null || echo "Unknown")"

# ------------------------------------------------------------------------------
# Write Reports (JSON + Markdown + GitHub Step Summary)
# ------------------------------------------------------------------------------
jq -n \
  --arg web_url "$WEB_URL" \
  --arg rg_name "$RG_NAME" \
  --arg db_server "$DB_SERVER" \
  --arg t0 "$T0_ISO" \
  --arg t1 "$T1_ISO" \
  --arg t_db_ready "$T_DB_READY_ISO" \
  --arg t2 "$T2_ISO" \
  --argjson outage_wait_seconds "$OUTAGE_WAIT_SECONDS" \
  --argjson db_stop_seconds "$DB_STOP_SECONDS" \
  --argjson db_start_seconds "$DB_START_SECONDS" \
  --argjson api_reconnect_seconds "$API_RECONNECT_SECONDS" \
  --argjson total_recovery_seconds "$TOTAL_RECOVERY_SECONDS" \
  --arg baseline_channels_code "$BASELINE_CHANNELS_CODE" \
  --arg baseline_health_code "$BASELINE_HEALTH_CODE" \
  --arg baseline_login_code "$BASELINE_LOGIN_CODE" \
  --arg outage_login_code_immediate "$OUTAGE_LOGIN_CODE_IMMEDIATE" \
  --arg outage_login_body_immediate "$OUTAGE_LOGIN_BODY_IMMEDIATE" \
  --arg outage_health_code_immediate "$OUTAGE_HEALTH_CODE_IMMEDIATE" \
  --arg outage_health_body_immediate "$OUTAGE_HEALTH_BODY_IMMEDIATE" \
  --arg outage_channels_code_immediate "$OUTAGE_CHANNELS_CODE_IMMEDIATE" \
  --arg outage_login_code_end "$OUTAGE_LOGIN_CODE_END" \
  --arg outage_login_body_end "$OUTAGE_LOGIN_BODY_END" \
  --arg outage_health_code_end "$OUTAGE_HEALTH_CODE_END" \
  --arg outage_health_body_end "$OUTAGE_HEALTH_BODY_END" \
  --arg outage_channels_code_end "$OUTAGE_CHANNELS_CODE_END" \
  --arg post_recovery_login_code "$POST_RECOVERY_LOGIN_CODE" \
  --arg post_recovery_health_code "$POST_RECOVERY_HEALTH_CODE" \
  --arg baseline_api_status "$BASELINE_API_STATUS" \
  --arg outage_api_status "$OUTAGE_API_STATUS" \
  --arg recovery_api_status "$RECOVERY_API_STATUS" \
  --argjson recovered "$RECOVERED" \
  --argjson activity_events "$ACTIVITY_EVENTS_JSON" \
  '{
    web_url: $web_url,
    rg_name: $rg_name,
    db_server: $db_server,
    timestamps: {
      t0_stop_initiated: $t0,
      t1_start_initiated: $t1,
      t_db_ready: $t_db_ready,
      t2_api_recovered: $t2
    },
    timings_seconds: {
      outage_wait_configured: $outage_wait_seconds,
      db_stop_duration: $db_stop_seconds,
      db_start_duration: $db_start_seconds,
      api_reconnect_after_db_ready: $api_reconnect_seconds,
      total_recovery_t2_minus_t1: $total_recovery_seconds
    },
    http_checks: {
      baseline_channels: $baseline_channels_code,
      baseline_health: $baseline_health_code,
      baseline_login: $baseline_login_code,
      outage_login_immediate: $outage_login_code_immediate,
      outage_login_immediate_body: $outage_login_body_immediate,
      outage_health_immediate: $outage_health_code_immediate,
      outage_health_immediate_body: $outage_health_body_immediate,
      outage_channels_immediate: $outage_channels_code_immediate,
      outage_login_end_of_wait: $outage_login_code_end,
      outage_login_end_of_wait_body: $outage_login_body_end,
      outage_health_end_of_wait: $outage_health_code_end,
      outage_health_end_of_wait_body: $outage_health_body_end,
      outage_channels_end_of_wait: $outage_channels_code_end,
      post_recovery_login: $post_recovery_login_code,
      post_recovery_health: $post_recovery_health_code
    },
    container_app_api: {
      baseline_status: $baseline_api_status,
      outage_status: $outage_api_status,
      recovery_status: $recovery_api_status
    },
    recovered: ($recovered == 1),
    activity_events: $activity_events
  }' > "$REPORT_JSON"

if [ "$OUTAGE_HEALTH_CODE_END" != "200" ]; then
  HEALTH_FINDING="\`GET /api/health\` gaf **HTTP ${OUTAGE_HEALTH_CODE_END}** tijdens de DB-storing (gedetecteerd door de \`availability-down\` web test), terwijl \`GET /api/channels\` (in-memory) HTTP \`${OUTAGE_CHANNELS_CODE_END}\` bleef geven."
else
  HEALTH_FINDING="Let op: \`GET /api/health\` gaf nog HTTP 200 tijdens de storing (\`GET /api/channels\` gaf HTTP ${OUTAGE_CHANNELS_CODE_END})."
fi

cat <<EOF > "$REPORT_MD"
### 🧪 Database Storingstest Resultaten (Hoofdstuk 10)

| Onderdeel | Meting / Resultaat |
| :--- | :--- |
| **Database Server** | \`${DB_SERVER}\` (\`${RG_NAME}\`) |
| **T0 (DB stop gestart)** | \`${T0_ISO}\` (gestopt in ${DB_STOP_SECONDS}s) |
| **Baseline** | \`GET /api/health\` → HTTP \`${BASELINE_HEALTH_CODE}\`, \`GET /api/channels\` → HTTP \`${BASELINE_CHANNELS_CODE}\`, \`POST /api/auth/login\` → HTTP \`${BASELINE_LOGIN_CODE}\` |
| **Impact (direct na stop)** | \`POST /api/auth/login\` → HTTP \`${OUTAGE_LOGIN_CODE_IMMEDIATE}\` (${OUTAGE_LOGIN_TIME_IMMEDIATE}s) · \`GET /api/health\` → HTTP \`${OUTAGE_HEALTH_CODE_IMMEDIATE}\` (${OUTAGE_HEALTH_TIME_IMMEDIATE}s) · \`GET /api/channels\` → HTTP \`${OUTAGE_CHANNELS_CODE_IMMEDIATE}\` |
| **Impact (na ${OUTAGE_WAIT_SECONDS}s wachten)** | \`POST /api/auth/login\` → HTTP \`${OUTAGE_LOGIN_CODE_END}\` (${OUTAGE_LOGIN_TIME_END}s) · \`GET /api/health\` → HTTP \`${OUTAGE_HEALTH_CODE_END}\` (${OUTAGE_HEALTH_TIME_END}s) · \`GET /api/channels\` → HTTP \`${OUTAGE_CHANNELS_CODE_END}\` |
| **API Status tijdens storing** | \`${OUTAGE_API_STATUS}\` (baseline: \`${BASELINE_API_STATUS}\`, herstel: \`${RECOVERY_API_STATUS}\`) |
| **T1 (DB start gestart)** | \`${T1_ISO}\` (DB \`Ready\` in ${DB_START_SECONDS}s) |
| **T2 (Hersteld: HTTP 200)** | \`${T2_ISO}\` (login \`${POST_RECOVERY_LOGIN_CODE}\`, health \`${POST_RECOVERY_HEALTH_CODE}\`) |
| **API-herstel na DB Ready** | ${API_RECONNECT_SECONDS}s |
| **Totale Hersteltijd (T2 - T1)** | **${TOTAL_RECOVERY_SECONDS}s** |

**Detectie & Observatie:**
- ${HEALTH_FINDING}
- Outage health response (direct): \`${OUTAGE_HEALTH_BODY_IMMEDIATE}\`
- Outage login response (direct): \`${OUTAGE_LOGIN_BODY_IMMEDIATE}\`
EOF

echo ""
cat "$REPORT_MD"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo ""
    cat "$REPORT_MD"
  } >> "$GITHUB_STEP_SUMMARY"
fi

# Pass criteria: baseline 200, outage login & health both failed (not 200), recovery both 200
if [ "$BASELINE_LOGIN_CODE" = "200" ] && [ "$BASELINE_HEALTH_CODE" = "200" ] && [ "$OUTAGE_LOGIN_CODE_IMMEDIATE" != "200" ] && [ "$OUTAGE_HEALTH_CODE_IMMEDIATE" != "200" ] && [ "$RECOVERED" = "1" ]; then
  echo ""
  echo "PASS: Database outage detected via /api/health and login failed; automatic recovery verified (${TOTAL_RECOVERY_SECONDS}s)."
  exit 0
fi

echo ""
echo "FAIL: Outage test expectations not met (baseline_login=${BASELINE_LOGIN_CODE}, baseline_health=${BASELINE_HEALTH_CODE}, outage_login=${OUTAGE_LOGIN_CODE_IMMEDIATE}, outage_health=${OUTAGE_HEALTH_CODE_IMMEDIATE}, recovered=${RECOVERED})." >&2
exit 1
