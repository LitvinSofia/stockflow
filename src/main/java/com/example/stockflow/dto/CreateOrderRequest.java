package com.example.stockflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateOrderRequest(

        @NotEmpty(message = "items must not be empty")
        @Size(max = 100, message = "order must not contain more than 100 items")
        List<@NotNull(message = "item must not be null") @Valid OrderItemRequest> items
) {
}