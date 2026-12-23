-- What is left in a wallet when its owner deletes the account, and agreed to lose it
ALTER TABLE wallet_entries DROP CONSTRAINT wallet_entries_kind_check;
ALTER TABLE wallet_entries ADD CONSTRAINT wallet_entries_kind_check
    CHECK (kind IN ('TOP_UP', 'PAYMENT', 'REFUND', 'SALE', 'WITHDRAWAL', 'FORFEITED'));
