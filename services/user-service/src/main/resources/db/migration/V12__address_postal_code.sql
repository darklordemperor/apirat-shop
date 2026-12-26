-- Decides the shipping fee, so it is asked for on its own. NULL when the address did not end with one.
ALTER TABLE delivery_addresses ADD COLUMN postal_code CHAR(5);

UPDATE delivery_addresses
   SET postal_code = substring(address FROM '([1-9][0-9]{4})\s*$'),
       address = regexp_replace(address, '\s+[1-9][0-9]{4}\s*$', '')
 WHERE address ~ '\S\s+[1-9][0-9]{4}\s*$';
