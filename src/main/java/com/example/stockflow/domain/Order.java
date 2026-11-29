package com.example.stockflow.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {
        // нужен JPA
    }

    /**
     * Собирает новый заказ в статусе CREATED: проверяет позиции, фиксирует цены товаров
     * на момент заказа и считает итоговую сумму.
     * Наличие товара на складе здесь не проверяется и остатки не списываются: это делает сервис в одной транзакции.
     *
     * @throws IllegalArgumentException если список пуст, количество не положительное,
     *                                  товар не сохранён в БД или встречается дважды
     */
    public static Order place(List<OrderLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one item");
        }

        Order order = new Order();
        order.status = OrderStatus.CREATED;
        order.createdAt = Instant.now();

        Set<Long> seenProductIds = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;

        for (OrderLine line : lines) {
            Product product = line.product();
            if (product == null || product.getId() == null) {
                throw new IllegalArgumentException("Order item must reference a persisted product");
            }
            if (line.quantity() <= 0) {
                throw new IllegalArgumentException(
                        "Quantity for product " + product.getId() + " must be positive");
            }
            if (!seenProductIds.add(product.getId())) {
                throw new IllegalArgumentException(
                        "Product " + product.getId() + " is listed more than once");
            }

            OrderItem item = new OrderItem(order, product, line.quantity(), product.getPrice());
            order.items.add(item);
            total = total.add(item.getLineTotal());
        }

        order.totalAmount = total.setScale(2, RoundingMode.UNNECESSARY);
        return order;
    }

    public Long getId() {
        return id;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}