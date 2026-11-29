package com.example.stockflow.support;

import com.example.stockflow.domain.Product;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

/**
 * Фабрика товаров для тестов. У Product нет сеттера id, поэтому id задаётся через рефлексию.
 */
public final class TestProducts {

    private TestProducts() {
    }

    public static Product product(Long id, String name, String price, int quantity) {
        Product product = new Product(name, new BigDecimal(price), quantity);
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }
}