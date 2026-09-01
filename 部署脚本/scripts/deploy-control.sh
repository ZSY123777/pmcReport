#!/usr/bin/env bash
# 部署版本中控：list / status / activate / rollback / register
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
AGENT_DIR="${AGENT_DIR:-/home/l/local/desktop-agent}"
RELEASES_DIR="$DEPLOY_DIR/releases"
ACTIVE_FILE="$DEPLOY_DIR/active-version.txt"
LAST_OK_FILE="$DEPLOY_DIR/last-success-version.txt"
JOBS_FILE="$DEPLOY_DIR/deploy-jobs.json"
MANIFEST_LIVE="$DEPLOY_DIR/deploy.version.json"
LABELS_FILE="$DEPLOY_DIR/deploy-version-labels.json"
CONFIG_FILE="${CONFIG_FILE:-$DEPLOY_DIR/deploy.config}"

log() { echo "[deploy-control] $*"; }

strip_cr() { printf '%s' "${1//$'\r'/}"; }

load_paths_from_config() {
  [[ -f "$CONFIG_FILE" ]] || return 0
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="$(strip_cr "$line")"
    line="${line%%#*}"
    line="${line#"${line%%[![:space:]]*}"}"
    line="${line%"${line##*[![:space:]]}"}"
    [[ -z "$line" || "$line" != *=* ]] && continue
    key="$(strip_cr "${line%%=*}")"
    val="$(strip_cr "${line#*=}")"
    case "$key" in
      REMOTE_DIR) DEPLOY_DIR="$(strip_cr "$val")" ;;
      REMOTE_AGENT_DIR) AGENT_DIR="$(strip_cr "$val")" ;;
    esac
  done < "$CONFIG_FILE"
  RELEASES_DIR="$DEPLOY_DIR/releases"
  ACTIVE_FILE="$DEPLOY_DIR/active-version.txt"
  LAST_OK_FILE="$DEPLOY_DIR/last-success-version.txt"
  JOBS_FILE="$DEPLOY_DIR/deploy-jobs.json"
  MANIFEST_LIVE="$DEPLOY_DIR/deploy.version.json"
}

load_paths_from_config

read_active_version() {
  if [[ -f "$ACTIVE_FILE" ]]; then
    strip_cr "$(cat "$ACTIVE_FILE" 2>/dev/null || true)"
  else
    echo ""
  fi
}

read_last_success_version() {
  if [[ -f "$LAST_OK_FILE" ]]; then
    strip_cr "$(cat "$LAST_OK_FILE" 2>/dev/null || true)"
  else
    echo ""
  fi
}

validate_version_id() {
  local v="$1"
  if [[ ! "$v" =~ ^([1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])[0-9]{3}$ ]]; then
    log "ERROR: 非法版本号: $v（格式：月+日+001，如 831001）"
    exit 1
  fi
}

append_job() {
  local action="$1" version="$2" status="$3" operator="${4:-}" msg="${5:-}"
  mkdir -p "$DEPLOY_DIR"
  python3 - "$JOBS_FILE" "$action" "$version" "$status" "$operator" "$msg" <<'PY'
import json, sys, datetime
from pathlib import Path
path, action, version, status, operator, msg = sys.argv[1:7]
jobs = []
p = Path(path)
if p.is_file():
    try:
        jobs = json.loads(p.read_text(encoding='utf-8'))
        if not isinstance(jobs, list):
            jobs = []
    except Exception:
        jobs = []
entry = {
    "id": datetime.datetime.now().strftime("%Y%m%d%H%M%S%f"),
    "action": action,
    "version": version,
    "status": status,
    "operator": operator or "",
    "message": msg or "",
    "at": datetime.datetime.now().astimezone().isoformat(timespec='seconds'),
}
jobs.insert(0, entry)
jobs = jobs[:80]
p.write_text(json.dumps(jobs, ensure_ascii=False, indent=2) + "\n", encoding='utf-8')
print(entry["id"])
PY
}

