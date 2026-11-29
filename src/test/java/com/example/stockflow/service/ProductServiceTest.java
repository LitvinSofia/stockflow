package com.example.stockflow.service;

import com.example.stockflow.domain.Product;
import com.example.stockflow.dto.CreateProductRequest;
import com.example.stockflow.dto.ProductResponse;
import com.example.stockflow.exception.ResourceNotFoundException;
import com.example.stockflow.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.example.stockflow.support.TestProducts.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void create_trimsNameAndNormalizesPrice() {
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProductResponse response = productService.create(
                new CreateProductRequest("  Bolt M8  ", new BigDecimal("12.5"), 100));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        Product saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Bolt M8");
        assertThat(saved.getPrice()).isEqualTo(new BigDecimal("12.50"));
        assertThat(saved.getQuantity()).isEqualTo(100);

        assertThat(response.name()).isEqualTo("Bolt M8");
        assertThat(response.price()).isEqualTo(new BigDecimal("12.50"));
        assertThat(response.quantity()).isEqualTo(100);
    }

    @Test
    void getById_returnsProduct() {
        when(productRepository.findById(2L))
                .thenReturn(Optional.of(product(2L, "Bolt M8", "12.50", 100)));

        ProductResponse response = productService.getById(2L);

        assertThat(response.id()).isEqualTo(2L);
        assertThat(response.name()).isEqualTo("Bolt M8");
    }

    @Test
    void getById_throwsWhenNotFound() {
        when(productRepository.findById(9999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getById(9999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product with id 9999 not found");
    }

    @Test
    void getAll_returnsProductsSortedById() {
        when(productRepository.findAll(Sort.by("id"))).thenReturn(List.of(
                product(2L, "Bolt M8", "12.50", 100),
                product(3L, "Nut M8", "3.20", 5)));

        List<ProductResponse> result = productService.getAll();

        assertThat(result).extracting(ProductResponse::id).containsExactly(2L, 3L);
    }
}