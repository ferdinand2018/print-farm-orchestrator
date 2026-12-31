# Print Farm Orchestrator

Сервис управляет очередью заказов на ферме 3D-печати. Он подбирает принтеры и готовые файлы G-code, строит расписание, резервирует пластик и следит за печатью по событиям Kafka. После осмотра оператор указывает число годных деталей и расход материала. В новый план попадают только недостающие детали.

Например, для заказа на 48 креплений требуется четыре запуска по 12 штук. Если из первых 12 оператор принял 10, остаётся 38. Планировщик выберет три профиля по 12 деталей и один на 2.

## Демо за несколько минут

Понадобятся JDK 21, Docker Compose v2 и Python 3.10+ для демонстрационного скрипта. Gradle Wrapper скачает Gradle 8.14.3. В первом терминале из корня проекта выполните

```bash
docker compose up -d --wait postgres
./gradlew :app:bootRun
```

После запуска приложения во втором терминале выполните `python3 tools/demo.py`. На Windows используйте `.\gradlew.bat` и `py tools/demo.py`. Скрипт отправит заказ дважды, проверит дедупликацию, запустит одну партию и повторит приёмку. На чистой базе ожидайте 10 принятых деталей и остаток 38.

Профиль `local` слушает `127.0.0.1:8080` без авторизации. В нём работают симуляторы склада и принтеров, история телеметрии хранится в памяти. Запускайте демо на отдельной базе с симуляторами. Команды запуска при подключённом оборудовании могут начать реальную печать.

