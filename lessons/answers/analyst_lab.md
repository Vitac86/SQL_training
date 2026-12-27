# Пять проектов аналитика. Решения для SQL Server

[Вернуться к условиям](../analyst_lab.md)

Выполняй каждый блок целиком в отдельном окне SSMS с выбранной базой `TradingTraining`. Фрагменты с пометкой «замена последнего SELECT» работают только вместе с предшествующими CTE. Исходный журнал содержит 230 сделок с 9 января по 1 марта 2024 года.

## 1. Календарь без пропавших дней

Сначала получим по одному ряду на день в каждом источнике. В календаре дней может быть больше, поэтому он стоит слева.

```sql
;WITH calendar AS (
    SELECT CAST('20240101' AS date) AS d
    UNION ALL
    SELECT DATEADD(day, 1, d)
    FROM calendar
    WHERE d < '20240131'
),
daily AS (
    SELECT trade_date,
           COUNT(*) AS deals,
           COUNT(DISTINCT account_id) AS active_accounts,
           SUM(commission) AS fees
    FROM dbo.trades
    WHERE trade_date >= '20240101' AND trade_date < '20240201'
    GROUP BY trade_date
),
report AS (
    SELECT c.d,
           COALESCE(x.deals, 0) AS deals,
           COALESCE(x.active_accounts, 0) AS active_accounts,
           COALESCE(x.fees, 0) AS fees
    FROM calendar AS c
    LEFT JOIN daily AS x ON x.trade_date = c.d
)
SELECT d, deals, active_accounts, fees
FROM report
ORDER BY d
OPTION (MAXRECURSION 31);
```

Первая строка рекурсии создаёт 1 января. Каждый следующий шаг добавляет день только пока текущая дата меньше 31 января. В итоге 30 шагов после начального. `MAXRECURSION` ограничивает число шагов на случай ошибки. Конечная дата задаётся в `WHERE`.

В `daily` учитываются только реальные события. После `LEFT JOIN` для 1 января останется строка календаря с пустыми полями справа. При прямом соединении с журналом `COUNT(*)` посчитал бы и эту строку. Тогда пришлось бы считать `COUNT(t.trade_id)`.

**Проверка.** Замена последнего SELECT, начиная со строки `SELECT d, deals...` и включая `OPTION`.

```sql
SELECT COUNT(*) AS calendar_days,
       SUM(CASE WHEN deals = 0 THEN 1 ELSE 0 END) AS empty_days,
       SUM(deals) AS deals,
       SUM(fees) AS fees,
       SUM(active_accounts) AS account_days
FROM report
OPTION (MAXRECURSION 31);
```

Должно получиться 31, 14, 89, 11589.78 и 53. Последний показатель измеряет дни активности счетов. Счёт 1 торговал и 9, и 10 января, поэтому в этой сумме учтён дважды уже за два дня. Разных счетов за январь всего пять.

## 2. Два лучших результата на счёт

Окно вычисляем уже по дневным строкам. Два отдельных уровня нужны, чтобы сначала отсеять неполные окна, затем назначить места и только потом отфильтровать места.

```sql
;WITH daily AS (
    SELECT account_id, trade_date, COUNT(*) AS deals
    FROM dbo.trades
    WHERE trade_date >= '20240101' AND trade_date < '20240201'
    GROUP BY account_id, trade_date
),
rolling AS (
    SELECT account_id, trade_date, deals,
           COUNT(*) OVER (
               PARTITION BY account_id ORDER BY trade_date
               ROWS BETWEEN 2 PRECEDING AND CURRENT ROW
           ) AS observations,
           SUM(deals) OVER (
               PARTITION BY account_id ORDER BY trade_date
               ROWS BETWEEN 2 PRECEDING AND CURRENT ROW
           ) AS deals_3
    FROM daily
),
ranked AS (
    SELECT account_id, trade_date, deals, deals_3,
           DENSE_RANK() OVER (
               PARTITION BY account_id ORDER BY deals_3 DESC
           ) AS place_no
    FROM rolling
    WHERE observations = 3
)
SELECT account_id, trade_date, deals, deals_3, place_no
FROM ranked
WHERE place_no <= 2
ORDER BY account_id, place_no, trade_date;
```

**Проверка.** 53 дневные строки минус две неполные рамки у каждого из пяти счетов дают 43 полных окна. В этом наборе каждый активный счёт торговал не менее трёх дней. Финальный результат содержит 23 строки.

Счёт 4 совершил 4 сделки 19 января, 3 сделки 22 января и 3 сделки 23 января. Получается 10. При подстановке нулевых календарных дней в окно на 23 января попали бы 21, 22 и 23 января с суммой 0 + 3 + 3 = 6.

У счёта 1 пять дат делят первое место с суммой 5. Следующая сумма 4 получает второе место. `RANK` дал бы ей шестое, `ROW_NUMBER` разделил бы равные результаты. Добавление даты внутрь `DENSE_RANK` также разрушило бы равенство. Для стабильного показа достаточно даты во внешнем `ORDER BY`. Общий `TOP (2)` обрежет весь набор до двух строк.