cmd_list() {
  python3 - "$DEPLOY_DIR" "$AGENT_DIR" <<'PY'
import json, sys
from pathlib import Path
deploy_dir, agent_dir = Path(sys.argv[1]), Path(sys.argv[2])
releases = deploy_dir / 'releases'
active = (deploy_dir / 'active-version.txt').read_text(encoding='utf-8').strip() if (deploy_dir / 'active-version.txt').is_file() else ''
last_ok = (deploy_dir / 'last-success-version.txt').read_text(encoding='utf-8').strip() if (deploy_dir / 'last-success-version.txt').is_file() else ''
labels = {}
lf = deploy_dir / 'deploy-version-labels.json'
if lf.is_file():
    try:
        labels = json.loads(lf.read_text(encoding='utf-8'))
    except Exception:
        labels = {}
items = []
if releases.is_dir():
    for d in sorted(releases.iterdir(), key=lambda p: p.name, reverse=True):
        if not d.is_dir():
            continue
        mf = d / 'manifest.json'
        meta = {}
        if mf.is_file():
            try:
                meta = json.loads(mf.read_text(encoding='utf-8'))
            except Exception:
                meta = {}
        lab = labels.get(d.name) or {}
        mark_status = lab.get('status', '') if isinstance(lab, dict) else ''
        items.append({
            'version': d.name,
            'builtAt': meta.get('builtAt', ''),
            'gitCommit': meta.get('gitCommit', ''),
            'builtBy': meta.get('builtBy', ''),
            'hasAgent': (d / 'desktop-agent.tgz').is_file(),
            'hasFrontend': (d / 'dist.zip').is_file(),
            'hasBackend': any(p.suffix == '.jar' for p in d.glob('*.jar')),
            'isActive': d.name == active,
            'isLastSuccess': d.name == last_ok,
            'markStatus': mark_status,
        })
jobs = []
jf = deploy_dir / 'deploy-jobs.json'
if jf.is_file():
    try:
        jobs = json.loads(jf.read_text(encoding='utf-8'))
    except Exception:
        jobs = []
agent_ver = {}
av = Path(agent_dir) / 'DEPLOY_VERSION.json'
if av.is_file():
    try:
        agent_ver = json.loads(av.read_text(encoding='utf-8'))
    except Exception:
        agent_ver = {}
print(json.dumps({
    'activeVersion': active,
    'lastSuccessVersion': last_ok,
    'releases': items,
    'recentJobs': jobs[:20],
    'agentDeployVersion': agent_ver,
}, ensure_ascii=False))
PY
}

cmd_status() {
  python3 - "$DEPLOY_DIR" "$AGENT_DIR" <<'PY'
import json, subprocess, sys
from pathlib import Path
deploy_dir, agent_dir = Path(sys.argv[1]), Path(sys.argv[2])

def curl_json(url):
    try:
        out = subprocess.check_output(['curl', '-sf', url], stderr=subprocess.DEVNULL, timeout=5)
        return json.loads(out.decode('utf-8'))
    except Exception as e:
        return {'ok': False, 'error': str(e)}

active = (deploy_dir / 'active-version.txt').read_text(encoding='utf-8').strip() if (deploy_dir / 'active-version.txt').is_file() else ''
last_ok = (deploy_dir / 'last-success-version.txt').read_text(encoding='utf-8').strip() if (deploy_dir / 'last-success-version.txt').is_file() else ''
manifest = {}
mf = deploy_dir / 'deploy.version.json'
if mf.is_file():
    try:
        manifest = json.loads(mf.read_text(encoding='utf-8'))
    except Exception:
        manifest = {}
print(json.dumps({
    'activeVersion': active,
    'lastSuccessVersion': last_ok,
    'manifest': manifest,
    'agentHealth': curl_json('http://127.0.0.1:18081/health'),
    'executorHealth': curl_json('http://127.0.0.1:18080/health'),
}, ensure_ascii=False))
PY
}

