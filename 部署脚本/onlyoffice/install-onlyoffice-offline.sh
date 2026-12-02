#!/usr/bin/env bash
# =============================================================
# ONLYOFFICE 离线安装脚本（Ubuntu 22.04 jammy / x86_64）
#
# 前提：服务器无外网。离线包由 Windows 端 crane 生成：
#       onlyoffice-offline-bundle.tar.gz
#          ├── onlyoffice-7.5.1.tar.gz   镜像（docker load 可直接导入）
#          ├── docker-deb/               Docker 离线安装包
#          └── install-onlyoffice-offline.sh
#
# 用法：
#   sudo bash install-onlyoffice-offline.sh [端口]
#   默认端口 19000
#   ⚠️ 不要用 8081/8082/8091/18080/18081 —— 这些是本项目自己在用的端口
#
# 目录约定（重要）：
#   /home/l/onlyoffice-offline-bundle.tar.gz   仅作「传输落地」，装完可删
#   /opt/onlyoffice/                           正式安装目录（解压+持久化数据）
#   Docker 数据在 /var/lib/docker（系统目录，不在家目录）
#   容器内数据卷 → /opt/onlyoffice/data
#
# 端口建议：先 `sudo ss -lntp | grep ':端口'` 确认空闲。
# =============================================================
set -euo pipefail

# 传输包默认在 /home/l，但允许覆盖
BUNDLE="${BUNDLE:-/home/l/onlyoffice-offline-bundle.tar.gz}"
# 正式安装根目录（不要放家目录）
INSTALL_ROOT="${INSTALL_ROOT:-/opt/onlyoffice}"
WORK="${WORK:-${INSTALL_ROOT}/pkg}"
IMAGE_TAR="onlyoffice-7.5.1.tar.gz"
IMAGE_TAG="onlyoffice/documentserver:7.5.1"
PORT="${1:-19000}"
# 是否允许外网访问（0.0.0.0 = 允许局域网，127.0.0.1 = 仅本机）
BIND="${BIND:-0.0.0.0}"

log() { echo -e "\n\033[1;36m==> $*\033[0m"; }
die() { echo -e "\n\033[1;31mERROR: $*\033[0m" >&2; exit 1; }

[[ -f "$BUNDLE" ]] || die "找不到 $BUNDLE，请先把离线包传上来（默认 /home/l/）"

log "端口: ${PORT}  监听: ${BIND}"
log "安装目录: ${INSTALL_ROOT}"
if ss -lnt 2>/dev/null | awk '{print $4}' | grep -qE "[:.]${PORT}$"; then
    die "端口 ${PORT} 已被占用，请换一个：sudo bash $0 19000"
fi

log "1/6 解压离线包到 ${WORK}（约 3GB，视磁盘速度 1-3 分钟）"
sudo mkdir -p "$WORK" "${INSTALL_ROOT}/data" "${INSTALL_ROOT}/logs"

# 已解压过就跳过，避免重复解压 1.1GB
if [[ -f "${WORK}/${IMAGE_TAR}" && -d "${WORK}/docker-deb" ]]; then
    echo "  已解压，跳过（${WORK}/${IMAGE_TAR} 存在）"
else
    # 自动识别包格式：本包可能是 tar（未压缩）也可能是 tar.gz，用魔数判断
    if [[ "$(head -c 2 "$BUNDLE" | od -An -tx1 | tr -d ' \n')" == "1f8b" ]]; then
        echo "  检测到 gzip 压缩包"
        sudo tar -xzpf "$BUNDLE" -C "$WORK" --exclude='install-onlyoffice-offline.sh'
    else
        echo "  检测到未压缩 tar 包"
        sudo tar -xpf "$BUNDLE" -C "$WORK" --exclude='install-onlyoffice-offline.sh'
    fi
fi
sudo ls -lh "$WORK"

log "2/6 检查 / 安装 Docker"
if command -v docker >/dev/null 2>&1 && docker info >/dev/null 2>&1; then
    echo "Docker 已就绪：$(docker --version)"
else
    log "离线安装 Docker（本地 deb，不联网）"
    cd "$WORK"
    # dpkg 顺序有依赖：containerd.io -> cli -> buildx/compose -> ce
    for pkg in containerd.io docker-ce-cli docker-buildx-plugin docker-compose-plugin docker-ce; do
        f=$(ls docker-deb/${pkg}_*.deb 2>/dev/null | head -1 || true)
        if [[ -n "$f" ]]; then
            echo "  安装 $f"
            sudo dpkg -i "$f" || sudo apt-get -f install -y || die "安装 $pkg 失败"
        else
            echo "  跳过（无 $pkg 包）"
        fi
    done
    sudo systemctl enable --now docker
    sudo systemctl is-active docker >/dev/null || die "docker 服务未启动"
    echo "Docker 安装完成：$(docker --version)"
fi

log "3/6 导入 ONLYOFFICE 镜像（约 2-4 分钟）"
if docker image inspect "$IMAGE_TAG" >/dev/null 2>&1; then
    echo "镜像已存在，跳过导入"
else
    gunzip -c "$WORK/$IMAGE_TAR" | docker load