[Swagger UI](http://localhost:8080/swagger-ui.html) · [OpenAPI](http://localhost:8080/v3/api-docs) · [WSDL](http://localhost:8080/ws/orders.wsdl) · [Health](http://localhost:8080/actuator/health) · [Prometheus](http://localhost:8080/actuator/prometheus)

## Сборка

```bash
./gradlew fullBuild
```

`fullBuild` очищает оба модуля, генерирует пять API и DTO, собирает исполняемый JAR, выполняет юнит-тесты, затем компонентные тесты. Корневая команда `./gradlew build` включает ту же цепочку. Для последнего этапа нужен Docker или [изолированный стенд](docs/component-tests.md).

| Команда | Что выполняется отдельно |
| --- | --- |
| `./gradlew :app:generateSwaggers` | Генерация Spring API и DTO из [OpenAPI YAML](app/src/main/resources/swagger) в `app/build/generated/openapi` |
| `./gradlew :app:assemble` | Сборка, включая `app/build/libs/print-farm-orchestrator.jar` |
| `./gradlew :app:test` | Юнит-тесты без Docker и отчёт JaCoCo |
| `./gradlew :component-tests:test` | Проверки REST, SOAP, Kafka, хранилищ, сбоев и восстановления |
| `sh deploy/validate.sh` | Проверка Helm для test и prod в DC1 и DC2 |

[Каталог зависимостей](gradle/libs.versions.toml) общий для [приложения](app/build.gradle.kts) и [компонентных тестов](component-tests/build.gradle.kts). [GitHub Actions](.github/workflows/ci.yml) проверяет шаблоны, запускает сборку и сохраняет отчёты и JAR.

## Что проверить в версии 2.1.0

1. В [PlannerService](app/src/main/java/io/printfarm/service/PlannerService.java) метод `calculate` собирает доступные ресурсы, выбирает порядок заказов и передаёт каждый заказ на планирование. Подбор совместимых профилей, разбиение на партии и выбор свободного принтера вынесены в отдельные методы.
2. В [слое Kafka](app/src/main/java/io/printfarm/message) класс `PrinterEventListener` группирует записи по принтеру. `PrinterEventConsumer` разбирает и проверяет одно сообщение. `OrderEventProducer` отправляет события заказа из outbox, а `DeadLetterProducer` публикует необработанные входящие сообщения в DLT.
3. В [каталоге ошибок](app/src/main/java/io/printfarm/model/enums/ErrorCode.java) каждой ошибке назначены числовой код, статус HTTP, английское описание и признак допустимости повтора. Причина конкретного сбоя хранится в исключении. `ValidationException` соответствует ошибке входных данных, `ApplicationException` несёт код ошибки выполнения или состояния.
4. В [компонентных тестах](docs/component-tests.md) 27 сценариев работают с одним процессом приложения. Пять методов с `@IsolatedApplication` запускают тот же JAR в отдельных JVM, чтобы проверить отказы внешних систем и режим симуляции. Контейнеры и WireMock стартуют один раз за прогон. Перед следующим тестом стенд дожидается обработки сообщений, очищает данные и сбрасывает WireMock. Приложение вызывается по HTTP и через брокер. Для каждого REST-метода, SOAP-операции и входящего топика есть отдельный класс.

### Как разбирать сбои

При некорректном JSON сервис возвращает HTTP 400. Пример тела ответа по [контракту заказов](app/src/main/resources/swagger/orders.yml) приведён ниже.

```json
{
  "status": 400,
  "code": "INVALID_REQUEST",
  "errorCode": 1001,
  "message": "Check the request body and parameters",
  "timestamp": "2026-12-30T12:00:00Z"
}
```

Для поиска обращения откройте логи по времени, операции или идентификатору заказа. Внутри одной операции используйте `mdc.traceId`. Поле `mdc.spanId` различает этапы. Пример фрагмента JSON-лога при недоступности каталога материалов приведён ниже.

```json
{
  "level": "WARN",
  "message": "Partner request failed",
  "system": "catalog",
  "operation": "MATERIAL_LOOKUP",
  "statusCode": 503,
  "attempts": 3,
  "mdc": {
    "traceId": "0123456789abcdef0123456789abcdef",
    "spanId": "1234567890abcdef"
  }
}
```

[AsyncConfig](app/src/main/java/io/printfarm/config/AsyncConfig.java) переносит контекст в задачи `CompletableFuture` и восстанавливает предыдущее состояние потока после их завершения. Вне активной операции `mdc` может быть пустым. Идентификаторы трассировки не добавляются в тела сообщений, заголовки HTTP и Kafka или таблицу outbox. Для сопоставления независимых операций используйте `orderId`, `attemptId` и `eventId`. Экспорт трасс по OTLP по умолчанию отключён.

В [StartAttemptTest](component-tests/src/test/java/io/printfarm/rest/StartAttemptTest.java) можно проследить, как три ответа 503 открывают Circuit Breaker. Следующий вызов блокируется без запроса к каталогу. В outbox остаются две записи с числом попыток 3 и 0. После восстановления каталог получает повторный запрос чтения. Команды на физическую печать с неизвестным результатом требуют сверки.

**При обновлении с 2.0.0** остановите старые реплики до применения [миграции V4](app/src/main/resources/db/migration/V4__remove_outbox_trace_id.sql). Она удаляет старый столбец трассировки из outbox вместе с его значениями. Подготовьте резервную копию базы. Для отката к прежней версии потребуется вернуть совместимую схему.

## Архитектура и стек

Один монолит на Java 21 и Spring Boot 3.5.7 позволяет подтвердить расписание, записать задания и создать события для Kafka в одной транзакции PostgreSQL. Несколько реплик координируют изменения через версию расписания и блокировки БД. Для физических команд сервис отдельно сохраняет намерение и проверяет результат.

| Где смотреть | Что происходит |
| --- | --- |
| [controllers](app/src/main/java/io/printfarm/controllers), [clients](app/src/main/java/io/printfarm/clients), [mapper](app/src/main/java/io/printfarm/mapper) | Spring MVC и OpenFeign используют интерфейсы из YAML. Spring-WS обрабатывает SOAP по XSD. MapStruct переводит DTO в модели приложения. |
| [service](app/src/main/java/io/printfarm/service), [model](app/src/main/java/io/printfarm/model), [repository](app/src/main/java/io/printfarm/repository) | Планирование, резервирование и приёмка. PostgreSQL со Spring Data JPA и Flyway, история в Cassandra с cassandra-migration. |
| [message](app/src/main/java/io/printfarm/message), [outbox](docs/outbox.md) | Kafka, пакетная обработка по принтерам, DLT, единая таблица событий и неудачных внешних вызовов. |
| [config](app/src/main/java/io/printfarm/config), [FeatureToggles](app/src/main/java/io/printfarm/model/enums/FeatureToggles.java) | CompletableFuture с переносом контекста, виртуальные потоки, OpenFeature и flagd, Ehcache, Bucket4j, Valkey, OAuth2/JWT, mTLS. |
| [aop](app/src/main/java/io/printfarm/aop), [exception](app/src/main/java/io/printfarm/exception), [utils](app/src/main/java/io/printfarm/utils) | Аспект Spring AOP и обработчик ошибок до вызова контроллера. Общие утилиты JSON и XML на Jackson 2 для Spring Boot 3. |
| [metrics](app/src/main/java/io/printfarm/metrics), [constants](app/src/main/java/io/printfarm/constants) | Micrometer и Prometheus, OpenTelemetry и Tempo, JSON-логи с MDC, Grafana, Alertmanager, Alloy и Loki. |

Настройки интеграций собраны в блоке `client` [application.yml](app/src/main/resources/application.yml). Resilience4j управляет повторами и отдельным Circuit Breaker для каждой системы. В test и prod External Secrets Operator получает секреты из Vault KV v2. Выбрана версия записи `1`.

## Документация

[Сценарии и ограничения](docs/operations.md) · [Внешние системы и симуляторы](docs/partners.md) · [Kafka и Cassandra](docs/telemetry.md) · [Мониторинг](deploy/monitoring/README.md) · [Vault](docs/vault.md) · [Helm](deploy/README.md) · [Проверки](docs/verification.md) · [Техническое задание](docs/SPECIFICATION.md)
