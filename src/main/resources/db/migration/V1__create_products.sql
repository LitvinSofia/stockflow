CREATE TABLE products (
    id       BIGSERIAL      PRIMARY KEY,
    name     VARCHAR(255)   NOT NULL,
    price    NUMERIC(12, 2) NOT NULL,
    quantity INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT chk_products_quantity_non_negative CHECK (quantity >= 0),
    CONSTRAINT chk_products_price_non_negative CHECK (price >= 0)
);