-- Только чтение. Выполнить на базе сайта до смены плагина, пока старые таблицы доступны.
SELECT t.TABLE_NAME, t.ENGINE, c.COLUMN_NAME, c.COLUMN_TYPE, c.IS_NULLABLE,
       c.COLUMN_KEY, c.COLLATION_NAME
FROM information_schema.TABLES t JOIN information_schema.COLUMNS c USING (TABLE_SCHEMA, TABLE_NAME)
WHERE t.TABLE_SCHEMA = DATABASE() AND t.TABLE_NAME = 'users'
  AND c.COLUMN_NAME IN ('name','uuid','souls');

SELECT name, uuid, souls FROM users
WHERE souls IS NULL OR souls < 0 OR souls > 2147483647
   OR (uuid IS NULL AND souls <> 0)
   OR (uuid IS NOT NULL AND uuid NOT REGEXP '^[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}$');

SELECT status, COUNT(*) AS operations
FROM purchase_deliveries
WHERE kind = 'SOULS' AND status NOT IN ('DELIVERED','CANCELLED','FAILED')
GROUP BY status;

SELECT p.uuid COLLATE utf8mb4_unicode_ci AS uuid, u.name, p.points AS game_balance, u.souls AS site_balance
FROM playerpoints_points p LEFT JOIN users u
ON u.uuid COLLATE utf8mb4_unicode_ci = p.uuid COLLATE utf8mb4_unicode_ci
WHERE u.uuid IS NULL OR NOT (p.points <=> u.souls)
UNION ALL
SELECT u.uuid COLLATE utf8mb4_unicode_ci AS uuid, u.name, NULL, u.souls
FROM users u LEFT JOIN playerpoints_points p
ON p.uuid COLLATE utf8mb4_unicode_ci = u.uuid COLLATE utf8mb4_unicode_ci
WHERE p.uuid IS NULL AND u.souls <> 0;
