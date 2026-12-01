# Explore With Me — Stage 2 (main_svc)

Основной сервис + сервис статистики.

## Модули

- `stats-service` (dto / server / client)
- `ewm-service` — основной сервис (Users, Categories, Events, Requests, Compilations)

## Запуск

```bash
mvn clean package -DskipTests
docker-compose up --build -d
```

- Основной сервис: http://localhost:8080
- Сервис статистики: http://localhost:9090

## Доп. функциональность

Выбрана: **Комментарии** (будет реализована на следующем этапе в отдельной ветке).
