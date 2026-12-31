#!/usr/bin/env bash
set -euo pipefail

mkdir -p /data/homeread/build/tools /data/homeread/admin-dist /data/homeread/conf

# 1. 补全 JWT 强随机密钥到 /data/homeread/.env
if ! grep -q '^HOMEREAD_JWT_SECRET=' /data/homeread/.env; then
  JWT_SECRET=$(openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c 48)
  echo "HOMEREAD_JWT_SECRET=${JWT_SECRET}" >> /data/homeread/.env
  chmod 600 /data/homeread/.env
fi

# 2. 更新 Nginx 与 Docker Compose 配置及前端静态产物
mv -f /tmp/homeread.conf /data/homeread/conf/nginx.conf
mv -f /tmp/docker-compose.yml /data/homeread/docker-compose.yml
mv -f /tmp/Dockerfile.server /data/homeread/build/Dockerfile.server
mv -f /tmp/app.jar /data/homeread/build/app.jar

rm -rf /data/homeread/admin-dist/*
tar -xzf /tmp/admin-dist.tar.gz -C /data/homeread/admin-dist
rm -f /tmp/admin-dist.tar.gz

# 3. 准备轻量 KindleUnpack（用于 MOBI/AZW3 无损转 EPUB）
if [ ! -f /data/homeread/build/tools/KindleUnpack/lib/kindleunpack.py ]; then
  if [ -f /tmp/KindleUnpack.tar.gz ]; then
    tar -xzf /tmp/KindleUnpack.tar.gz -C /data/homeread/build/tools/
    rm -f /tmp/KindleUnpack.tar.gz
  else
    rm -rf /data/homeread/build/tools/KindleUnpack
    if ! git clone --depth 1 https://github.com/kevinhendricks/KindleUnpack.git /data/homeread/build/tools/KindleUnpack; then
      git clone --depth 1 https://ghfast.top/https://github.com/kevinhendricks/KindleUnpack.git /data/homeread/build/tools/KindleUnpack || true
    fi
  fi
fi
mkdir -p /data/homeread/build/tools/KindleUnpack

# 4. 预拉取基础镜像（含国内镜像兜底）
pull_with_fallback() {
  local TARGET_IMG="$1"
  shift
  if docker image inspect "$TARGET_IMG" >/dev/null 2>&1; then
    return 0
  fi
  if docker pull "$TARGET_IMG"; then
    return 0
  fi
  for M in "$@"; do
    echo "Trying mirror image: $M"
    if docker pull "$M"; then
      docker tag "$M" "$TARGET_IMG"
      return 0
    fi
  done
  echo "ERROR: Failed to pull $TARGET_IMG"
  exit 1
}

pull_with_fallback "eclipse-temurin:21-jre" \
  "m.daocloud.io/docker.io/library/eclipse-temurin:21-jre" \
  "docker.1ms.run/library/eclipse-temurin:21-jre" \
  "docker.xuanyuan.me/library/eclipse-temurin:21-jre"

pull_with_fallback "nginx:1.27-alpine" \
  "m.daocloud.io/docker.io/library/nginx:1.27-alpine" \
  "docker.1ms.run/library/nginx:1.27-alpine" \
  "docker.xuanyuan.me/library/nginx:1.27-alpine"

# 5. 构建后端镜像并启动全套 3 容器
cd /data/homeread
docker compose -f docker-compose.yml --env-file .env build homeread-server
docker compose -f docker-compose.yml --env-file .env up -d --remove-orphans

echo "Waiting for homeread-server to become healthy..."
for i in $(seq 1 45); do
  STATUS=$(docker inspect -f '{{.State.Health.Status}}' homeread-server 2>/dev/null || echo starting)
  if [ "$STATUS" = "healthy" ]; then
    echo "homeread-server is healthy!"
    break
  fi
  if [ "$i" -eq 45 ]; then
    echo "Timed out waiting for homeread-server (status=$STATUS)"
    docker logs --tail 50 homeread-server
    exit 1
  fi
  sleep 2
done

# 清理构建中间悬空镜像节省 ECS 硬盘
docker image prune -f >/dev/null 2>&1 || true

echo "=== Running Containers ==="
docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'
echo "=== Memory Budget Reality Check ==="
docker stats --no-stream --format 'table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}' homeread-mysql homeread-server homeread-nginx
free -h
echo "=== HTTP Probes ==="
curl -fsS http://127.0.0.1:8080/actuator/health && echo ""
curl -fsSI http://127.0.0.1:8080/admin/ | head -n 5
echo "ECS_FULL_STACK_DEPLOYED_OK"
