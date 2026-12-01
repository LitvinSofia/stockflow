# StockFlow

REST-сервис учёта товаров и заказов на складе (учебный проект).

При создании заказа в одной транзакции проверяется наличие всех позиций и списываются остатки.
Если хотя бы одной позиции не хватает, заказ отклоняется, остатки не меняются.
Отмена заказа возвращает остатки. Остаток никогда не уходит в минус: списание выполняется условным
`UPDATE`, а в таблице стоит `CHECK (quantity >= 0)`.

## Стек

Java 17, Spring Boot 4.0.10, Maven, PostgreSQL 16, Flyway, JUnit 5, Mockito, Testcontainers,
JaCoCo, Docker и Docker Compose, Jenkins, SonarQube, Nexus, OWASP Dependency-Check, Ansible.

## API

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/products` | Создать товар. Ответ `201` и заголовок `Location` |
| GET | `/api/products` | Список товаров |
| GET | `/api/products/{id}` | Товар по id |
| POST | `/api/orders` | Создать заказ. Ответ `201` и заголовок `Location` |
| GET | `/api/orders/{id}` | Заказ по id |
| POST | `/api/orders/{id}/cancel` | Отменить заказ (`CREATED` → `CANCELLED`) |
| GET | `/actuator/health` | Состояние сервиса |

Тело запроса на создание товара:

```json
{ "name": "Болт М8", "price": 10.00, "quantity": 5 }
```

Тело запроса на создание заказа:

```json
{ "items": [ { "productId": 1, "quantity": 2 } ] }
```

Ошибки возвращаются в едином формате `ErrorResponse`
(`timestamp`, `status`, `error`, `message`, `path`, а при ошибках валидации ещё и `fieldErrors`).

| Код | Когда |
|-----|-------|
| 400 | Ошибка валидации; в заказе дубликат или несуществующий товар |
| 404 | Товар или заказ не найден |
| 409 | Не хватает остатков; повторная отмена заказа |

Позиции заказа обрабатываются по возрастанию `productId`. В `order_items` сохраняется цена
на момент заказа (`unit_price`). Схема БД ведётся миграциями Flyway
(`src/main/resources/db/migration`).

## Конфигурация

Приложение читает настройки из переменных окружения:

| Переменная | По умолчанию | Назначение |
|------------|--------------|------------|
| `DB_HOST` | `localhost` | Хост PostgreSQL |
| `DB_PORT` | `5432` | Порт PostgreSQL |
| `DB_NAME` | `stockflow` | Имя базы |
| `DB_USER` | `stockflow` | Пользователь |
| `DB_PASSWORD` | нет, обязательна | Пароль |

Пароли и ключи в репозитории не хранятся: только в переменных окружения, Jenkins Credentials
или Ansible Vault.

## Локальный запуск

### Через IntelliJ IDEA или Maven

1. Запустите PostgreSQL в контейнере (пароль придумайте свой):

   ```powershell
   docker run -d --name stockflow-db -e POSTGRES_DB=stockflow -e POSTGRES_USER=stockflow -e POSTGRES_PASSWORD=<пароль> -p 5433:5432 postgres:16
   ```

2. Задайте переменные окружения `DB_PASSWORD=<тот же пароль>` и `DB_PORT=5433`
   (в IntelliJ: Run → Edit Configurations → Environment variables).
3. Запустите приложение (`StockFlowApplication`) или выполните `mvn spring-boot:run`.
4. Проверка: <http://localhost:8080/actuator/health>, ожидается `"status":"UP"`.

### Через Docker Compose

Образ приложения копирует уже собранный jar, поэтому сначала нужно собрать его:

```powershell
Copy-Item .env.example .env        # затем откройте .env и замените change_me на свой пароль
mvn clean package -DskipTests
docker compose up --build -d
```

Приложение будет на <http://localhost:8080>, PostgreSQL работает внутри сети Compose.
Остановка: `docker compose down` (данные сохраняются в томе `stockflow-pgdata`,
`docker compose down -v` удаляет и том).

## Тесты и покрытие

```powershell
mvn clean verify
```

Запускаются 30 тестов: unit-тесты на Mockito и интеграционные на Testcontainers.
Для интеграционных тестов должен работать Docker. JaCoCo проверяет порог покрытия строк 0.80;
отчёт: `target/site/jacoco/index.html`.

Проверка зависимостей OWASP Dependency-Check (падает при CVSS >= 7). Ключ NVD берётся из
переменной окружения `NVD_API_KEY`:

```powershell
mvn -B -Psecurity -DskipTests "-Djacoco.skip=true" "-Ddependency-check.data.dir=<каталог для базы>" verify
```

## CI/CD

Пайплайн описан в `Jenkinsfile` и запускается опросом репозитория (Poll SCM, `H/5 * * * *`)
для ветки `master`.

| # | Стадия | Что делает |
|---|--------|-----------|
| 1 | Checkout | Получает код |
| 2 | Build & Test | `mvn -B clean verify`: сборка, тесты, JaCoCo с порогом |
| 3 | Dependency-Check | OWASP Dependency-Check, профиль `security` |
| 4 | SonarQube Analysis | Анализ кода и покрытия |
| 5 | Quality Gate | Ожидает результат Quality Gate, при провале останавливает пайплайн |
| 6 | Publish to Nexus | Публикует jar в `maven-snapshots` |
| 7 | Docker Build & Push | Собирает образ и пушит в Nexus с тегами `$BUILD_NUMBER` и `latest` |
| 8 | Deploy to VM 2 | Ansible деплоит образ с тегом `$BUILD_NUMBER` на ВМ 2 |
| 9 | Smoke Test | `scripts/smoke-test.sh` проверяет health и основной сценарий через API |

Параметры запуска (по умолчанию все включены):

| Параметр | Что отключает |
|----------|---------------|
| `RUN_DEPENDENCY_CHECK` | Стадию 3 |
| `RUN_SONAR` | Стадии 4 и 5 |
| `RUN_PUBLISH` | Стадии 6 и 7 (а вместе с ними 8 и 9: без образа деплоить нечего) |
| `RUN_DEPLOY` | Стадии 8 и 9 |

Smoke-тест создаёт товар, оформляет заказ, проверяет списание остатков, отказ при нехватке,
отмену с возвратом остатков и `409` при повторной отмене. Запустить его вручную:

```bash
BASE_URL=http://192.168.56.11:8080 bash scripts/smoke-test.sh
```

Нужны `bash`, `curl` и `python3`.

## Инфраструктура

| Узел | Адрес | Что работает |
|------|-------|--------------|
| ВМ 1 (Ubuntu Server) | 192.168.56.10 | Jenkins, Docker, Nexus (веб 8081, Docker-реестр 8082), SonarQube (9000), Ansible |
| ВМ 2 (Ubuntu Server) | 192.168.56.11 | Приложение StockFlow (8080) и PostgreSQL в Docker |

Ansible запускается на ВМ 1 из каталога `ansible/`. Пароль Vault один на все файлы.

| Плейбук | Что делает |
|---------|-----------|
| `playbooks/ping.yml` | Проверка связи с хостами |
| `playbooks/ci.yml` | Роли `sonarqube` и `nexus` на ВМ 1 |
| `playbooks/app-setup.yml` | Роль `docker_host`: установка Docker на ВМ 2 |
| `playbooks/deploy.yml` | Роль `stockflow_deploy`: деплой образа из Nexus |

```bash
cd ~/stockflow/ansible
ansible-playbook playbooks/app-setup.yml --ask-vault-pass
ansible-playbook playbooks/deploy.yml --ask-vault-pass -e stockflow_image_tag=<тег>
```

Тег по умолчанию `latest`. Деплой сначала скачивает новый образ, потом заменяет старый,
ждёт `/actuator/health = UP` и запоминает образ как последний рабочий. Если приложение не
поднялось, роль откатывается на предыдущий образ и завершается ошибкой.

## Секреты

| Секрет | Где хранится |
|--------|--------------|
| Ключ NVD API | Jenkins Credentials `nvd-api-key` (Secret text) |
| Логин и пароль Nexus | Jenkins Credentials `nexus-credentials` |
| Токен SonarQube | Jenkins Credentials и настройки сервера `sonarqube` |
| Пароль Ansible Vault | Jenkins Credentials `ansible-vault-pass` (Secret text) |
| Пароль БД на ВМ 2, данные pull из Nexus | Ansible Vault (`ansible/inventory/group_vars/*/vault.yml`) |
| Пароль БД локально | Файл `.env` (не коммитится) или переменная окружения |

## Упрощения стенда и известные проблемы

Это учебный стенд, поэтому ряд решений намеренно упрощён и в продакшене так делать нельзя:

- На ВМ 2 включён `sudo` без пароля.
- Один пользователь Nexus (`jenkins`) используется и для публикации, и для скачивания образа на ВМ 2. Отдельного пользователя с правом только на чтение нет.
- Реестр Docker в Nexus работает по HTTP, на ВМ прописан `insecure-registries`.
- ВМ связаны Host-only сетью, наружу сервисы не публикуются.
- У пользователя `jenkins` на ВМ 1 отдельный SSH-ключ без парольной фразы, он разрешён на ВМ 2.
- Smoke-тест оставляет на ВМ 2 тестовый товар `smoke-<время>`: удаления товаров в API нет.
- В Ansible `host_key_checking = False`.

Известные проблемы окружения:

- На ВМ 1 образы `maven:3.9-eclipse-temurin-17` и `eclipse-temurin:17-jre-alpine` скачиваются с пустыми
  (0 байт) файлами и падают с `exec format error`. Причина не найдена (подозрение: режим хранения
  образов containerd image store в Docker 29). Обход: jar собирается в Jenkins, образ на базе
  `amazoncorretto:17-alpine` только копирует его. Поэтому перед `docker build` нужен
  `mvn clean package -DskipTests`.
- На ВМ 1 отключён IPv6 (`/etc/sysctl.d/99-disable-ipv6.conf`), иначе `docker pull` падал при обращении по IPv6.
- Включённый VPN на ноутбуке может ломать скачивание плагинов Jenkins и образов Docker.

## Скриншоты

### Пайплайн в Jenkins
<!-- Страница последнего зелёного билда со всеми стадиями, включая Deploy to VM 2 и Smoke Test -->
<img width="2491" height="499" alt="изображение" src="https://github.com/user-attachments/assets/4aa5dae3-2507-44c6-a528-3a59f180970f" />


### Quality Gate в SonarQube
<!-- Проект stockflow со статусом Quality Gate Passed -->
<img width="1779" height="291" alt="изображение" src="https://github.com/user-attachments/assets/99591b5a-9d5e-4350-9c8c-ca074d1eff61" />


### Jar в Nexus
<!-- Артефакт в репозитории maven-snapshots -->
<img width="2897" height="1591" alt="изображение" src="https://github.com/user-attachments/assets/e7ca2ace-59de-403d-afe9-c3add7955f29" />


### Docker-образ в Nexus
<!-- Образ stockflow с тегами в репозитории docker-hosted -->
<img width="2871" height="1593" alt="изображение" src="https://github.com/user-attachments/assets/d39059bc-913f-4830-97f9-b10a631de9d3" />


### Приложение на ВМ 2
<!-- http://192.168.56.11:8080/actuator/health со статусом UP -->
<img width="1068" height="361" alt="изображение" src="https://github.com/user-attachments/assets/c9282694-35ce-4246-b753-b5f17de4f48e" />
