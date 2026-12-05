# Explore With Me

Дипломный проект — афиша мероприятий. Приложение состоит из основного сервиса, сервиса статистики и дополнительной функциональности для работы с комментариями к событиям.

## Структура проекта

- **`ewm-service`** — основной сервис:
  - Users
  - Categories
  - Events
  - Requests
  - Compilations
  - Comments
- **`stats-service`** — сервис статистики, включающий:
  - DTO
  - Server
  - Client

## Дополнительная функциональность: комментарии к событиям

Реализована возможность оставлять комментарии к опубликованным событиям, редактировать и удалять собственные комментарии, просматривать комментарии других пользователей. Администратор также может удалять комментарии.

### API

| Метод | Эндпоинт | Описание |
|---|---|---|
| `POST` | `/users/{userId}/events/{eventId}/comments` | Добавление комментария к опубликованному событию |
| `PATCH` | `/users/{userId}/comments/{commentId}` | Редактирование своего комментария |
| `DELETE` | `/users/{userId}/comments/{commentId}` | Удаление своего комментария |
| `GET` | `/events/{eventId}/comments` | Получение списка комментариев к событию |
| `DELETE` | `/admin/comments/{commentId}` | Удаление комментария администратором |

**Postman-коллекция:** `postman/feature.json`

## Запуск проекта

Сборка проекта:

```bash
mvn clean package -DskipTests
```

Запуск приложения в Docker:

```bash
docker-compose up --build -d
```

### Адреса сервисов

| Сервис | Адрес |
|---|---|
| Основной сервис | [http://localhost:8080](http://localhost:8080) |
| Сервис статистики | [http://localhost:9090](http://localhost:9090) |

## Pull Request этапа 3

**Дополнительная функциональность:** `comments`

**Ветка:** `feature_comments` → `main`

**Ссылка на Pull Request:**

[https://github.com/sstormyyy/java-explore-with-me/pull/5
](https://github.com/sstormyyy/java-explore-with-me/pull/5)
