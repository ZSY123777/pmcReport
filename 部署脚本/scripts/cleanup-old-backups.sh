#!/usr/bin/env bash
# 独立清理：.rollback 最多保留 10 份最近旧文件。由启动脚本后台调用，自身不汇报。
KEEP="${1:-10}"
DIR="${2:-}"
[ -z "$DIR" ] && exit 0
[ -d "$DIR" ] || exit 0
case "$KEEP" in
  ''|*[!0-9]*) KEEP=10 ;;
esac
[ "$KEEP" -lt 1 ] && KEEP=10

i=0
# ls -1t：新的在前
while IFS= read -r name; do
  [ -z "$name" ] && continue
  i=$((i + 1))
  if [ "$i" -gt "$KEEP" ]; then
    rm -rf "$DIR/$name" >/dev/null 2>&1 || true
  fi
done <<EOF
$(ls -1t "$DIR" 2>/dev/null || true)
EOF
exit 0
