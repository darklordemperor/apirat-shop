-- A short clip on the page of a product. The file is in the storage of the pictures, and unused_pictures counts for it too.
CREATE TABLE product_videos (
    product_id UUID PRIMARY KEY REFERENCES products (id),
    video_id UUID NOT NULL UNIQUE,
    content_type VARCHAR(20) NOT NULL,
    bytes INT NOT NULL
);
