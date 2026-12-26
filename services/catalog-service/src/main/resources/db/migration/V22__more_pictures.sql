-- More pictures of a product, shown in the order in which they were added. Orders never point to them, so they are
-- deleted at once.
ALTER TABLE product_pictures ADD COLUMN in_gallery BOOLEAN NOT NULL DEFAULT FALSE;

-- For lists. Null when the picture is small already or could not be made smaller; the original is sent then.
ALTER TABLE product_pictures ADD COLUMN small_content BYTEA;
ALTER TABLE product_pictures ALTER COLUMN small_content SET STORAGE EXTERNAL;
