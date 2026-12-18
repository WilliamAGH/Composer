#!/usr/bin/env bash
# Updates the target Dokploy application to pull one immutable container image digest,
# triggers a deployment, waits for completion, and verifies endpoint health.
set -euo pipefail

: "${DOKPLOY_URL:?}"
: "${DOKPLOY_API_KEY:?}"
: "${CF_ACCESS_DOKPLOY_CLIENT_ID:?}"
: "${CF_ACCESS_DOKPLOY_CLIENT_SECRET:?}"
: "${DOKPLOY_APPLICATION_ID:?}"
: "${IMAGE_REGISTRY:?}"
: "${IMAGE_NAME:?}"
: "${IMAGE_TAG:?}"
: "${IMAGE_DIGEST:?}"
: "${SOURCE_COMMIT:?}"
: "${PUBLIC_URL:?}"

ALLOW_ACCESS_RESTRICTED_HEALTH="${ALLOW_ACCESS_RESTRICTED_HEALTH:-false}"

if [[ ! "$IMAGE_DIGEST" =~ ^sha256:[a-f0-9]{64}$ ]]; then
  printf 'IMAGE_DIGEST must be a sha256 digest.\n' >&2
  exit 1
fi
if [[ ! "$DOKPLOY_URL" =~ ^https://[a-zA-Z0-9.-]+(:[0-9]+)?/?$ ]]; then
  printf 'DOKPLOY_URL must be an HTTPS origin.\n' >&2
  exit 1
fi

dokploy_api="${DOKPLOY_URL%/}/api"
image_repository="${IMAGE_REGISTRY%/}/${IMAGE_NAME}"
image_tag_ref="${image_repository}:${IMAGE_TAG}"
image_reference="${image_tag_ref}@${IMAGE_DIGEST}"

if [[ "${GITHUB_ACTIONS:-}" == "true" ]]; then
  printf '::add-mask::%s\n' "$image_repository"
  printf '::add-mask::%s\n' "$image_tag_ref"
  printf '::add-mask::%s\n' "$image_reference"
fi

dokploy_request() {
  local method="$1"
  local endpoint="$2"
  local body="${3:-}"
  local expect_json="${4:-true}"
  local response_file
  local http_status
  response_file="$(mktemp)"
  local curl_args=(
    --silent --show-error --connect-timeout 10 --max-time 30
    --proto '=https' --header @-
    --output "$response_file" --write-out '%{http_code}'
    "${dokploy_api}/${endpoint}"
  )
  if [[ "$method" == "POST" ]]; then
    curl_args+=(--header 'content-type: application/json' --data "$body")
  fi
  if ! http_status="$(
    printf 'x-api-key: %s\nCF-Access-Client-Id: %s\nCF-Access-Client-Secret: %s\n' \
      "$DOKPLOY_API_KEY" "$CF_ACCESS_DOKPLOY_CLIENT_ID" "$CF_ACCESS_DOKPLOY_CLIENT_SECRET" \
      | curl --disable "${curl_args[@]}"
  )"; then
    rm -f "$response_file"
    return 1
  fi
  if [[ ! "$http_status" =~ ^2[0-9]{2}$ ]]; then
    printf 'Dokploy %s %s returned HTTP %s\n' "$method" "$endpoint" "${http_status:-unknown}" >&2
    rm -f "$response_file"
    return 1
  fi
  if [[ "$expect_json" == "true" ]] && ! jq empty "$response_file" >/dev/null 2>&1; then
    printf 'Dokploy %s %s returned non-JSON body with HTTP %s\n' "$method" "$endpoint" "$http_status" >&2
    rm -f "$response_file"
    return 1
  fi
  cat "$response_file"
  rm -f "$response_file"
}

dokploy_get() {
  dokploy_request GET "$1" "" true
}

dokploy_post() {
  dokploy_request POST "$1" "$2" false
}

application="$(dokploy_get "application.one?applicationId=${DOKPLOY_APPLICATION_ID}")"
if ! jq --exit-status --arg applicationId "$DOKPLOY_APPLICATION_ID" \
  '.applicationId == $applicationId and (.appName | type == "string" and length > 0)' \
  <<<"$application" >/dev/null; then
  printf 'Dokploy did not return the expected application record; aborting without changes.\n' >&2
  exit 1
fi

has_labels_object="$(jq --raw-output '(.labelsSwarm | type) == "object"' <<<"$application")"
if [[ "$has_labels_object" == "true" ]]; then
  updated_labels="$(jq --compact-output --arg commit "$SOURCE_COMMIT" '
    .labelsSwarm
    | with_entries(
        if (.value | type == "string") and (.value | contains("${DOKPLOY_SOURCE_REVISION}")) then
          .value |= gsub("\\$\\{DOKPLOY_SOURCE_REVISION\\}"; $commit)
        else
          .
        end
      )
    | .["otel.service.version"] = $commit
  ' <<<"$application")"
  update_payload="$(jq --null-input --compact-output \
    --arg applicationId "$DOKPLOY_APPLICATION_ID" \
    --arg dockerImage "$image_reference" \
    --argjson labelsSwarm "$updated_labels" \
    '{
      applicationId: $applicationId,
      sourceType: "docker",
      autoDeploy: false,
      buildServerId: null,
      dockerImage: $dockerImage,
      labelsSwarm: $labelsSwarm
    }')"
