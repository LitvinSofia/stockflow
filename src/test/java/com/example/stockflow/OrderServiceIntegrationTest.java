package com.example.stockflow;

import com.example.stockflow.domain.OrderStatus;
import com.example.stockflow.dto.CreateOrderRequest;
import com.example.stockflow.dto.OrderItemRequest;
import com.example.stockflow.dto.OrderResponse;
import com.example.stockflow.exception.InsufficientStockException;
import com.example.stockflow.exception.OrderAlreadyCancelledException;
import com.example.stockflow.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private OrderService orderService;

    @Test
    void createOrder_deductsStockAndStoresOrder() {
        Long bolt = createProduct("Bolt M8", "12.50", 100);
        Long nut = createProduct("Nut M8", "3.20", 5);

        OrderResponse order = orderService.create(new CreateOrderRequest(List.of(
                new OrderItemRequest(bolt, 10),
                new OrderItemRequest(nut, 1))));

        assertThat(order.status()).isEqualTo(OrderStatus.CREATED);
        assertThat(order.totalAmount()).isEqualByComparingTo(new BigDecimal("128.20"));
        assertThat(stockOf(bolt)).isEqualTo(90);
        assertThat(stockOf(nut)).isEqualTo(4);
        assertThat(countOrders()).isEqualTo(1);
        assertThat(countOrderItems()).isEqualTo(2);
    }

    @Test
    void createOrder_withInsufficientStock_rollsBackEverything() {
        Long bolt = createProduct("Bolt M8", "12.50", 100);
        Long nut = createProduct("Nut M8", "3.20", 4);

        // товар bolt обрабатывается первым и списывается, на nut остатка не хватает:
        // откат должен вернуть и списание по bolt
        assertThatThrownBy(() -> orderService.create(new CreateOrderRequest(List.of(
                new OrderItemRequest(bolt, 10),
                new OrderItemRequest(nut, 10)))))
                .isInstanceOf(InsufficientStockException.class);

        assertThat(stockOf(bolt)).isEqualTo(100);
        assertThat(stockOf(nut)).isEqualTo(4);
        assertThat(countOrders()).isZero();
        assertThat(countOrderItems()).isZero();
    }

    @Test
    void cancel_restoresStock_andSecondCancelIsRejectedWithoutSecondRestore() {
        Long bolt = createProduct("Bolt M8", "12.50", 100);
        OrderResponse order = orderService.create(new CreateOrderRequest(List.of(
                new OrderItemRequest(bolt, 10))));
        assertThat(stockOf(bolt)).isEqualTo(90);

        OrderResponse cancelled = orderService.cancel(order.id());

        assertThat(cancelled.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(stockOf(bolt)).isEqualTo(100);

        assertThatThrownBy(() -> orderService.cancel(order.id()))
                .isInstanceOf(OrderAlreadyCancelledException.class);
        assertThat(stockOf(bolt)).isEqualTo(100);
    }

    @Test
    void databaseCheckConstraint_blocksNegativeStock_evenBypassingApplication() {
        Long bolt = createProduct("Bolt M8", "12.50", 5);

        assertThatThrownBy(() ->
                jdbcTemplate.update("UPDATE products SET quantity = quantity - 10 WHERE id = ?", bolt))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(stockOf(bolt)).isEqualTo(5);
    }

    @Test
    void concurrentOrders_neverOversell() throws Exception {
        int stock = 10;
        int threads = 25;
        Long bolt = createProduct("Bolt M8", "12.50", stock);

        List<Throwable> errors = runConcurrently(threads, i ->
                orderService.create(new CreateOrderRequest(List.of(new OrderItemRequest(bolt, 1)))));

        int successes = threads - errors.size();
        assertThat(errors).allMatch(e -> e instanceof InsufficientStockException);
        assertThat(successes).isEqualTo(stock);
        assertThat(stockOf(bolt)).isZero();
        assertThat(countOrders()).isEqualTo(stock);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM order_items", Integer.class)).isEqualTo(stock);
    }

    @Test
    void concurrentOrders_withOppositeItemOrder_doNotDeadlock() throws Exception {
        int stock = 1000;
        int threads = 40;
        Long first = createProduct("Product A", "1.00", stock);
        Long second = createProduct("Product B", "2.00", stock);

        // чётные потоки передают позиции в порядке A, B, нечётные в порядке B, A
        List<Throwable> errors = runConcurrently(threads, i -> {
            List<OrderItemRequest> items = (i % 2 == 0)
                    ? List.of(new OrderItemRequest(first, 1), new OrderItemRequest(second, 1))
                    : List.of(new OrderItemRequest(second, 1), new OrderItemRequest(first, 1));
            orderService.create(new CreateOrderRequest(items));
        });

        assertThat(errors).isEmpty();
        assertThat(stockOf(first)).isEqualTo(stock - threads);
        assertThat(stockOf(second)).isEqualTo(stock - threads);
        assertThat(countOrders()).isEqualTo(threads);
    }

    @Test
    void concurrentCancels_restoreStockExactlyOnce() throws Exception {
        int stock = 10;
        int threads = 10;
        Long bolt = createProduct("Bolt M8", "12.50", stock);
        OrderResponse order = orderService.create(new CreateOrderRequest(List.of(
                new OrderItemRequest(bolt, stock))));
        assertThat(stockOf(bolt)).isZero();

        List<Throwable> errors = runConcurrently(threads, i -> orderService.cancel(order.id()));

        assertThat(errors).hasSize(threads - 1);
        assertThat(errors).allMatch(e -> e instanceof OrderAlreadyCancelledException);
        assertThat(stockOf(bolt)).isEqualTo(stock);
        assertThat(orderService.getById(order.id()).status()).isEqualTo(OrderStatus.CANCELLED);
    }
}