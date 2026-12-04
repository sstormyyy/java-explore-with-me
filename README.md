# Explore With Me

Дипломный проект: афиша мероприятий (основной сервис + сервис статистики + комментарии).

## Модули

- `stats-service` (dto / server / client) — сервис статистики
- `ewm-service` — основной сервис (Users, Categories, Events, Requests, Compilations, **Comments**)

## Дополнительная функциональность

**Комментарии к событиям**

Эндпоинты:
- `POST /users/{userId}/events/{eventId}/comments` — добавить комментарий (только к опубликованному событию)
- `PATCH /users/{userId}/comments/{commentId}` — изменить свой комментарий
- `DELETE /users/{userId}/comments/{commentId}` — удалить свой комментарий
- `GET /events/{eventId}/comments` — список комментариев к событию
- `DELETE /admin/comments/{commentId}` — удаление комментария администратором

Postman-коллекция: `postman/feature.json`

## Запуск

```bash
mvn clean package -DskipTests
docker-compose up --build -d
```

- Основной сервис: http://localhost:8080
- Сервис статистики: http://localhost:9090

## Pull Request этапа 3

После открытия PR из ветки `feature/comments` в `main` добавьте ссылку сюда:

- PR: _ссылка на pull request_