cmd_register() {
  local version="$1" operator="${2:-}" note="${3:-}"
  validate_version_id "$version"
  local rel="$RELEASES_DIR/$version"
  if [[ ! -f "$rel/manifest.json" ]]; then
    log "ERROR: 未找到 $rel/manifest.json"
    exit 1
  fi
  cp -f "$rel/manifest.json" "$MANIFEST_LIVE"
  printf '%s\n' "$version" >"$ACTIVE_FILE"
  cmd_mark_success "$version" "$operator"
  append_job "register" "$version" "ok" "$operator" "$note"
  prune_old_releases "$operator"
  log "已登记版本 $version"
}

prune_old_releases() {
  local operator="${1:-}"
  DEPLOY_DIR="$DEPLOY_DIR" RELEASES_DIR="$RELEASES_DIR" ACTIVE_FILE="$ACTIVE_FILE" \
  LAST_OK_FILE="$LAST_OK_FILE" LABELS_FILE="$LABELS_FILE" JOBS_FILE="$JOBS_FILE" \
  DEPLOY_RETENTION_COUNT="${DEPLOY_RETENTION_COUNT:-10}" PRUNE_OPERATOR="$operator" \
  python3 - <<'PY'
import json
import os
import shutil
from pathlib import Path

deploy_dir = Path(os.environ["DEPLOY_DIR"])
releases = Path(os.environ["RELEASES_DIR"])
labels_file = Path(os.environ["LABELS_FILE"])
active_file = Path(os.environ["ACTIVE_FILE"])
last_ok_file = Path(os.environ["LAST_OK_FILE"])
jobs_file = Path(os.environ["JOBS_FILE"])
operator = os.environ.get("PRUNE_OPERATOR", "")

try:
    keep = max(1, int(os.environ.get("DEPLOY_RETENTION_COUNT", "10")))
except ValueError:
    keep = 10

if not releases.is_dir():
    raise SystemExit(0)

def read_text(path: Path) -> str:
    if not path.is_file():
        return ""
    return path.read_text(encoding="utf-8").strip()

protect = set()
for path in (active_file, last_ok_file):
    val = read_text(path)
    if val:
        protect.add(val)

rows = []
for child in releases.iterdir():
    if not child.is_dir():
        continue
    sort_key = ""
    mf = child / "manifest.json"
    if mf.is_file():
        try:
            sort_key = json.loads(mf.read_text(encoding="utf-8")).get("builtAt") or ""
        except Exception:
            sort_key = ""
    if not sort_key:
        sort_key = str(child.stat().st_mtime)
    rows.append((sort_key, child.name, child))

rows.sort(key=lambda x: x[0], reverse=True)
keep_set = {name for _, name, _ in rows[:keep]}
keep_set.update(protect)

removed = []
for _, name, path in rows:
    if name in keep_set:
        continue
    shutil.rmtree(path, ignore_errors=True)
    removed.append(name)

if not removed:
    raise SystemExit(0)

if labels_file.is_file():
    try:
        labels = json.loads(labels_file.read_text(encoding="utf-8"))
        if isinstance(labels, dict):
            changed = False
            for ver in removed:
                if ver in labels:
                    del labels[ver]
                    changed = True
            if changed:
                labels_file.write_text(json.dumps(labels, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    except Exception:
        pass

entry = {
    "id": __import__("datetime").datetime.now().strftime("%Y%m%d%H%M%S%f"),
    "action": "prune",
    "version": "",
    "status": "ok",
    "operator": operator,
    "message": "removed: " + ", ".join(removed),
    "at": __import__("datetime").datetime.now().isoformat(),
}
jobs = []
if jobs_file.is_file():
    try:
        jobs = json.loads(jobs_file.read_text(encoding="utf-8"))
        if not isinstance(jobs, list):
            jobs = []
    except Exception:
        jobs = []
jobs.insert(0, entry)
jobs = jobs[:80]
jobs_file.parent.mkdir(parents=True, exist_ok=True)
jobs_file.write_text(json.dumps(jobs, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("[deploy-control] pruned:", ", ".join(removed))
PY
}

cmd_activate() {
  local version="$1" agent_only="${2:-0}" operator="${3:-}"
  validate_version_id "$version"
  local rel="$RELEASES_DIR/$version"
  if [[ ! -d "$rel" ]]; then
    log "ERROR: 版本目录不存在: $rel"
    exit 1
  fi
  local job_id
  job_id="$(append_job "activate" "$version" "running" "$operator" "")"
  log "开始激活版本 $version (agent_only=$agent_only) job=$job_id"

  local remote_parent
  remote_parent="$(dirname "$AGENT_DIR")"
  if [[ -f "$rel/desktop-agent.tgz" ]]; then
    mkdir -p "$remote_parent" "$AGENT_DIR/data"
    tar -xzf "$rel/desktop-agent.tgz" -C "$remote_parent"
    chmod +x "$AGENT_DIR/run.py" "$AGENT_DIR/scripts/ubuntu/"*.sh 2>/dev/null || true
    log "agent 已解压"
  fi

  if [[ "$agent_only" == "1" ]]; then
    if [[ -f "$AGENT_DIR/scripts/ubuntu/start.sh" ]]; then
      cd "$AGENT_DIR"
      python3 "$AGENT_DIR/run.py" stop || true
      bash "$AGENT_DIR/scripts/ubuntu/start.sh"
    fi
  else
    [[ -f "$rel/dist.zip" ]] && cp -f "$rel/dist.zip" "$DEPLOY_DIR/dist.zip"
    local jar_name="${BACKEND_JAR_NAME:-poi-service.jar}"
    if [[ -f "$rel/$jar_name" ]]; then
      mkdir -p "$DEPLOY_DIR/jar"
      cp -f "$rel/$jar_name" "$DEPLOY_DIR/jar/${jar_name}.new"
    fi
    [[ -f "$rel/manifest.json" ]] && cp -f "$rel/manifest.json" "$MANIFEST_LIVE"
    DEPLOY_DIR="$DEPLOY_DIR" AGENT_DIR="$AGENT_DIR" DEPLOY_VERSION="$version" \
      BACKEND_JAR_NEW_PATH="$DEPLOY_DIR/jar/${jar_name}.new" \
      bash "$DEPLOY_DIR/deploy.sh"
  fi

  printf '%s\n' "$version" >"$ACTIVE_FILE"
  append_job "activate" "$version" "ok" "$operator" "completed"
  log "激活完成: $version"
}

cmd_mark_success() {
  local version="${1:-}" operator="${2:-}"
  if [[ -z "$version" ]]; then
    version="$(read_active_version)"
  fi
  if [[ -z "$version" ]]; then
    log "warn: 无版本可标记"
    return 0
  fi
  validate_version_id "$version"
  [[ -d "$RELEASES_DIR/$version" ]] || { log "ERROR: 版本不存在: $version"; exit 1; }
  printf '%s\n' "$version" >"$LAST_OK_FILE"
  python3 - "$LABELS_FILE" "$version" "success" "$operator" <<'PY'
import json, sys, datetime
from pathlib import Path
path, version, status, operator = sys.argv[1:5]
labels = {}
p = Path(path)
if p.is_file():
    try:
        labels = json.loads(p.read_text(encoding='utf-8'))
    except Exception:
        labels = {}
labels[version] = {
    'status': status,
    'operator': operator or '',
    'at': datetime.datetime.now().astimezone().isoformat(timespec='seconds'),
}
p.parent.mkdir(parents=True, exist_ok=True)
p.write_text(json.dumps(labels, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
PY
  append_job "mark-success" "$version" "ok" "$operator" ""
  log "已标记成功: $version"
}

cmd_mark_failed() {
  local version="${1:-}" operator="${2:-}"
  [[ -n "$version" ]] || { log "ERROR: version 不能为空"; exit 1; }
  validate_version_id "$version"
  [[ -d "$RELEASES_DIR/$version" ]] || { log "ERROR: 版本不存在: $version"; exit 1; }
  python3 - "$LABELS_FILE" "$version" "failed" "$operator" <<'PY'
import json, sys, datetime
from pathlib import Path
path, version, status, operator = sys.argv[1:5]
labels = {}
p = Path(path)
if p.is_file():
    try:
        labels = json.loads(p.read_text(encoding='utf-8'))
    except Exception:
        labels = {}
labels[version] = {
    'status': status,
    'operator': operator or '',
    'at': datetime.datetime.now().astimezone().isoformat(timespec='seconds'),
}
p.parent.mkdir(parents=True, exist_ok=True)
p.write_text(json.dumps(labels, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
PY
  if [[ "$(read_last_success_version)" == "$version" ]]; then
    : >"$LAST_OK_FILE"
  fi
  append_job "mark-failed" "$version" "ok" "$operator" ""
  log "已标记失败: $version"
}

cmd_delete() {
  local version="${1:-}" operator="${2:-}"
  [[ -n "$version" ]] || { log "ERROR: version 不能为空"; exit 1; }
  validate_version_id "$version"
  local rel="$RELEASES_DIR/$version"
  [[ -d "$rel" ]] || { log "ERROR: 版本不存在: $version"; exit 1; }
  rm -rf "$rel"
  python3 - "$LABELS_FILE" "$version" <<'PY'
import json, sys
from pathlib import Path
path, version = sys.argv[1:3]
p = Path(path)
if not p.is_file():
    raise SystemExit(0)
try:
    labels = json.loads(p.read_text(encoding='utf-8'))
except Exception:
    labels = {}
if version in labels:
    del labels[version]
    p.write_text(json.dumps(labels, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
PY
  if [[ "$(read_active_version)" == "$version" ]]; then : >"$ACTIVE_FILE"; fi
  if [[ "$(read_last_success_version)" == "$version" ]]; then : >"$LAST_OK_FILE"; fi
  append_job "delete" "$version" "ok" "$operator" ""
  log "已删除版本: $version"
}

cmd_rollback() {
  local operator="${1:-}"
  local version
  version="$(read_last_success_version)"
  if [[ -z "$version" ]]; then
    log "ERROR: 无 last-success-version"
    exit 1
  fi
  log "回滚到上次成功版本: $version"
  cmd_activate "$version" "0" "$operator"
}

usage() {
  cat <<EOF
用法:
  deploy-control.sh list
  deploy-control.sh status
  deploy-control.sh register <version> [operator] [note]
  deploy-control.sh activate <version> [--agent-only] [operator]
  deploy-control.sh rollback-last-success [operator]
  deploy-control.sh mark-success [version] [operator]
  deploy-control.sh mark-failed <version> [operator]
  deploy-control.sh delete <version> [operator]
EOF
}

main() {
  local cmd="${1:-}"
  shift || true
  case "$cmd" in
    list) cmd_list ;;
    status) cmd_status ;;
    register)
      cmd_register "${1:-}" "${2:-}" "${3:-}"
      ;;
    activate)
      local ver="${1:-}" agent_only=0 op=""
      shift || true
      [[ -z "$ver" ]] && { usage; exit 1; }
      while [[ $# -gt 0 ]]; do
        case "$1" in
          --agent-only) agent_only=1 ;;
          *) op="$1" ;;
        esac
        shift || true
      done
      cmd_activate "$ver" "$agent_only" "$op"
      ;;
    rollback-last-success)
      cmd_rollback "${1:-}"
      ;;
    mark-success)
      cmd_mark_success "${1:-}" "${2:-}"
      ;;
    mark-failed)
      cmd_mark_failed "${1:-}" "${2:-}"
      ;;
    delete)
      cmd_delete "${1:-}" "${2:-}"
      ;;
    *)
      usage
      exit 1
      ;;
  esac
}

main "$@"
