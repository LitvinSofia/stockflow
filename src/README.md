# StockFlow

REST-сервис учёта товаров и заказов на складе (учебный проект).

При создании заказа в одной транзакции проверяется наличие всех позиций и списываются остатки.
Если позиции не хватает, заказ отклоняется, остатки не меняются. Отмена заказа возвращает остатки.

## Стек

Java 17, Spring Boot, Maven, PostgreSQL, Flyway, JUnit 5, Mockito, Testcontainers, JaCoCo,
Docker, Jenkins, SonarQube, Nexus, OWASP Dependency-Check, Ansible.

## Статус

Проект в разработке. Полная инструкция по запуску и описание пайплайна будут добавлены на последнем шаге.

## Быстрый старт (пока)

    mvn spring-boot:run

Проверка: http://localhost:8080/actuator/health