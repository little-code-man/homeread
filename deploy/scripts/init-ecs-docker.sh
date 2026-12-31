#!/usr/bin/env bash
set -euo pipefail

echo "=== 1. Ensure 2GB Swap on 2C2G ECS ==="
if ! swapon --show | grep -q '/swapfile'; then
  if [ ! -f /swapfile ]; then
    fallocate -l 2G /swapfile || dd if=/dev/zero of=/swapfile bs=1M count=2048
    chmod 600 /swapfile
    mkswap /swapfile
  fi
  swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
  sysctl -w vm.swappiness=20 >/dev/null
  echo 'vm.swappiness=20' > /etc/sysctl.d/99-homeread.conf
fi
free -h

echo "=== 2. Install Docker & Docker Compose v2 ==="
if ! command -v docker >/dev/null 2>&1; then
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -y
  apt-get install -y docker.io docker-compose-v2 ca-certificates curl
fi
systemctl enable --now docker

echo "=== 3. Configure Docker Daemon (log rotation + China mirrors) ==="
mkdir -p /etc/docker
cat > /etc/docker/daemon.json <<'EOF'
{
  "log-driver": "json-file",
  "log-opts": {
    "max-size": "20m",
    "max-file": "3"
  },
  "registry-mirrors": [
    "https://docker.m.daocloud.io",
    "https://docker.1ms.run",
    "https://docker.xuanyuan.me"
  ]
}
EOF
systemctl restart docker
docker --version
docker compose version

echo "=== 4. Prepare /data/homeread directories ==="
mkdir -p /data/homeread/mysql /data/homeread/conf /data/homeread/logs \
         /data/homeread/storage/books /data/homeread/storage/covers \
         /data/homeread/storage/apks /data/homeread/storage/tmp

echo "=== 5. Pull mysql:8.0 image (with China mirror fallback) ==="
if ! docker image inspect mysql:8.0 >/dev/null 2>&1; then
  if docker pull mysql:8.0; then
    echo "Pulled mysql:8.0 directly/via mirror"
  else
    PULLED=0
    for MIRROR_IMG in \
      "m.daocloud.io/docker.io/library/mysql:8.0" \
      "docker.1ms.run/library/mysql:8.0" \
      "docker.xuanyuan.me/library/mysql:8.0" \
      "swr.cn-north-4.myhuaweicloud.com/ddn-k8s/docker.io/mysql:8.0"
    do
      echo "Trying fallback mirror: $MIRROR_IMG"
      if docker pull "$MIRROR_IMG"; then
        docker tag "$MIRROR_IMG" mysql:8.0
        PULLED=1
        break
      fi
    done
    if [ "$PULLED" -ne 1 ]; then
      echo "ERROR: Unable to pull mysql:8.0 from any mirror"
      exit 1
    fi
  fi
fi

echo "ECS_DOCKER_AND_MYSQL_IMAGE_READY"