fi
docker image inspect "$IMAGE_TAG" >/dev/null 2>&1 || die "镜像导入失败"

log "4/6 启动容器（端口 ${PORT}，数据持久化到 ${INSTALL_ROOT}/data）"
sudo docker rm -f onlyoffice >/dev/null 2>&1 || true
sudo docker run -d --restart=always \
    --name onlyoffice \
    -p "${BIND}:${PORT}:80" \
    -v "${INSTALL_ROOT}/data:/var/www/onlyoffice/Data" \
    -v "${INSTALL_ROOT}/logs:/var/log/onlyoffice" \
    -e JWT_ENABLED=false \
    -e WOPI_ENABLED=true \
    --ulimit nofile=65535:65535 \
    "$IMAGE_TAG"

log "5/6 等待就绪（最多 180 秒，首次启动较慢）"
ok=0
for i in $(seq 1 60); do
    if curl -sf "http://127.0.0.1:${PORT}/welcome/" >/dev/null 2>&1; then
        ok=1
        break
    fi
    sleep 3
    printf "."
done
echo
if [[ "$ok" != "1" ]]; then
    echo "未就绪，容器日志："
    sudo docker logs --tail 80 onlyoffice
    die "ONLYOFFICE 启动超时"
fi

# ── 关键：允许 DS 访问内网 IP ──────────────────────────────────
# ONLYOFFICE 7.x 起内置 request-filtering-agent 做 SSRF 防护，
# **默认拒绝访问任何私有 IP**。本系统 DS 与业务服务都在内网，
# 不加这项配置，编辑器会一直报 {"errorCode":-4,"errorDescription":"下载失败"}，
# DS 日志里能看到：
#   Error: DNS lookup 10.x.x.x is not allowed. Because, It is private IP address.
# 这段必须保留，否则线上无法打开文档。
log "5.5/6 允许访问内网 IP（request-filtering-agent）"
sudo docker exec onlyoffice cat /etc/onlyoffice/documentserver/local.json > /tmp/ds-local.json
python3 - "$@" <<'PY' 2>/dev/null || true
import json, sys
p = '/tmp/ds-local.json'
with open(p, 'r', encoding='utf-8') as f:
    d = json.load(f)
co = d.setdefault('services', {}).setdefault('CoAuthoring', {})
co['request-filtering-agent'] = {
    'allowPrivateIPAddress': True,
    'allowMetaIPAddress': True,
}
with open(p, 'w', encoding='utf-8') as f:
    json.dump(d, f, indent=2, ensure_ascii=False)
print('patched')
PY
if [[ -s /tmp/ds-local.json ]] && grep -q allowPrivateIPAddress /tmp/ds-local.json; then
    sudo docker cp /tmp/ds-local.json onlyoffice:/etc/onlyoffice/documentserver/local.json
    sudo docker restart onlyoffice
    echo "  已写入并重启容器"
    ok=0
    for i in $(seq 1 40); do
        if curl -sf "http://127.0.0.1:${PORT}/welcome/" >/dev/null 2>&1; then
            ok=1
            break
        fi
        sleep 3
        printf "."
    done
    echo
    [[ "$ok" == "1" ]] || die "重启后未就绪，请查看 docker logs onlyoffice"
else
    echo "  ⚠ 自动写入失败，请手动执行："
    echo "     sudo docker exec onlyoffice cat /etc/onlyoffice/documentserver/local.json"
    echo "     在 services.CoAuthoring 下加："
    echo '       "request-filtering-agent": { "allowPrivateIPAddress": true, "allowMetaIPAddress": true }'
    echo "     然后 sudo docker restart onlyoffice"
fi

log "6/6 完成"
IP=$(hostname -I | awk '{print $1}')
echo "============================================================"
echo " ONLYOFFICE 已就绪"
echo " 本机:     http://127.0.0.1:${PORT}/welcome/"
echo " 编辑器JS: http://127.0.0.1:${PORT}/web-apps/apps/api/documents/api.js"
echo
echo " 生产接入（推荐）：浏览器只访问 nginx 80，由 nginx 把 DS 根路径资源"
echo "   （/web-apps/ /sdkjs/ /doc/ /coauthoring/ …）反代到 127.0.0.1:${PORT}。"
echo "   采购能访问 :${PORT} 时：ONLYOFFICE_SERVER_URL=http://<服务器IP>:${PORT}"
echo "   仅当 nginx 已反代 /web-apps/ 等到 ${PORT} 时，才可设 ONLYOFFICE_SERVER_URL=http://<服务器IP>（不带端口）"
echo "   这样用户电脑不必单独放行 ${PORT}。见 部署脚本/scripts/nginx-ubuntu.conf"
echo
echo " 若暂时直连 DS（需要放行 ${PORT}）："
echo "   sudo ufw allow ${PORT}/tcp"
echo "   ONLYOFFICE_SERVER_URL=http://${IP}:${PORT}"
echo "============================================================"
echo
echo " 常用命令："
echo "   sudo docker ps --filter name=onlyoffice"
echo "   sudo docker logs -f onlyoffice"
echo "   sudo docker restart onlyoffice"
echo "   sudo docker stop onlyoffice && sudo docker rm onlyoffice"
