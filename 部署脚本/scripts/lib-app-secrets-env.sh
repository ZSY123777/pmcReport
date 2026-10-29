#!/usr/bin/env bash
# 加载 DEPLOY_DIR 下的 local-app-secrets.env（PVA_DB_PASSWORD / POI_DB_PASSWORD 等）
# 用法: source lib-app-secrets-env.sh && load_app_secrets_env "$DEPLOY_DIR"

load_app_secrets_env() {
  local deploy_dir="${1:-}"
  local f
  local loaded=0
  for f in \
    "${deploy_dir}/local-app-secrets.env" \
    "${deploy_dir}/scripts/local-app-secrets.env"
  do
    [[ -n "$deploy_dir" && -f "$f" ]] || continue
    while IFS= read -r line || [[ -n "$line" ]]; do
      line="${line//$'\r'/}"
      line="${line#"${line%%[![:space:]]*}"}"
      line="${line%"${line##*[![:space:]]}"}"
      [[ -z "$line" || "$line" == \#* ]] && continue
      [[ "$line" != *=* ]] && continue
      local key="${line%%=*}"
      local val="${line#*=}"
      key="${key%"${key##*[![:space:]]}"}"
      key="${key#"${key%%[![:space:]]*}"}"
      [[ -z "$key" ]] && continue
      [[ "$key" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || continue
      # 不能 export "KEY=val"（整段会被当成标识符；JDBC URL 含 ; 必炸）
      printf -v "$key" '%s' "$val"
      export "$key"
    done < "$f"
    echo "[secrets] loaded $f"
    loaded=1
    break
  done
  if [[ "$loaded" -eq 0 ]]; then
    echo "[secrets] warn: missing local-app-secrets.env under ${deploy_dir:-?} (DB password may be empty)"
    return 1
  fi
  return 0
}