else
  update_payload="$(jq --null-input --compact-output \
    --arg applicationId "$DOKPLOY_APPLICATION_ID" \
    --arg dockerImage "$image_reference" \
    '{
      applicationId: $applicationId,
      sourceType: "docker",
      autoDeploy: false,
      buildServerId: null,
      dockerImage: $dockerImage
    }')"
fi

dokploy_post application.update "$update_payload" >/dev/null

updated_application="$(dokploy_get "application.one?applicationId=${DOKPLOY_APPLICATION_ID}")"
if ! jq --exit-status \
  --arg applicationId "$DOKPLOY_APPLICATION_ID" \
  --arg dockerImage "$image_reference" \
  '.applicationId == $applicationId
   and .sourceType == "docker"
   and .autoDeploy == false
   and .buildServerId == null
   and .dockerImage == $dockerImage' \
  <<<"$updated_application" >/dev/null; then
  printf 'Dokploy application update verification failed.\n' >&2
  exit 1
fi

prior_deployment_ids="$(dokploy_get "deployment.all?applicationId=${DOKPLOY_APPLICATION_ID}" \
  | jq --compact-output '[.[].deploymentId]')"

deploy_title="CI deploy ${SOURCE_COMMIT:0:12} (${IMAGE_DIGEST:7:12})"
deploy_payload="$(jq --null-input --compact-output \
  --arg applicationId "$DOKPLOY_APPLICATION_ID" \
  --arg title "$deploy_title" \
  '{applicationId: $applicationId, title: $title}')"

deploy_response="$(dokploy_post application.deploy "$deploy_payload")"
deployment_id="$(jq --raw-output '.deploymentId // empty' <<<"$deploy_response" 2>/dev/null || true)"

if [[ -z "$deployment_id" ]]; then
  for _ in $(seq 1 40); do
    deployment_id="$(dokploy_get "deployment.all?applicationId=${DOKPLOY_APPLICATION_ID}" \
      | jq --raw-output --argjson prior "$prior_deployment_ids" --arg title "$deploy_title" '
          map(select((.deploymentId as $id | ($prior | index($id)) == null) and .title == $title))
          | sort_by(.createdAt)
          | last
          | .deploymentId // empty
        ')"
    [[ -n "$deployment_id" ]] && break
    sleep 15
  done
fi

if [[ -z "$deployment_id" ]]; then
  printf 'Deployment was triggered for commit %s (%s) but no deployment record appeared.\n' \
    "${SOURCE_COMMIT:0:12}" "$IMAGE_DIGEST" >&2
  exit 1
fi

printf 'Tracking deployment %s for commit %s (%s)\n' \
  "$deployment_id" "${SOURCE_COMMIT:0:12}" "$IMAGE_DIGEST"

deployment_status=""
for _ in $(seq 1 60); do
  deployment_status="$(dokploy_get "deployment.all?applicationId=${DOKPLOY_APPLICATION_ID}" \
    | jq --raw-output --arg id "$deployment_id" '
        first(.[] | select(.deploymentId == $id) | .status) // empty
      ')"
  if [[ "$deployment_status" == "done" || "$deployment_status" == "error" || "$deployment_status" == "cancelled" ]]; then
    break
  fi
  sleep 15
done

if [[ "$deployment_status" != "done" ]]; then
  printf 'Deployment %s ended with status %s\n' "$deployment_id" "${deployment_status:-missing}" >&2
  exit 1
fi

printf 'Deployment %s completed (status=done) for %s\n' "$deployment_id" "$IMAGE_DIGEST"

health_url="${PUBLIC_URL%/}/actuator/health"
health_body_file="$(mktemp)"
trap 'rm -f "$health_body_file"' EXIT

for _ in $(seq 1 30); do
  http_status="$(curl --silent --show-error --connect-timeout 5 --max-time 15 \
    --output "$health_body_file" --write-out '%{http_code}' "$health_url" || true)"
  if [[ "$http_status" == "200" ]] && jq --exit-status '.status == "UP"' "$health_body_file" >/dev/null 2>&1; then
    printf 'Health check passed at %s (HTTP 200, status=UP)\n' "$health_url"
    exit 0
  fi
  if [[ "$ALLOW_ACCESS_RESTRICTED_HEALTH" == "true" && "$http_status" == "403" ]]; then
    app_status="$(dokploy_get "application.one?applicationId=${DOKPLOY_APPLICATION_ID}" \
      | jq --raw-output '.applicationStatus // empty')"
    if [[ "$app_status" == "done" ]]; then
      printf 'Endpoint %s enforced access control (HTTP 403) and applicationStatus=done\n' "$health_url"
      exit 0
    fi
  fi
  sleep 10
done

printf 'Health check failed at %s (last HTTP %s)\n' "$health_url" "${http_status:-unknown}" >&2
exit 1
