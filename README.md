# KotlinPractice — API задач

Учебный backend на Kotlin и Ktor. Задачи и пользователи хранятся в PostgreSQL. API поддерживает CRUD, регистрацию, JWT, роли и уведомления по WebSocket. Интерактивная документация доступна в Swagger UI.

## Запуск через Docker Compose

Нужен запущенный Docker Engine с Compose v2. В корне проекта создайте файл настроек.

```powershell
Copy-Item .env.example .env
```

На Linux и macOS используйте `cp .env.example .env`. Заполните `DATABASE_PASSWORD` и `JWT_SECRET` в `.env`. Для JWT нужен случайный секрет длиной не менее 32 байт. Его можно сгенерировать командой `openssl rand -base64 32` или в PowerShell 7.

```powershell
[Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
```

Чтобы проверить удаление задач, заполните также обе переменные `ADMIN_LOGIN` и `ADMIN_PASSWORD`. Логин содержит от 3 до 32 латинских букв, цифр или символов подчёркивания. Пароль содержит минимум 12 символов и занимает до 72 байт в UTF-8. Публичная регистрация назначает роль `USER`. Приложение создаёт учётную запись `ADMIN` по настройкам окружения при старте, если логин ещё свободен. После первого запуска переменные администратора можно убрать из `.env` и применить настройки повторным запуском Compose.

```shell
docker compose up --build -d --wait
docker compose ps
```

