-- Executed once, the first time the MySQL volume is created.
-- The main database (stockpilot) and the application user are created by the
-- MYSQL_DATABASE / MYSQL_USER variables of docker-compose.yml.
-- The integration tests need their own empty database: they expect zero users
-- and delete the rows they create, so they must never run on the real data.
CREATE DATABASE IF NOT EXISTS stockpilot_test
    CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
GRANT ALL PRIVILEGES ON stockpilot_test.* TO 'stockpilot_app'@'%';
FLUSH PRIVILEGES;
