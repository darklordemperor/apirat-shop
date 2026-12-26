-- A shop that takes days off. Customers see its products, but cannot order until it opens again.
ALTER TABLE shops
    ADD COLUMN closed_from DATE,
    ADD COLUMN opens_on DATE,
    ADD CONSTRAINT shops_holiday CHECK ((closed_from IS NULL) = (opens_on IS NULL) AND opens_on > closed_from);
