#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
USER_AUTH="${USER_AUTH:-user1:pass}"
DATASET="${DATASET:-src/test/resources/golden-set.json}"
TMP_RESPONSE="$(mktemp)"
trap 'rm -f "$TMP_RESPONSE"' EXIT

metric_count() {
  local type="$1"
  curl -fsS "$BASE_URL/actuator/metrics/ai.tokens?tag=type:$type" 2>/dev/null |
    jq -r '.measurements[0].value // 0' || printf '0'
}

before_prompt="$(metric_count prompt)"
before_completion="$(metric_count completion)"
passed=0
source_passed=0
total="$(jq 'length' "$DATASET")"
total_seconds=0

printf '| ID | 키워드 | 출처 | 지연(s) |\n'
printf '|---|---:|---:|---:|\n'

while IFS= read -r encoded; do
  item="$(printf '%s' "$encoded" | base64 --decode)"
  id="$(jq -r '.id' <<<"$item")"
  question="$(jq -r '.question' <<<"$item")"
  source="$(jq -r '.source' <<<"$item")"
  body="$(jq -nc --arg question "$question" --arg sessionId "golden-$id-$(date +%s%N)" \
    '{question:$question,sessionId:$sessionId}')"

  elapsed="$(curl -sS -u "$USER_AUTH" -o "$TMP_RESPONSE" -w '%{time_total}' \
    -H 'Content-Type: application/json' -d "$body" "$BASE_URL/api/chat")"
  keyword_ok="$(jq --argjson item "$item" \
    '[ $item.keywords[] as $keyword | (.answer | contains($keyword)) ] | all' "$TMP_RESPONSE")"
  source_ok="$(jq --arg source "$source" \
    '[.sources[].document] | index($source) != null' "$TMP_RESPONSE")"

  [[ "$keyword_ok" == "true" ]] && passed=$((passed + 1))
  [[ "$source_ok" == "true" ]] && source_passed=$((source_passed + 1))
  total_seconds="$(awk -v total="$total_seconds" -v current="$elapsed" 'BEGIN { printf "%.6f", total + current }')"
  printf '| %s | %s | %s | %s |\n' "$id" "$keyword_ok" "$source_ok" "$elapsed"
done < <(jq -r '.[] | @base64' "$DATASET")

after_prompt="$(metric_count prompt)"
after_completion="$(metric_count completion)"
token_delta="$(awk -v ap="$after_prompt" -v bp="$before_prompt" -v ac="$after_completion" -v bc="$before_completion" \
  'BEGIN { printf "%.0f", (ap - bp) + (ac - bc) }')"
average_tokens="$(awk -v tokens="$token_delta" -v count="$total" 'BEGIN { printf "%.1f", tokens / count }')"
average_seconds="$(awk -v seconds="$total_seconds" -v count="$total" 'BEGIN { printf "%.3f", seconds / count }')"

printf '\n정답 키워드: %d/%d (%d%%)\n' "$passed" "$total" "$((passed * 100 / total))"
printf '출처 정확도: %d/%d (%d%%)\n' "$source_passed" "$total" "$((source_passed * 100 / total))"
printf '평균 지연: %ss\n' "$average_seconds"
printf '질문당 평균 토큰: %s (총 증가량 %s)\n' "$average_tokens" "$token_delta"

[[ "$passed" -ge 8 && "$source_passed" -ge 8 ]]
