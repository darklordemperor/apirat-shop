-- What customers ask before they buy. Everybody sees a question as soon as the shop has answered it.
CREATE TABLE product_questions (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    customer_name VARCHAR(10) NOT NULL,
    text VARCHAR(500) NOT NULL,
    asked_at TIMESTAMPTZ NOT NULL,
    answer VARCHAR(1000),
    answered_at TIMESTAMPTZ,
    CONSTRAINT product_questions_answer CHECK ((answer IS NULL) = (answered_at IS NULL))
);

CREATE INDEX idx_product_questions_newest ON product_questions (product_id, asked_at DESC, id);
CREATE INDEX idx_product_questions_customer ON product_questions (customer_keycloak_sub, product_id);

-- Questions can be reported as well
ALTER TABLE content_reports ADD COLUMN question_id UUID REFERENCES product_questions (id) ON DELETE CASCADE;
CREATE INDEX idx_content_reports_question ON content_reports (question_id) WHERE question_id IS NOT NULL;
DROP INDEX uq_content_reports_open;
CREATE UNIQUE INDEX uq_content_reports_open
    ON content_reports (product_id, review_id, question_id, reporter_keycloak_sub)
    NULLS NOT DISTINCT WHERE status = 'OPEN';
