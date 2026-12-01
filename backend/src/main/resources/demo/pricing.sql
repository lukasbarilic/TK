-- Fiktívny demo cenník (len ukážkové ceny, nie skutočné).
INSERT INTO price_list (id, name, valid_from, valid_to, status)
VALUES (1, 'Demo cenník 2026/2027', DATE '2026-01-01', DATE '2027-12-31', 'ACTIVE');

INSERT INTO price_season (price_list_id, code, name, date_from, date_to, priority) VALUES
 (1, 'LOW', 'Mimosezóna', DATE '2026-01-01', DATE '2027-12-31', 0),
 (1, 'XMAS', 'Vianoce', DATE '2026-12-24', DATE '2027-01-03', 10);

INSERT INTO age_group (code, name, age_from, age_to) VALUES ('INFANT', 'Batoľa', 0, 2);

INSERT INTO package (code, name, board_type, procedures_per_day, min_nights, max_nights, kind, addon_type) VALUES
 ('DEMO_RELAX', 'Demo relaxačný týždeň', 'HB', 2, 7, NULL, 'STANDARD', NULL),
 ('DEMO_HRADENY', 'Demo hradený pobyt', 'FB', 3, NULL, NULL, 'COVERED', NULL),
 ('DEMO_EXKLUZIV', 'Demo výhradné užívanie izby', 'NONE', 0, NULL, NULL, 'ADDON', 'EXCLUSIVE_USE');

INSERT INTO package_item (package_id, service_code, name, part, allocated_amount, vat_rate, unit, frequency, quantity)
SELECT id, 'HB', 'Polpenzia', 'FOOD', 18.00, 19.00, 'PER_PERSON', 'PER_NIGHT', 1 FROM package WHERE code = 'DEMO_RELAX'
UNION ALL
SELECT id, 'PROC', 'Procedúry', 'SERVICES', 20.00, 19.00, 'PER_PERSON', 'PER_NIGHT', 2 FROM package WHERE code = 'DEMO_RELAX';

-- Sadzba za lôžko a noc podľa kategórie (základ 40 € + 10 € za každú ďalšiu úroveň kategórie).
INSERT INTO price_rate (price_season_id, room_category_id, package_id, occupancy, amount, extra_bed_amount, unit)
SELECT s.id, c.id, NULL, NULL,
       40.00 + 10.00 * (c.base_category_id - 1) + CASE WHEN s.code = 'XMAS' THEN 20.00 ELSE 0 END,
       20.00, 'PER_NIGHT'
FROM price_season s CROSS JOIN room_category c WHERE s.price_list_id = 1;

INSERT INTO price_rate (price_season_id, room_category_id, package_id, occupancy, amount, unit, nights)
SELECT s.id, c.id, p.id, NULL, 690.00, 'PER_STAY', 7
FROM price_season s CROSS JOIN room_category c CROSS JOIN package p
WHERE s.price_list_id = 1 AND s.code = 'LOW' AND c.code = 'K4' AND p.code = 'DEMO_RELAX';

INSERT INTO occupancy_modifier (price_list_id, age_group_code, bed_type, kind, value, priority) VALUES
 (1, 'INFANT', NULL, 'FIXED_PRICE', 0.00, 10),
 (1, 'CHILD', 'EXTRA', 'FIXED_PRICE', 20.00, 5);

INSERT INTO price_surcharge (price_list_id, code, type, amount, amount_kind, vat_rate) VALUES
 (1, 'EXTRA_BED', 'EXTRA_BED', 15.00, 'PER_NIGHT', 19.00),
 (1, 'LATE_CHECK_OUT', 'LATE_CHECK_OUT', 15.00, 'PER_STAY', 19.00);

INSERT INTO price_discount (price_list_id, code, type, percent, min_nights, applies_to_fixed_stay, priority) VALUES
 (1, 'LENGTH7', 'LENGTH', 5.00, 7, FALSE, 0);

-- Zľava platí na ubytovanie bez balíka (package_id NULL).
INSERT INTO price_discount_target (price_discount_id, package_id)
SELECT id, NULL FROM price_discount WHERE code = 'LENGTH7' AND price_list_id = 1;

INSERT INTO payer_coverage (payer_id, room_category_id, package_id, valid_from, amount_per_night)
SELECT p.id, c.id, k.id, DATE '2026-01-01', 48.00
FROM payer p CROSS JOIN room_category c CROSS JOIN package k
WHERE p.type = 'INSURER' AND c.code = 'K2' AND k.code = 'DEMO_HRADENY';

SELECT setval(pg_get_serial_sequence('price_list', 'id'), 1);
