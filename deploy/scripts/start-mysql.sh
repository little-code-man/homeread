#!/usr/bin/env bash
set -euo pipefail

echo 'vm.swappiness=20' > /etc/sysctl.d/99-homeread.conf

if [ -f /tmp/my.cnf ]; then
  mv -f /tmp/my.cnf /data/homeread/conf/my.cnf
fi
if [ -f /tmp/docker-compose.mysql.yml ]; then
  mv -f /tmp/docker-compose.mysql.yml /data/homeread/docker-compose.mysql.yml
fi
rm -f /tmp/init-ecs-docker.sh

if [ ! -f /data/homeread/.env ]; then
  ROOT_PW=$(openssl rand -base64 32 | tr -dc 'A-Za-z0-9' | head -c 22)
  APP_PW=$(openssl rand -base64 32 | tr -dc 'A-Za-z0-9' | head -c 20)
  cat > /data/homeread/.env <<EOF
MYSQL_IMAGE=mysql:8.0
MYSQL_ROOT_PASSWORD=${ROOT_PW}
MYSQL_PASSWORD=${APP_PW}
EOF
  chmod 600 /data/homeread/.env
fi

cd /data/homeread
docker compose -f docker-compose.mysql.yml --env-file .env up -d

echo "Waiting for homeread-mysql to become healthy..."
for i in $(seq 1 40); do
  STATUS=$(docker inspect -f '{{.State.Health.Status}}' homeread-mysql 2>/dev/null || echo starting)
  if [ "$STATUS" = "healthy" ]; then
    echo "homeread-mysql is healthy!"
    break
  fi
  if [ "$i" -eq 40 ]; then
    echo "Timed out waiting for MySQL healthcheck (status=$STATUS)"
    docker logs --tail 30 homeread-mysql
    exit 1
  fi
  sleep 2
done

# shellcheck disable=SC1091
source /data/homeread/.env

# 安全加固：禁止 root 远程登录，仅允许应用专属账号 homeread 访问 homeread 库
docker exec homeread-mysql mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" -e "
DROP USER IF EXISTS 'root'@'%';
GRANT ALL PRIVILEGES ON homeread.* TO 'homeread'@'%';
FLUSH PRIVILEGES;
SELECT VERSION() AS mysql_version;
SHOW DATABASES LIKE 'homeread';
SELECT user, host FROM mysql.user WHERE user IN ('root', 'homeread');
"

echo "=== Container Memory Usage ==="
docker stats --no-stream --format 'table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}' homeread-mysql
echo "=== Host Memory & Swap ==="
free -h
echo "APP_DB_PASSWORD=${MYSQL_PASSWORD}"
