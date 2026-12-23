-- Taken off the shop by its seller for a while. Unlike "blocked", which only an admin changes.
ALTER TABLE products ADD COLUMN hidden BOOLEAN NOT NULL DEFAULT FALSE;
