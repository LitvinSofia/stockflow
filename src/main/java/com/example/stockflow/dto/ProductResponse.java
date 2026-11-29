package com.example.stockflow.dto;

import com.example.stockflow.domain.Product;

import java.math.BigDecimal;

public record ProductResponse(Long id, String name, BigDecimal price, int quantity) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getPrice(),
                product.getQuantity()
        );
    }
}