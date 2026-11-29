package com.example.stockflow.service;

import com.example.stockflow.domain.Order;
import com.example.stockflow.domain.OrderLine;
import com.example.stockflow.domain.OrderStatus;
import com.example.stockflow.domain.Product;
import com.example.stockflow.dto.CreateOrderRequest;
import com.example.stockflow.dto.OrderItemRequest;
import com.example.stockflow.dto.OrderResponse;
import com.example.stockflow.exception.InsufficientStockException;
import com.example.stockflow.exception.InvalidOrderException;
import com.example.stockflow.exception.OrderAlreadyCancelledException;
import com.example.stockflow.exception.ResourceNotFoundException;
import com.example.stockflow.repository.OrderRepository;
import com.example.stockflow.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.example.stockflow.support.TestProducts.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private OrderService orderService;

    // ---------- create ----------

    @Test
    void create_deductsStockInProductIdOrder_andSavesOrder() {
        Product bolt = product(2L, "Bolt M8", "12.50", 100);
        Product nut = product(3L, "Nut M8", "3.20", 5);
        when(productRepository.findAllById(any())).thenReturn(List.of(nut, bolt));
        when(productRepository.decreaseStock(anyLong(), anyInt())).thenReturn(1);
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // позиции переданы в «неправильном» порядке: сервис должен отсортировать их по productId
        CreateOrderRequest request = new CreateOrderRequest(List.of(
                new OrderItemRequest(3L, 1),
                new OrderItemRequest(2L, 10)));

        OrderResponse response = orderService.create(request);

        InOrder inOrder = inOrder(productRepository);
        inOrder.verify(productRepository).decreaseStock(2L, 10);
        inOrder.verify(productRepository).decreaseStock(3L, 1);
        verify(orderRepository).save(any(Order.class));

        assertThat(response.status()).isEqualTo(OrderStatus.CREATED);
        assertThat(response.totalAmount()).isEqualTo(new BigDecimal("128.20"));
        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).productId()).isEqualTo(2L);
    }

    @Test
    void create_throwsWhenStockIsInsufficient_andDoesNotSaveOrder() {
        Product bolt = product(2L, "Bolt M8", "12.50", 100);
        Product nut = product(3L, "Nut M8", "3.20", 4);
        when(productRepository.findAllById(any())).thenReturn(List.of(bolt, nut));
        when(productRepository.decreaseStock(2L, 10)).thenReturn(1);
        when(productRepository.decreaseStock(3L, 10)).thenReturn(0);

        CreateOrderRequest request = new CreateOrderRequest(List.of(
                new OrderItemRequest(2L, 10),
                new OrderItemRequest(3L, 10)));

        assertThatThrownBy(() -> orderService.create(request))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("product 3");

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void create_rejectsDuplicateProducts_withoutTouchingStorage() {
        CreateOrderRequest request = new CreateOrderRequest(List.of(
                new OrderItemRequest(2L, 1),
                new OrderItemRequest(2L, 1)));

        assertThatThrownBy(() -> orderService.create(request))
                .isInstanceOf(InvalidOrderException.class)
                .hasMessageContaining("more than once");

        verifyNoInteractions(productRepository, orderRepository);
    }

    @Test
    void create_rejectsUnknownProduct_beforeDeductingStock() {
        when(productRepository.findAllById(any()))
                .thenReturn(List.of(product(2L, "Bolt M8", "12.50", 100)));

        CreateOrderRequest request = new CreateOrderRequest(List.of(
                new OrderItemRequest(2L, 1),
                new OrderItemRequest(9999L, 1)));

        assertThatThrownBy(() -> orderService.create(request))
                .isInstanceOf(InvalidOrderException.class)
                .hasMessage("Product with id 9999 not found");

        verify(productRepository, never()).decreaseStock(anyLong(), anyInt());
        verify(orderRepository, never()).save(any(Order.class));
    }

    // ---------- getById ----------

    @Test
    void getById_throwsWhenNotFound() {
        when(orderRepository.findWithItemsById(9999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getById(9999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order with id 9999 not found");
    }

    // ---------- cancel ----------

    @Test
    void cancel_restoresStockForEveryItem_inProductIdOrder() {
        Product bolt = product(2L, "Bolt M8", "12.50", 90);
        Product nut = product(3L, "Nut M8", "3.20", 4);
        Order order = Order.place(List.of(new OrderLine(nut, 1), new OrderLine(bolt, 10)));
        when(orderRepository.updateStatus(5L, OrderStatus.CREATED, OrderStatus.CANCELLED)).thenReturn(1);
        when(orderRepository.findWithItemsById(5L)).thenReturn(Optional.of(order));
        when(productRepository.increaseStock(anyLong(), anyInt())).thenReturn(1);

        orderService.cancel(5L);

        InOrder inOrder = inOrder(productRepository);
        inOrder.verify(productRepository).increaseStock(2L, 10);
        inOrder.verify(productRepository).increaseStock(3L, 1);
    }

    @Test
    void cancel_throwsWhenAlreadyCancelled_andDoesNotRestoreStock() {
        when(orderRepository.updateStatus(5L, OrderStatus.CREATED, OrderStatus.CANCELLED)).thenReturn(0);
        when(orderRepository.existsById(5L)).thenReturn(true);

        assertThatThrownBy(() -> orderService.cancel(5L))
                .isInstanceOf(OrderAlreadyCancelledException.class)
                .hasMessage("Order 5 is already cancelled");

        verify(productRepository, never()).increaseStock(anyLong(), anyInt());
    }

    @Test
    void cancel_throwsWhenOrderNotFound() {
        when(orderRepository.updateStatus(9999L, OrderStatus.CREATED, OrderStatus.CANCELLED)).thenReturn(0);
        when(orderRepository.existsById(9999L)).thenReturn(false);

        assertThatThrownBy(() -> orderService.cancel(9999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order with id 9999 not found");

        verify(productRepository, never()).increaseStock(anyLong(), anyInt());
    }
}