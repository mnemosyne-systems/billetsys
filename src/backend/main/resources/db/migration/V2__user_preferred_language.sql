-- Eclipse Public License - v 2.0
--
-- THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
-- PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
-- OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.

-- #267 adds this nullable field to User. Preserve the column and saved choices
-- when localization was installed before Flyway took over schema management.
ALTER TABLE users ADD COLUMN IF NOT EXISTS preferred_language varchar(2);
