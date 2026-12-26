-- The row stays without any personal data: memberships that were paid point to it, and a login that is still valid for
-- some minutes must not create the account again
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMPTZ;
