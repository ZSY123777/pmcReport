#!/usr/bin/env bash
# Pure Linux PVA BOM auto-fetch runtime env (same rules as Windows dev UNC pick:
# RD需求汇总*.xlsx, exclude *- DP*, latest mtime → bomCatalog import).
#
# Usage (after DEPLOY_DIR is known):
#   source "$SCRIPT_DIR/lib-pva-autofetch-env.sh"
#   load_pva_autofetch_config_vars "$CONFIG_FILE"
#   apply_pva_autofetch_env "$DEPLOY_DIR"

strip_cr_val() {
  printf '%s' "${1//$'\r'/}"
}

load_pva_autofetch_config_vars() {
  local config_file="${1:-}"
  if [[ -z "$config_file" || ! -f "$config_file" ]]; then
    return 0
  fi
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="$(strip_cr_val "$line")"
    line="${line%%#*}"
    line="${line#"${line%%[![:space:]]*}"}"
    line="${line%"${line##*[![:space:]]}"}"
    [[ -z "$line" || "$line" != *=* ]] && continue
    local key val
    key="$(strip_cr_val "${line%%=*}")"
    val="$(strip_cr_val "${line#*=}")"
    case "$key" in
      PVA_AUTO_FETCH_BOM_WATCH_DIR|PVA_AUTO_FETCH_BOM_PLAIN_DIR|PVA_BOM_DECRYPT_URL|PVA_BOM_HELPER_TOKEN|PVA_AUTO_FETCH_MAT_WATCH_DIR)
        export "$key=$val"
        ;;
    esac
  done < "$config_file"
}

apply_pva_autofetch_env() {
  local deploy_dir="${1:?deploy_dir required}"
  deploy_dir="$(strip_cr_val "$deploy_dir")"
  export PVA_SCRIPTS_DIR="${PVA_SCRIPTS_DIR:-$deploy_dir/scripts}"
  export PVA_AUTO_FETCH_BOM_WATCH_DIR="${PVA_AUTO_FETCH_BOM_WATCH_DIR:-/mnt/pmc_rd}"
  export PVA_AUTO_FETCH_MAT_WATCH_DIR="${PVA_AUTO_FETCH_MAT_WATCH_DIR:-/mnt/sap_master/08-研发部/物料组资料暂放/MC相关资料-26年/SAP相关数据}"
  export PVA_AUTO_FETCH_BOM_PLAIN_DIR="${PVA_AUTO_FETCH_BOM_PLAIN_DIR:-$deploy_dir/autofetch-inbox}"
  mkdir -p "$PVA_AUTO_FETCH_BOM_PLAIN_DIR" "$PVA_SCRIPTS_DIR"
}

log_pva_autofetch_env() {
  local tag="${1:-pva-autofetch}"
  echo "[$tag] PVA_AUTO_FETCH_BOM_PLAIN_DIR=${PVA_AUTO_FETCH_BOM_PLAIN_DIR:-}"
  echo "[$tag] PVA_AUTO_FETCH_BOM_WATCH_DIR=${PVA_AUTO_FETCH_BOM_WATCH_DIR:-}"
  echo "[$tag] PVA_AUTO_FETCH_MAT_WATCH_DIR=${PVA_AUTO_FETCH_MAT_WATCH_DIR:-}"
  if [[ -n "${PVA_BOM_DECRYPT_URL:-}" ]]; then
    echo "[$tag] PVA_BOM_DECRYPT_URL=${PVA_BOM_DECRYPT_URL}"
  fi
}