- [API](http://localhost:8080/)
- [Swagger UI](http://localhost:8080/docs)
- [Спецификация OpenAPI](http://localhost:8080/openapi.yaml)

Compose собирает приложение из исходников и ждёт готовности PostgreSQL перед запуском API. Параметры `APP_PORT` и `POSTGRES_PORT` задают локальные порты, по умолчанию `8080` и `55432`. При повторном запуске используйте те же пароль БД и секрет JWT. Именованный том хранит задачи и пользователей при пересоздании контейнеров.

```shell
docker compose logs --tail=100 app postgres
docker compose down
```

Для деплоя на Linux-сервере используйте те же команды. Порты привязаны к loopback. Для внешнего доступа разместите перед API обратный прокси с HTTPS и передачей WebSocket Upgrade. Храните `.env` на сервере вне Git.

## Запуск из Gradle

Нужны JDK 21 и Docker. Укажите в `JAVA_HOME` путь к JDK 21. Задайте в оболочке `DATABASE_PASSWORD` и `JWT_SECRET` с теми же значениями, что в `.env`. Gradle-приложение читает секреты из окружения. Для запуска администратора добавьте `ADMIN_LOGIN` и `ADMIN_PASSWORD` в ту же оболочку. При нестандартном порте БД укажите `DATABASE_URL` в виде `jdbc:postgresql://localhost:порт/kotlin_tasks`.

```powershell
docker compose stop app
docker compose up -d --wait postgres
.\gradlew.bat run
```

На Linux и macOS используйте `./gradlew run`.

## Маршруты

| Метод и путь | Назначение | Доступ | Успех |
| --- | --- | --- | --- |
| `GET /` | Информация об API | Публичный | `200` |
| `GET /docs` | Swagger UI | Публичный | `200` |
| `GET /openapi.yaml` | Спецификация OpenAPI | Публичный | `200` |
| `POST /auth/register` | Регистрация пользователя | Публичный | `201` |
| `POST /auth/login` | Вход и получение JWT | Публичный | `200` |
| `GET /auth/me` | Данные текущего пользователя | USER, ADMIN | `200` |
| `GET /tasks` | Список задач с фильтрами `status` и `q` | Публичный | `200` |
| `GET /tasks/{id}` | Задача по ID | Публичный | `200` |
| `POST /tasks` | Создание задачи | USER, ADMIN | `201`, заголовок `Location` |
| `PUT /tasks/{id}` | Замена изменяемых полей задачи | USER, ADMIN | `200` |
| `DELETE /tasks/{id}` | Удаление задачи | ADMIN | `204`, пустое тело |
| `GET /ws/tasks` | WebSocket-подписка | USER, ADMIN | `101`, затем JSON-кадры |

`POST /tasks` принимает `CreateTaskRequest` без ID. По умолчанию описание пустое, а статус равен `TODO`. `PUT /tasks/{id}` принимает `UpdateTaskRequest` и требует все три поля. Статусы задач — `TODO`, `IN_PROGRESS`, `DONE`. Query-параметр `q` ищет подстроку в названии без учёта регистра. Параметр `id` должен быть положительным целым числом.

Ошибки API имеют поля `code` и `message`. Некорректные параметры или JSON дают `400`, неверные данные входа или недействительный Bearer JWT — `401`, попытка удаления с ролью USER — `403`, отсутствующая задача — `404`, повторный логин при регистрации — `409`, неподдерживаемый формат запроса — `415`.

## Примеры запросов

PowerShell 7, сервер на порту 8080. Регистрация примера выполняется один раз.

```powershell
$api = 'http://localhost:8080'
Invoke-RestMethod "$api/"
Invoke-WebRequest "$api/docs" | Select-Object StatusCode
Invoke-WebRequest "$api/openapi.yaml" | Select-Object StatusCode

$credentials = @{ login = 'student_demo'; password = 'PracticeDemo2026!' } | ConvertTo-Json
Invoke-RestMethod "$api/auth/register" -Method Post -ContentType 'application/json' -Body $credentials
$login = Invoke-RestMethod "$api/auth/login" -Method Post -ContentType 'application/json' -Body $credentials
$headers = @{ Authorization = "Bearer $($login.accessToken)" }

Invoke-RestMethod "$api/auth/me" -Headers $headers

$create = @{ title = 'Read Ktor docs' } | ConvertTo-Json
$task = Invoke-RestMethod "$api/tasks" -Method Post -Headers $headers -ContentType 'application/json' -Body $create

Invoke-RestMethod "$api/tasks?status=TODO&q=Ktor"
Invoke-RestMethod "$api/tasks/$($task.id)"

$update = @{ title = 'Read Ktor docs'; description = 'CRUD and JWT'; status = 'DONE' } | ConvertTo-Json
Invoke-RestMethod "$api/tasks/$($task.id)" -Method Put -Headers $headers -ContentType 'application/json' -Body $update

$adminCredentials = @{
    login = Read-Host 'Логин администратора из .env'
    password = Read-Host 'Пароль администратора из .env' -MaskInput
} | ConvertTo-Json
$admin = Invoke-RestMethod "$api/auth/login" -Method Post -ContentType 'application/json' -Body $adminCredentials
$adminHeaders = @{ Authorization = "Bearer $($admin.accessToken)" }
Invoke-WebRequest "$api/tasks/$($task.id)" -Method Delete -Headers $adminHeaders | Select-Object StatusCode
```

В Swagger UI вызовите `POST /auth/login`, скопируйте `accessToken` и вставьте его в окно **Authorize**. Swagger добавит префикс `Bearer` для защищённых HTTP-запросов.

### WebSocket

Чтобы проверить события, подключитесь перед изменением задачи. Пример с [wscat](https://github.com/websockets/wscat) и JWT из предыдущего сценария.

```powershell
npx wscat -c ws://localhost:8080/ws/tasks -H "Authorization: Bearer $($login.accessToken)"
```

Соединение получает `{"type":"READY"}`. Создание, обновление и удаление задачи отправляют подписчикам события `TASK_CREATED`, `TASK_UPDATED` и `TASK_DELETED` с её `taskId` после записи в PostgreSQL. После переподключения дождитесь `READY` и перечитайте `GET /tasks`. Поток существует в экземпляре приложения, история событий не хранится.

## Архитектура

Исходный код находится в `src/main/kotlin/com/levchenkolm`, тесты повторяют структуру пакетов в `src/test/kotlin/com/levchenkolm`.

| Пакет | Ответственность |
| --- | --- |
| `application` | Настройка Ktor/Tomcat, ContentNegotiation с kotlinx.serialization, StatusPages, CallLogging, JWT, Swagger и WebSocket |
| `tasks` | CRUD-маршруты, отдельные DTO, правила задач и репозиторий PostgreSQL |
| `auth` | Регистрация, проверка BCrypt-хэша, выпуск JWT и проверка ролей |
| `notifications` | WebSocket-маршрут и подписки на изменения задач |
| `infrastructure.database` | Подключение к PostgreSQL через HikariCP и Exposed |

JWT содержит срок действия и идентификатор `userId`. Для защищённых запросов проверяются подпись, срок, issuer, audience и наличие пользователя в БД. Роль считывается из БД. CallLogging записывает метод, путь, статус и время обработки. Спецификация OpenAPI находится в `src/main/resources/openapi/task-api.yaml`.

## Тесты

Запустите Docker и выполните из корня проекта с JDK 21.

```powershell
.\gradlew.bat test build
```

На Linux и macOS используйте `./gradlew test build`. Testcontainers поднимает временный PostgreSQL для интеграционных тестов. Контейнеры Compose и их данные для тестов не требуются. HTML-отчёт находится в `build/reports/tests/test/index.html`. Проверки покрывают CRUD, фильтрацию, статусы ошибок, аутентификацию, роли, состояние БД, Swagger/OpenAPI, журналирование и доставку WebSocket-событий.
