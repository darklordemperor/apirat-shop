-- The files are in an object storage now (S3); this table keeps what is known about them. A job moves the older ones,
-- until then they are read from here.
ALTER TABLE product_pictures ALTER COLUMN content DROP NOT NULL;
ALTER TABLE product_pictures ADD COLUMN has_small BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE product_pictures SET has_small = TRUE WHERE small_content IS NOT NULL;
CREATE INDEX idx_product_pictures_to_move ON product_pictures (id) WHERE content IS NOT NULL;

-- The storage takes no part in transactions. A picture is noted here before it is sent there and whenever nothing
-- uses it any more, so no file can be forgotten.
CREATE TABLE unused_pictures (
    picture_id UUID PRIMARY KEY,
    delete_after TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_unused_pictures_due ON unused_pictures (delete_after);

-- A message is a text or a picture
ALTER TABLE chat_messages ADD COLUMN picture_id UUID;