## 3. Серии дней без пропусков

Для выделения серий достаточно найти постоянную метку внутри каждой из них. Пример для первых трёх активных дат счёта 4 в январе даёт 12 января минус 1 день, 15 января минус 2, 16 января минус 3. Получаются метки 11, 13, 13 января. Разрыв виден сразу.

```sql
;WITH daily AS (
    SELECT account_id, trade_date, COUNT(*) AS deals
    FROM dbo.trades
    GROUP BY account_id, trade_date
),
numbered AS (
    SELECT account_id, trade_date, deals,
           ROW_NUMBER() OVER (
               PARTITION BY account_id ORDER BY trade_date
           ) AS seq
    FROM daily
),
tagged AS (
    SELECT account_id, trade_date, deals,
           DATEADD(day, -CAST(seq AS int), trade_date) AS group_day
    FROM numbered
),
streaks AS (
    SELECT account_id,
           MIN(trade_date) AS first_day,
           MAX(trade_date) AS last_day,
           COUNT(*) AS days_count,
           SUM(deals) AS deals
    FROM tagged
    GROUP BY account_id, group_day
),
ranked AS (
    SELECT account_id, first_day, last_day, days_count, deals,
           DENSE_RANK() OVER (
               PARTITION BY account_id ORDER BY days_count DESC
           ) AS place_no
    FROM streaks
)
SELECT account_id, first_day, last_day, days_count, deals
FROM ranked
WHERE place_no = 1
ORDER BY account_id, first_day;
```

В результате 9 строк. Счета с номерами от 1 до 5 дали соответственно 2, 3, 1, 2 и 1 победившую серию. Для счёта 1 важны обе пятидневные серии — с 5 по 9 февраля было 14 сделок, с 19 по 23 февраля было 7. Если учитывать число сделок при ранжировании, можно потерять вторую серию.

**Проверка.** Замена последнего SELECT. Количество календарных дней между границами с учётом обеих дат должно равняться числу активных дат каждой серии.

```sql
SELECT COUNT(*) AS streak_count,
       SUM(days_count) AS active_account_days,
       SUM(deals) AS total_deals,
       SUM(CASE WHEN DATEDIFF(day, first_day, last_day) + 1 <> days_count
                THEN 1 ELSE 0 END) AS broken_streaks
FROM ranked;
```

Ожидается 60, 135, 230 и 0. До применения `ROW_NUMBER` мы объединили события одного дня. Без этого две сделки в одну дату получили бы разные порядковые номера и разорвали последовательность.

## 4. Позиции в акциях на конец января

У отчёта два независимых источника. Из сделок нужна одна строка на пару «счёт и инструмент». Из цен нужна одна строка на инструмент. Ограничение по дате применяется к обоим источникам **до** выбора последней цены. Весь блок использует одну переменную.

```sql
DECLARE @as_of date = '20240131';

;WITH positions AS (
    SELECT t.account_id, t.instrument_id, i.ticker,
           SUM(CASE WHEN t.side = 'BUY' THEN t.quantity
                    ELSE -t.quantity END) AS qty
    FROM dbo.trades AS t
    JOIN dbo.instruments AS i ON i.instrument_id = t.instrument_id
    WHERE i.asset_class = 'equity'
      AND i.currency = 'RUB'
      AND t.trade_date <= @as_of
    GROUP BY t.account_id, t.instrument_id, i.ticker
),
price_history AS (
    SELECT instrument_id, price_date, close_price,
           ROW_NUMBER() OVER (
               PARTITION BY instrument_id ORDER BY price_date DESC
           ) AS rn
    FROM dbo.daily_prices
    WHERE price_date <= @as_of
),
valued AS (
    SELECT p.account_id, p.ticker, p.qty,
           h.price_date, h.close_price,
           CAST(p.qty AS decimal(18,0)) * h.close_price AS market_value
    FROM positions AS p
    LEFT JOIN price_history AS h
      ON h.instrument_id = p.instrument_id AND h.rn = 1
    WHERE p.qty <> 0
)
SELECT account_id, ticker, qty, price_date, close_price, market_value
FROM valued
ORDER BY account_id, ticker;
```

В обеих исходных таблицах дата имеет тип `date`, поэтому `<= @as_of` включает весь день. Для столбца с временем обычно удобнее условие `< DATEADD(day, 1, @as_of)`. Цена уникальна по инструменту и дате. Если в реальном источнике допустимы разные версии котировок, потребуется дополнительное правило выбора версии.

В `positions` попадают 29 пар. По LKOH у счетов 1 и 5 суммарное количество равно нулю, поэтому остаётся 27 позиций. Направление BUY/SELL ограничено схемой, так что `ELSE` здесь соответствует продаже. Формула оценки использует точное десятичное умножение с достаточным для этого набора диапазоном. У счёта 1 по SBER получится 100 × 276.05 = 27 605.00, а по GAZP −500 × 131.05 = −65 525.00.

