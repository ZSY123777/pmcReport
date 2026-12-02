#!/usr/bin/env bash
# =============================================================
# 在「能上网的机器」上执行，生成 ONLYOFFICE 离线安装包
#
# 环境要求：
#   - Linux x86_64（Ubuntu/Debian 系最佳，其他发行版也行）
#   - 已安装 docker（能 docker pull）
#   - 至少 10GB 空闲磁盘
#
# 用法：
#   bash make-onlyoffice-bundle.sh
#
# 产出：onlyoffice-offline-bundle.tar.gz（约 2.5-3GB）
#       把这个文件拷到服务器 /home/l/ 下即可
# =============================================================
set -euo pipefail

OO_VERSION="${OO_VERSION:-7.5.1}"
IMAGE="onlyoffice/documentserver:${OO_VERSION}"
OUT_DIR="$(pwd)/oo-offline"
BUNDLE="onlyoffice-offline-bundle.tar.gz"
# 镜像源：Docker Hub 直连失败时自动回退到国内镜像站
MIRRORS="${MIRRORS:-docker.io docker.m.daocloud.io dockerpull.org docker.1panel.live}"
# 服务器是 Ubuntu 22.04 jammy
UBUNTU_CODENAME="jammy"
ARCH="amd64"
DOCKER_VER="24.0.9"
DOCKER_REV="1~ubuntu.22.04~jammy"
POOL="https://download.docker.com/linux/ubuntu/dists/${UBUNTU_CODENAME}/pool/stable/${ARCH}"

log() { echo -e "\n\033[1;36m==> $*\033[0m"; }
die() { echo -e "\n\033[1;31mERROR: $*\033[0m" >&2; exit 1; }

command -v docker >/dev/null 2>&1 || die "本机没有 docker，无法拉镜像"
docker info >/dev/null 2>&1 || die "docker 未运行（请先启动 docker 服务）"

mkdir -p "$OUT_DIR"/docker-deb
cd "$OUT_DIR"

log "1/4 拉取 ONLYOFFICE 镜像（约 2-3GB 下载，逐个镜像源尝试）"
PULLED=""
for m in $MIRRORS; do
    if [[ "$m" == "docker.io" ]]; then
        SRC="$IMAGE"
    else
        SRC="${m}/onlyoffice/documentserver:${OO_VERSION}"
    fi
    echo "  尝试镜像源: $SRC"
    if docker pull "$SRC"; then
        # 统一改成官方 tag，服务器端脚本只认这个
        docker tag "$SRC" "$IMAGE"
        PULLED="$SRC"
        echo "  拉取成功: $PULLED"
        break
    fi
    echo "  该源失败，换下一个"
done
[[ -n "$PULLED" ]] || die "所有镜像源都拉取失败，请检查网络或手动 docker pull"

log "2/4 导出镜像为 tar.gz"
TARBALL="${OUT_DIR}/onlyoffice-${OO_VERSION}.tar.gz"
if [[ -f "$TARBALL" ]]; then
    echo "已存在 $(ls -lh "$TARBALL" | awk '{print $5}')，跳过导出（删除该文件可重新导出）"
else
    docker save "$IMAGE" | gzip -1 > "$TARBALL"
fi
ls -lh "$TARBALL"

log "3/4 下载 Docker 安装包（离线装 Docker 用）"
cd "$OUT_DIR/docker-deb"
download() {
    local name="$1"
    if [[ -f "$name" ]]; then
        echo "  已存在 $name"
        return
    fi
    echo "  下载 $name"
    curl -fL --retry 3 -o "$name" "${POOL}/${name}" || die "下载失败：$name"
}
download "containerd.io_1.6.28-1_amd64.deb"
download "docker-ce-cli_${DOCKER_VER}-1${DOCKER_REV}_${ARCH}.deb"
download "docker-buildx-plugin_0.12.1-1${DOCKER_REV}_${ARCH}.deb"
download "docker-compose-plugin_2.24.2-1${DOCKER_REV}_${ARCH}.deb"
download "docker-ce_${DOCKER_VER}-1${DOCKER_REV}_${ARCH}.deb"
cd "$OUT_DIR"

log "4/4 打包"
cd "$OUT_DIR"
tar -czf "../${BUNDLE}" "onlyoffice-${OO_VERSION}.tar.gz" docker-deb
cd ..
ls -lh "$BUNDLE"

echo
echo "============================================================"
echo " 完成：$(pwd)/${BUNDLE}"
echo
echo " 下一步："
echo "   1) 把 ${BUNDLE} 拷到服务器 /home/l/"
echo "   2) 把 install-onlyoffice-offline.sh 也拷到 /home/l/"
echo "   3) 在服务器执行：bash /home/l/install-onlyoffice-offline.sh"
echo "============================================================"