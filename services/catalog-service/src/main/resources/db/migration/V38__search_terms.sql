-- What customers searched for, to show what many look for. One customer counts once a day for a term, so nobody can push
-- a term alone. Rows older than a week are deleted.
CREATE TABLE search_terms (
    day DATE NOT NULL,
    term VARCHAR(50) NOT NULL,
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    PRIMARY KEY (day, term, customer_keycloak_sub)
);

CREATE INDEX idx_search_terms_customer ON search_terms (customer_keycloak_sub);
