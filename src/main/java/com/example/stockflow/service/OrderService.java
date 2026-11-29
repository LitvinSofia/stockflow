package com.example.stockflow.service;

import com.example.stockflow.domain.Order;
import com.example.stockflow.domain.OrderItem;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;

    public OrderService(OrderRepository orderRepository, ProductRepository productRepository) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
    }

    /**
     * Создаёт заказ и списывает остатки в одной транзакции.
     * Любое исключение (в том числе нехватка товара) откатывает всю транзакцию:
     * заказ не сохраняется, уже выполненные списания отменяются.
     */
    @Transactional
    public OrderResponse create(CreateOrderRequest request) {
        // Фиксированный порядок обработки (по productId) исключает взаимные блокировки
        // между параллельными заказами с пересекающимися товарами.
        List<OrderItemRequest> items = request.items().stream()
                .sorted(Comparator.comparing(OrderItemRequest::productId))
                .toList();

        rejectDuplicates(items);
        Map<Long, Product> products = loadProducts(items);

        List<OrderLine> lines = new ArrayList<>();
        for (OrderItemRequest item : items) {
            int updated = productRepository.decreaseStock(item.productId(), item.quantity());
            if (updated == 0) {
                throw new InsufficientStockException(item.productId(), item.quantity());
            }
            lines.add(new OrderLine(products.get(item.productId()), item.quantity()));
        }

        Order saved = orderRepository.save(Order.place(lines));
        return OrderResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public OrderResponse getById(Long id) {
        return orderRepository.findWithItemsById(id)
                .map(OrderResponse::from)
                .orElseThrow(() -> notFound(id));
    }

    /**
     * Отменяет заказ и возвращает остатки. Смена статуса делается атомарным условным UPDATE,
     * поэтому при двух параллельных отменах остатки вернутся только один раз.
     */
    @Transactional
    public OrderResponse cancel(Long id) {
        int updated = orderRepository.updateStatus(id, OrderStatus.CREATED, OrderStatus.CANCELLED);
        if (updated == 0) {
            if (!orderRepository.existsById(id)) {
                throw notFound(id);
            }
            throw new OrderAlreadyCancelledException(id);
        }

        Order order = orderRepository.findWithItemsById(id).orElseThrow(() -> notFound(id));

        List<OrderItem> items = order.getItems().stream()
                .sorted(Comparator.comparing((OrderItem item) -> item.getProduct().getId()))
                .toList();
        for (OrderItem item : items) {
            Long productId = item.getProduct().getId();
            if (productRepository.increaseStock(productId, item.getQuantity()) == 0) {
                throw new IllegalStateException("Product " + productId + " not found while restoring stock");
            }
        }
        return OrderResponse.from(order);
    }

    private void rejectDuplicates(List<OrderItemRequest> items) {
        Set<Long> seen = new HashSet<>();
        for (OrderItemRequest item : items) {
            if (!seen.add(item.productId())) {
                throw new InvalidOrderException("Product " + item.productId() + " is listed more than once");
            }
        }
    }

    private Map<Long, Product> loadProducts(List<OrderItemRequest> items) {
        List<Long> ids = items.stream().map(OrderItemRequest::productId).toList();
        Map<Long, Product> products = productRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        for (Long id : ids) {
            if (!products.containsKey(id)) {
                throw new InvalidOrderException("Product with id " + id + " not found");
            }
        }
        return products;
    }

    private ResourceNotFoundException notFound(Long id) {
        return new ResourceNotFoundException("Order with id " + id + " not found");
    }
}