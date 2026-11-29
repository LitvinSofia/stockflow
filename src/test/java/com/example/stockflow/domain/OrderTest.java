package com.example.stockflow.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static com.example.stockflow.support.TestProducts.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {

    @Test
    void place_buildsOrderWithTotalAndPriceSnapshot() {
        Product bolt = product(2L, "Bolt M8", "12.50", 100);
        Product nut = product(3L, "Nut M8", "3.20", 5);

        Order order = Order.place(List.of(new OrderLine(bolt, 10), new OrderLine(nut, 1)));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(order.getCreatedAt()).isNotNull();
        assertThat(order.getTotalAmount()).isEqualTo(new BigDecimal("128.20"));
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getItems().get(0).getUnitPrice()).isEqualTo(new BigDecimal("12.50"));
        assertThat(order.getItems().get(0).getLineTotal()).isEqualTo(new BigDecimal("125.00"));
        assertThat(order.getItems().get(1).getQuantity()).isEqualTo(1);
    }

    @Test
    void place_rejectsEmptyList() {
        assertThatThrownBy(() -> Order.place(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one item");
    }

    @Test
    void place_rejectsNullList() {
        assertThatThrownBy(() -> Order.place(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void place_rejectsNonPositiveQuantity() {
        Product bolt = product(2L, "Bolt M8", "12.50", 100);

        assertThatThrownBy(() -> Order.place(List.of(new OrderLine(bolt, 0))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be positive");
    }

    @Test
    void place_rejectsDuplicateProduct() {
        Product bolt = product(2L, "Bolt M8", "12.50", 100);

        assertThatThrownBy(() -> Order.place(List.of(new OrderLine(bolt, 1), new OrderLine(bolt, 2))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than once");
    }

    @Test
    void place_rejectsProductWithoutId() {
        Product notSaved = new Product("Ghost", new BigDecimal("1.00"), 1);

        assertThatThrownBy(() -> Order.place(List.of(new OrderLine(notSaved, 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("persisted product");
    }

    @Test
    void getItems_isUnmodifiable() {
        Product bolt = product(2L, "Bolt M8", "12.50", 100);
        Order order = Order.place(List.of(new OrderLine(bolt, 1)));

        assertThatThrownBy(() -> order.getItems().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }
}