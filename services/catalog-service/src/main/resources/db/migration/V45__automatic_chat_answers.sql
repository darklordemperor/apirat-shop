-- What a shop answers by itself while it is closed. Without a row it answers nothing.
CREATE TABLE shop_auto_replies (
    shop_id UUID PRIMARY KEY REFERENCES shops (id),
    text VARCHAR(500) NOT NULL,
    -- 1 is Monday, as in ISO 8601
    open_days SMALLINT[] NOT NULL,
    opens_at TIME NOT NULL,
    closes_at TIME NOT NULL
);

ALTER TABLE chat_messages ADD COLUMN automatic BOOLEAN NOT NULL DEFAULT FALSE;

-- How shops answered their customers lately; counted again every hour. Only shops with enough questions have a row.
CREATE TABLE shop_response_times (
    shop_id UUID PRIMARY KEY REFERENCES shops (id),
    answered_percent INT NOT NULL,
    typical_minutes INT
);
