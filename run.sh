#!/bin/sh
# 전북TP RE100 통합관제 api 실행 스크립트
#   sh run.sh          빌드해서 띄우기
#   sh run.sh stop     멈추기
#   sh run.sh status   상태 보기
#   sh run.sh logs     로그 보기
set -e
cd "$(dirname "$0")"

if ! docker info > /dev/null 2>&1; then
  echo "Docker 가 실행 중이 아닙니다. Docker 를 켠 뒤 다시 실행해 주세요."
  exit 1
fi

case "${1:-up}" in
  up)
    if [ ! -f .env ]; then
      echo ".env 가 없습니다. .env.example 을 복사해 CEMS DB 접속 정보를 넣어 주세요."
      echo "  cp .env.example .env"
      exit 1
    fi
    # tp-web 과 같이 쓰는 네트워크. 없을 때만 만든다
    docker network inspect tp-dashboard > /dev/null 2>&1 || docker network create tp-dashboard > /dev/null
    docker compose up -d --build
    echo "api: http://localhost:$(grep -E '^API_PORT=' .env | cut -d= -f2 | grep . || echo 8002)/dashboard"
    ;;
  stop)
    docker compose down
    ;;
  status)
    docker compose ps
    ;;
  logs)
    docker compose logs -f --tail 200
    ;;
  *)
    echo "사용법: sh run.sh [up|stop|status|logs]"
    exit 1
    ;;
esac
