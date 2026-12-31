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

`fullBuild` очищает оба модуля, генерирует пять API и DTO, собирает исполняемый JAR, выполняет юнит-тесты, затем компонентные тесты. Корневая команда `./gradlew build` включает ту же цепочку. Для последнего этапа нужен Docker или [изолированный стенд](print-farm-orchestrator/docs/component-tests.md).

| Команда | Что выполняется отдельно |
| --- | --- |
| `./gradlew :app:generateSwaggers` | Генерация Spring API и DTO из [OpenAPI YAML](print-farm-orchestrator/app/src/main/resources/swagger) в `print-farm-orchestrator/app/build/generated/openapi` |
| `./gradlew :app:assemble` | Сборка, включая `print-farm-orchestrator/app/build/libs/print-farm-orchestrator.jar` |
| `./gradlew :app:test` | Юнит-тесты без Docker и отчёт JaCoCo |
| `./gradlew :component-tests:test` | Проверки REST, SOAP, Kafka, хранилищ, сбоев и восстановления |
| `sh deploy/validate.sh` | Проверка Helm для test и prod в DC1 и DC2 |

[Каталог зависимостей](print-farm-orchestrator/gradle/libs.versions.toml) общий для [приложения](print-farm-orchestrator/app/build.gradle.kts) и [компонентных тестов](print-farm-orchestrator/component-tests/build.gradle.kts). [GitHub Actions](print-farm-orchestrator/.github/workflows/ci.yml) проверяет шаблоны, запускает сборку и сохраняет отчёты и JAR.

## Архитектура и стек

Один монолит на Java 21 и Spring Boot 3.5.7 позволяет подтвердить расписание, записать задания и создать события для Kafka в одной транзакции PostgreSQL. Несколько реплик координируют изменения через версию расписания и блокировки БД. Для физических команд сервис отдельно сохраняет намерение и проверяет результат.

| Где смотреть | Что происходит |
| --- | --- |
| [controllers](print-farm-orchestrator/app/src/main/java/io/printfarm/controllers), [clients](print-farm-orchestrator/app/src/main/java/io/printfarm/clients), [mapper](print-farm-orchestrator/app/src/main/java/io/printfarm/mapper) | Spring MVC и OpenFeign используют интерфейсы из YAML. Spring-WS обрабатывает SOAP по XSD. MapStruct переводит DTO в модели приложения. |
| [service](print-farm-orchestrator/app/src/main/java/io/printfarm/service), [model](print-farm-orchestrator/app/src/main/java/io/printfarm/model), [repository](print-farm-orchestrator/app/src/main/java/io/printfarm/repository) | Планирование, резервирование и приёмка. PostgreSQL со Spring Data JPA и Flyway, история в Cassandra с cassandra-migration. |
| [message](print-farm-orchestrator/app/src/main/java/io/printfarm/message), [outbox](print-farm-orchestrator/docs/outbox.md) | Kafka, пакетная обработка по принтерам, DLT, единая таблица событий и неудачных внешних вызовов. |
| [config](print-farm-orchestrator/app/src/main/java/io/printfarm/config), [FeatureToggles](print-farm-orchestrator/app/src/main/java/io/printfarm/model/enums/FeatureToggles.java) | CompletableFuture с переносом контекста, виртуальные потоки, OpenFeature и flagd, Ehcache, Bucket4j, Valkey, OAuth2/JWT, mTLS. |
| [aop](print-farm-orchestrator/app/src/main/java/io/printfarm/aop), [exception](print-farm-orchestrator/app/src/main/java/io/printfarm/exception), [utils](print-farm-orchestrator/app/src/main/java/io/printfarm/utils) | Аспект Spring AOP и обработчик ошибок до вызова контроллера. Общие утилиты JSON и XML на Jackson 2 для Spring Boot 3. |
| [metrics](print-farm-orchestrator/app/src/main/java/io/printfarm/metrics), [constants](print-farm-orchestrator/app/src/main/java/io/printfarm/constants) | Micrometer и Prometheus, OpenTelemetry и Tempo, JSON-логи с MDC, Grafana, Alertmanager, Alloy и Loki. |

Настройки интеграций собраны в блоке `client` [application.yml](print-farm-orchestrator/app/src/main/resources/application.yml). Resilience4j управляет повторами и отдельным Circuit Breaker для каждой системы. В test и prod External Secrets Operator получает секреты из Vault KV v2. Выбрана версия записи `1`.

## Документация

[Сценарии и ограничения](print-farm-orchestrator/docs/operations.md) · [Внешние системы и симуляторы](print-farm-orchestrator/docs/partners.md) · [Kafka и Cassandra](print-farm-orchestrator/docs/telemetry.md) · [Мониторинг](print-farm-orchestrator/deploy/monitoring/README.md) · [Vault](print-farm-orchestrator/docs/vault.md) · [Helm](print-farm-orchestrator/deploy/README.md) · [Проверки](print-farm-orchestrator/docs/verification.md) · [Техническое задание](print-farm-orchestrator/docs/SPECIFICATION.md)
