package com.example.stockflow.domain;

/**
 * Запрошенная позиция заказа: товар и количество.
 * Используется при сборке заказа, в БД не хранится.
 */
public record OrderLine(Product product, int quantity) {
}