-- Path or address of the product picture; without one the pages show the first letter of the name
ALTER TABLE products ADD COLUMN image_url VARCHAR(300);
