# Explore With Me — Stage 1 (stat_svc)

Реализован сервис статистики согласно спецификации.

## Модули

- `stats-service`
  - `stats-dto` — DTO (`EndpointHitDto`, `ViewStatsDto`)
  - `stats-server` — HTTP-сервис (порт 9090)
  - `stats-client` — HTTP-клиент для основного сервиса
- `ewm-service` — заглушка основного сервиса (для сборки)

## Запуск

```bash
mvn clean package -DskipTests
docker-compose up --build -d
```

Сервис статистики: http://localhost:9090

- `POST /hit` — сохранить hit
- `GET /stats?start=...&end=...&uris=...&unique=...` — получить статистику

Дополнительная функциональность (выбрана на этапе 1): **Комментарии**.
