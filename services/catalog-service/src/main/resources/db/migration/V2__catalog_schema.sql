-- Local copy of user moderation state. Kept even for users without a shop, because user.blocked.v1
-- and user.seller-approved.v1 are separate topics and can arrive in either order.
CREATE TABLE user_block_states (
    user_id UUID PRIMARY KEY,
    blocked BOOLEAN NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE shops (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL UNIQUE,
    owner_keycloak_sub VARCHAR(128) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    shipping_fee NUMERIC(19, 2) NOT NULL DEFAULT 0 CHECK (shipping_fee >= 0),
    is_mall BOOLEAN NOT NULL DEFAULT FALSE,
    seller_blocked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE categories (
    id UUID PRIMARY KEY,
    slug VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    position INT NOT NULL
);

INSERT INTO categories (id, slug, name, position) VALUES
    ('0193f000-0000-7000-8000-000000000001', 'electronics',   'อิเล็กทรอนิกส์',       1),
    ('0193f000-0000-7000-8000-000000000002', 'fashion',       'แฟชั่น',               2),
    ('0193f000-0000-7000-8000-000000000003', 'home-living',   'บ้านและการใช้ชีวิต',    3),
    ('0193f000-0000-7000-8000-000000000004', 'food-beverage', 'อาหารและเครื่องดื่ม',   4),
    ('0193f000-0000-7000-8000-000000000005', 'health-beauty', 'สุขภาพและความงาม',     5),
    ('0193f000-0000-7000-8000-000000000006', 'sports-hobby',  'กีฬาและงานอดิเรก',     6);

CREATE TABLE products (
    id UUID PRIMARY KEY,
    shop_id UUID NOT NULL REFERENCES shops (id),
    category_id UUID NOT NULL REFERENCES categories (id),
    slug VARCHAR(120) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(5000) NOT NULL,
    blocked BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_products_shop ON products (shop_id, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_products_category ON products (category_id, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_products_newest ON products (created_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE product_option_groups (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products (id),
    name VARCHAR(50) NOT NULL,
    position INT NOT NULL,
    UNIQUE (product_id, position)
);

CREATE TABLE product_option_values (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL REFERENCES product_option_groups (id) ON DELETE CASCADE,
    value VARCHAR(50) NOT NULL,
    position INT NOT NULL,
    UNIQUE (group_id, position)
);

CREATE TABLE product_variants (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products (id),
    shop_id UUID NOT NULL REFERENCES shops (id),
    sku VARCHAR(64) NOT NULL,
    price NUMERIC(19, 2) NOT NULL CHECK (price > 0),
    -- One value per option group, in group order. Empty for the default variant.
    option_values TEXT[] NOT NULL,
    position INT NOT NULL,
    -- Variants are retired, never deleted: carts, stock and orders refer to them by id
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX uq_product_variants_active_options
    ON product_variants (product_id, option_values) WHERE active;
CREATE UNIQUE INDEX uq_product_variants_active_sku
    ON product_variants (shop_id, sku) WHERE active;
