#!/usr/bin/env bash
# 一键构建 + 启动（Linux / macOS）。需要 JDK 21 与 Maven。
set -euo pipefail
cd "$(dirname "$0")/.."

echo "==> 构建后端（含已打好的前端）"
cd backend
mvn -q -B -DskipTests package
JAR=target/sddp-backend-0.1.0.jar

echo "==> 停掉旧进程（8080/8090 上的旧实例）"
PORT=$(grep -E '^\s*port:' src/main/resources/application.yml | head -1 | awk '{print $2}')
if ss -ltn 2>/dev/null | grep -q ":${PORT:-8090} "; then
  OLD=$(ss -ltnp 2>/dev/null | grep ":${PORT:-8090} " | grep -o 'pid=[0-9]*' | head -1 | cut -d= -f2 || true)
  [ -n "${OLD:-}" ] && kill "$OLD" && sleep 2 || true
fi

echo "==> 启动（端口 ${PORT:-8090}）"
setsid nohup java -jar "$JAR" > ../sddp.log 2>&1 < /dev/null &
echo "==> 日志：sddp.log    地址：http://localhost:${PORT:-8090}"
echo "==> 首次启动会建 backend/data 并写入示例项目"