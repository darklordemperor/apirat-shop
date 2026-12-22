CREATE TABLE cart_items (
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    variant_id UUID NOT NULL,
    quantity INT NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    added_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (customer_keycloak_sub, variant_id)
);

-- One checkout = one payment, split into one order per shop
CREATE TABLE checkouts (
    id UUID PRIMARY KEY,
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_fingerprint CHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'PAID', 'CANCELLED')),
    cancel_reason VARCHAR(32),
    merchandise_total NUMERIC(19, 2) NOT NULL,
    shipping_total NUMERIC(19, 2) NOT NULL,
    grand_total NUMERIC(19, 2) NOT NULL,
    recipient_name VARCHAR(100) NOT NULL,
    recipient_phone VARCHAR(20) NOT NULL,
    shipping_address VARCHAR(500) NOT NULL,
    payment_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (customer_keycloak_sub, idempotency_key),
    CHECK (grand_total = merchandise_total + shipping_total)
);

CREATE INDEX idx_checkouts_payment_deadline ON checkouts (payment_expires_at) WHERE status = 'PENDING_PAYMENT';

CREATE TABLE orders (
    id UUID PRIMARY KEY,
    checkout_id UUID NOT NULL REFERENCES checkouts (id),
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    shop_id UUID NOT NULL,
    shop_name VARCHAR(100) NOT NULL,
    seller_keycloak_sub VARCHAR(128) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (
        status IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'PAID', 'SHIPPED', 'COMPLETED', 'CANCELLED')),
    subtotal NUMERIC(19, 2) NOT NULL,
    shipping_fee NUMERIC(19, 2) NOT NULL,
    total NUMERIC(19, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (checkout_id, shop_id)
);

CREATE INDEX idx_orders_customer ON orders (customer_keycloak_sub, created_at DESC);

-- Name, options and price are copied at checkout, so later catalog edits never change an order
CREATE TABLE order_items (
    order_id UUID NOT NULL REFERENCES orders (id),
    variant_id UUID NOT NULL,
    product_id UUID NOT NULL,
    product_slug VARCHAR(120) NOT NULL,
    product_name VARCHAR(150) NOT NULL,
    option_label VARCHAR(400) NOT NULL,
    sku VARCHAR(64) NOT NULL,
    unit_price NUMERIC(19, 2) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    position INT NOT NULL,
    PRIMARY KEY (order_id, variant_id)
);
