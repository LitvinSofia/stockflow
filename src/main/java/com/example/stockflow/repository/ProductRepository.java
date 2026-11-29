package com.example.stockflow.repository;

import com.example.stockflow.domain.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /**
     * Атомарно списывает остаток. Возвращает 1, если списание выполнено,
     * и 0, если товара не хватает (остаток не меняется).
     */
    @Modifying
    @Query("UPDATE Product p SET p.quantity = p.quantity - :qty "
            + "WHERE p.id = :id AND p.quantity >= :qty")
    int decreaseStock(@Param("id") Long id, @Param("qty") int qty);

    /**
     * Возвращает остаток на склад. Возвращает количество изменённых строк (1, если товар существует).
     */
    @Modifying
    @Query("UPDATE Product p SET p.quantity = p.quantity + :qty WHERE p.id = :id")
    int increaseStock(@Param("id") Long id, @Param("qty") int qty);
}