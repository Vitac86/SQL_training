-- One statement per line. Applied only to a disposable copy after a first pass.
-- Repeated strategies, a second inactive account and an instrument in another currency.
INSERT INTO accounts VALUES (8, 'ACC-CONTROL', 'value_equity', 1250000);
INSERT INTO accounts VALUES (13, 'ACC-PAUSED', 'none', 2100000);
INSERT INTO instruments VALUES (15, 'GTEST', 'Учебная акция', 'equity', 'RUB');
INSERT INTO instruments VALUES (19, 'USDTEST', 'Учебная облигация', 'bond', 'USD');
-- Different boundaries and totals. Two executions share the same instrument and day.
UPDATE trades SET quantity=101, price=7082.15, commission=286.12 WHERE trade_id=1;
UPDATE trades SET commission=0 WHERE trade_id=2;
UPDATE daily_prices SET close_price=282.49 WHERE instrument_id=1 AND price_date='2024-01-09';
INSERT INTO trades VALUES (231, '2024-01-09', 8, 15, 'BUY', 500, 100, 20);
INSERT INTO trades VALUES (232, '2024-01-09', 8, 15, 'SELL', 50, 101.75, 2.03);
INSERT INTO trades VALUES (233, '2024-02-29', 1, 1, 'BUY', 1000, 300, 100);
INSERT INTO trades VALUES (234, '2024-03-01', 2, 15, 'BUY', 10, 99.52, 0.4);
-- The last execution intentionally lacks quotes. Missing matches distinguish INNER from LEFT JOIN.
INSERT INTO daily_prices VALUES ('2024-01-09', 15, 101.55, 24800);
INSERT INTO liquidity VALUES ('2024-01-09', 15, 2518440, 77, 9.73);
-- Change both the members and the transaction count of the SBER cohort.
UPDATE trades SET account_id=5 WHERE trade_id=17;
INSERT INTO trades VALUES (235, '2024-01-24', 3, 1, 'SELL', 10, 279.8, 1.12);
