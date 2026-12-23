-- One per customer and shop
CREATE TABLE conversations (
    id UUID PRIMARY KEY,
    shop_id UUID NOT NULL REFERENCES shops (id),
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    customer_name VARCHAR(255) NOT NULL,
    last_message_at TIMESTAMPTZ NOT NULL,
    -- The newest message each side has seen
    customer_read_id BIGINT NOT NULL DEFAULT 0,
    shop_read_id BIGINT NOT NULL DEFAULT 0,
    UNIQUE (customer_keycloak_sub, shop_id)
);

CREATE INDEX idx_conversations_shop ON conversations (shop_id, last_message_at DESC);

-- The ids rise in the order of the messages
CREATE TABLE chat_messages (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    from_shop BOOLEAN NOT NULL,
    text VARCHAR(1000) NOT NULL,
    -- What the customer was looking at
    product_id UUID REFERENCES products (id),
    sent_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_chat_messages_conversation ON chat_messages (conversation_id, id);