**Проверка.** Замени последний SELECT, начиная с `SELECT account_id, ticker...`, запусти с тем же `DECLARE` и всеми CTE.

```sql
SELECT COUNT(*) AS positions_count,
       SUM(CASE WHEN qty > 0 THEN 1 ELSE 0 END) AS positive_count,
       SUM(CASE WHEN qty < 0 THEN 1 ELSE 0 END) AS negative_count,
       COUNT(*) - COUNT(close_price) AS missing_prices,
       MIN(price_date) AS oldest_price,
       MAX(price_date) AS newest_price,
       CASE WHEN COUNT(*) = COUNT(close_price)
            THEN SUM(market_value) END AS net_value,
       CASE WHEN COUNT(*) = COUNT(close_price)
            THEN SUM(ABS(market_value)) END AS gross_value
FROM valued;
```

- На 31 января должно быть 27 строк, 13 положительных и 14 отрицательных количеств, ноль пропусков. Даты цен совпадают с датой отчёта. Итоги — 374 035.80 и 1 319 548.20.
- При `@as_of = '20240128'` все цены датированы 26 января. Получится 380 967.10 и 1 264 793.70. Соединение строго по дате отчёта здесь оставило бы все позиции без оценки.
- Верни 31 января. Добавь `AND instrument_id <> 1` только после `WHERE price_date <= @as_of`. Строк останется 27, а пропусков станет пять. Оба итога станут `NULL`. Обычный `SUM` молча сложил бы оставшиеся 22 оценки.

Условие `h.rn = 1` стоит внутри `ON`. При переносе в `WHERE` пропавшие цены удалили бы и сами позиции. Выбор `MAX(close_price)` тоже не решает задачу, поскольку самая высокая цена за период могла быть записана задолго до последней даты.

## 5. Эквивалентность и план выполнения

Проверим результаты в обоих направлениях. Каждая строка имеет уникальную дату в пределах одного инструмента по составному ключу `(price_date, instrument_id)`. Значит, здесь `EXCEPT` не скроет дубли. В задаче со множественными совпадениями сначала пришлось бы сравнить и их количество.

```sql
;WITH original AS (
    SELECT price_date, close_price
    FROM dbo.daily_prices
    WHERE instrument_id = 1
      AND YEAR(price_date) = 2024
      AND MONTH(price_date) = 2
),
revised AS (
    SELECT price_date, close_price
    FROM dbo.daily_prices
    WHERE instrument_id = 1
      AND price_date >= '20240201'
      AND price_date < '20240301'
),
only_original AS (
    SELECT price_date, close_price FROM original
    EXCEPT
    SELECT price_date, close_price FROM revised
),
only_revised AS (
    SELECT price_date, close_price FROM revised
    EXCEPT
    SELECT price_date, close_price FROM original
)
SELECT 'original' AS source_name, price_date, close_price FROM only_original
UNION ALL
SELECT 'revised', price_date, close_price FROM only_revised;
```

Ожидается пустой результат. Теперь включи фактический план в SSMS через Ctrl+M и выполни следующий блок. Каждый запрос должен вернуть 21 строку с 1 по 29 февраля 2024 года.

```sql
SET STATISTICS IO ON;

SELECT price_date, close_price
FROM dbo.daily_prices
WHERE instrument_id = 1
  AND YEAR(price_date) = 2024
  AND MONTH(price_date) = 2
ORDER BY price_date;

SELECT price_date, close_price
FROM dbo.daily_prices
WHERE instrument_id = 1
  AND price_date >= '20240201'
  AND price_date < '20240301'
ORDER BY price_date;

SET STATISTICS IO OFF;
```

В «Сообщениях» сравни `logical reads` у `daily_prices`. В свойствах оператора чтения посмотри `Actual Number of Rows Read` и количество возвращённых строк, если эти поля доступны. В случае `Index Seek` раздел `Seek Predicates` описывает условия поиска, а `Predicate` может указывать на дополнительный отбор уже прочитанных записей.

Во второй версии задан непрерывный диапазон исходного ключа даты. Для частого поиска одного инструмента за период подходит порядок `(instrument_id, price_date)` с включённым `close_price`. Сначала можно найти инструмент, потом ограничить диапазон дат внутри него и прочитать цену из того же индекса. В основной схеме у первичного ключа порядок другой. Узнать, какие индексы действительно есть на твоей базе, можно в SSMS через `dbo.daily_prices → Индексы`.

При 429 строках обе версии могут прочитать одни и те же страницы. Тогда корректный вывод — в этих измерениях сокращения чтений нет. Для оценки выигрыша на больших объёмах нужны отдельные измерения. Проценты стоимости в плане не показывают измеренное ускорение.

[Вернуться к практикуму](../analyst_lab.md) · [Маршрут курса](../../LEARNING_PATH.md)
