package com.example.stockflow;

import com.example.stockflow.dto.CreateProductRequest;
import com.example.stockflow.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Базовый класс интеграционных тестов: настоящая PostgreSQL в Testcontainers.
 * Контейнер один на весь прогон тестов, останавливается автоматически при выходе из JVM.
 */
@SpringBootTest
public abstract class AbstractIntegrationTest {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected ProductService productService;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE order_items, orders, products RESTART IDENTITY CASCADE");
    }

    protected Long createProduct(String name, String price, int quantity) {
        return productService.create(new CreateProductRequest(name, new BigDecimal(price), quantity)).id();
    }

    protected int stockOf(Long productId) {
        return jdbcTemplate.queryForObject("SELECT quantity FROM products WHERE id = ?", Integer.class, productId);
    }

    protected int countOrders() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM orders", Integer.class);
    }

    protected int countOrderItems() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM order_items", Integer.class);
    }

    /**
     * Запускает {@code task} в {@code threads} потоках одновременно (после общего старта по защёлке).
     * Возвращает исключения, которыми завершились потоки. Успешные потоки в список не попадают.
     */
    protected static List<Throwable> runConcurrently(int threads, IntConsumer task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Throwable>> futures = new ArrayList<>();

            for (int i = 0; i < threads; i++) {
                final int index = i;
                Callable<Throwable> job = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        task.accept(index);
                        return null;
                    } catch (Throwable t) {
                        return t;
                    }
                };
                futures.add(pool.submit(job));
            }

            assertThat(ready.await(30, TimeUnit.SECONDS)).as("all threads started").isTrue();
            start.countDown();

            List<Throwable> errors = new ArrayList<>();
            for (Future<Throwable> future : futures) {
                // таймаут нужен, чтобы взаимная блокировка превратилась в падение теста, а не в зависание
                Throwable error = future.get(60, TimeUnit.SECONDS);
                if (error != null) {
                    errors.add(error);
                }
            }
            return errors;
        } finally {
            pool.shutdownNow();
        }
    }
}