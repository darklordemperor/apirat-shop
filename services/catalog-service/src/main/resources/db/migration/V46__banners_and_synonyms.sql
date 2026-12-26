-- Wide pictures on the home page that lead somewhere in the shop
CREATE TABLE banners (
    id UUID PRIMARY KEY,
    -- Read out instead of the picture
    title VARCHAR(100) NOT NULL,
    link VARCHAR(300) NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    -- Null for no end
    ends_at TIMESTAMPTZ,
    -- Customers see no banner without a picture
    picture_id UUID UNIQUE,
    content_type VARCHAR(20),
    has_small BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK (ends_at > starts_at)
);

-- Words that mean the same, in small letters: who searches for one finds the others too
CREATE TABLE search_synonyms (
    id UUID PRIMARY KEY,
    words TEXT[] NOT NULL
);

-- What customers searched for without finding it, counted like search_terms but kept for 30 days
CREATE TABLE missed_searches (
    day DATE NOT NULL,
    term VARCHAR(50) NOT NULL,
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    PRIMARY KEY (day, term, customer_keycloak_sub)
);

CREATE INDEX idx_missed_searches_customer ON missed_searches (customer_keycloak_sub);
