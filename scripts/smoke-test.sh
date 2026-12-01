#!/usr/bin/env bash
# Smoke-тест развёрнутого StockFlow: проверяет health и основной сценарий через API.
# Использование: BASE_URL=http://192.168.56.11:8080 bash scripts/smoke-test.sh
set -euo pipefail

: "${BASE_URL:?Переменная BASE_URL не задана}"

BODY="$(mktemp)"
trap 'rm -f "$BODY"' EXIT
HTTP_CODE=""

# call МЕТОД ПУТЬ [JSON]: сохраняет тело ответа в $BODY, код ответа в $HTTP_CODE
call() {
    local method="$1" path="$2" data="${3:-}"
    if [ -n "$data" ]; then
        HTTP_CODE=$(curl -s -o "$BODY" -w '%{http_code}' --max-time 10 \
            -X "$method" -H 'Content-Type: application/json' -d "$data" \
            "$BASE_URL$path") || HTTP_CODE="000"
    else
        HTTP_CODE=$(curl -s -o "$BODY" -w '%{http_code}' --max-time 10 \
            -X "$method" "$BASE_URL$path") || HTTP_CODE="000"
    fi
}

# json_get ПОЛЕ: значение поля верхнего уровня из последнего ответа
json_get() {
    python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))[sys.argv[2]])' "$BODY" "$1"
}

fail() {
    echo "SMOKE FAIL: $1"
    echo "Код ответа: $HTTP_CODE"
    echo "Тело ответа:"
    cat "$BODY" || true
    echo
    exit 1
}

# expect_code ШАБЛОН ОПИСАНИЕ: шаблон в стиле shell, например 201 или 2??
expect_code() {
    case "$HTTP_CODE" in
        $1) echo "OK: $2 (HTTP $HTTP_CODE)" ;;
        *) fail "$2: ожидался код $1" ;;
    esac
}

expect_equals() {
    if [ "$1" != "$2" ]; then
        fail "$3: ожидалось '$2', получено '$1'"
    fi
    echo "OK: $3 ($1)"
}

expect_number() {
    python3 -c 'import sys; from decimal import Decimal as D; sys.exit(0 if D(sys.argv[1]) == D(sys.argv[2]) else 1)' "$1" "$2" \
        || fail "$3: ожидалось $2, получено $1"
    echo "OK: $3 ($1)"
}

echo "Smoke-тест: $BASE_URL"

# 1. Health: ждём до 60 секунд
for attempt in $(seq 1 30); do
    call GET /actuator/health
    if [ "$HTTP_CODE" = "200" ] && [ "$(json_get status 2>/dev/null || true)" = "UP" ]; then
        break
    fi
    echo "Health пока не UP (попытка $attempt/30), жду 2 секунды"
    sleep 2
done
expect_code 200 "GET /actuator/health"
expect_equals "$(json_get status)" "UP" "статус health"

# 2. Создаём товар: цена 10.00, остаток 5
PRODUCT_NAME="smoke-$(date +%s)"
call POST /api/products "{\"name\":\"$PRODUCT_NAME\",\"price\":10.00,\"quantity\":5}"
expect_code 201 "создание товара"
PRODUCT_ID="$(json_get id)"
expect_equals "$(json_get quantity)" "5" "остаток нового товара"

# 3. Заказ на 2 штуки: остаток должен стать 3
call POST /api/orders "{\"items\":[{\"productId\":$PRODUCT_ID,\"quantity\":2}]}"
expect_code 201 "создание заказа"
ORDER_ID="$(json_get id)"
expect_equals "$(json_get status)" "CREATED" "статус нового заказа"
expect_number "$(json_get totalAmount)" "20.00" "сумма заказа"

call GET "/api/products/$PRODUCT_ID"
expect_code 200 "получение товара после заказа"
expect_equals "$(json_get quantity)" "3" "остаток после заказа"

# 4. Заказ больше остатка отклоняется, остаток не меняется
call POST /api/orders "{\"items\":[{\"productId\":$PRODUCT_ID,\"quantity\":1000}]}"
expect_code 409 "заказ сверх остатка"
call GET "/api/products/$PRODUCT_ID"
expect_equals "$(json_get quantity)" "3" "остаток после отклонённого заказа"

# 5. Отмена возвращает остаток, повторная отмена даёт 409
call POST "/api/orders/$ORDER_ID/cancel"
expect_code "2??" "отмена заказа"
call GET "/api/orders/$ORDER_ID"
expect_equals "$(json_get status)" "CANCELLED" "статус после отмены"
call GET "/api/products/$PRODUCT_ID"
expect_equals "$(json_get quantity)" "5" "остаток после отмены"
call POST "/api/orders/$ORDER_ID/cancel"
expect_code 409 "повторная отмена"

echo "SMOKE OK"