-- The other services compare their records with ours once a day, however many instances run
CREATE TABLE book_statements (
    day DATE PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL
);
