-- Pictures that customers add to their reviews, in the order in which they were added
CREATE TABLE review_pictures (
    id UUID PRIMARY KEY,
    review_id UUID NOT NULL REFERENCES reviews (id),
    content_type VARCHAR(20) NOT NULL,
    has_small BOOLEAN NOT NULL,
    added_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_review_pictures_review ON review_pictures (review_id, added_at);
