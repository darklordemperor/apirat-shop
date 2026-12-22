-- Coupons can make an order free; cancelling it still records a refund, of nothing
ALTER TABLE refunds
    DROP CONSTRAINT refunds_amount_check,
    ADD CONSTRAINT refunds_amount_check CHECK (amount >= 0);
