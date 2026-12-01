-- Zosúladenie schémy pricing (V18, HLD v1) s HLD-cenotvorba v3, kap. 4 (TK-65).
-- V18 sa nemení. Dáta, ktoré sa v3 modelom nedajú vyjadriť, sa odstránia (modul zatiaľ nepočíta ceny).

-- price_rate: len cena za lôžko a noc; dĺžku pobytu určuje balík.
DELETE FROM price_rate WHERE price_type = 'PER_ROOM';
ALTER TABLE price_rate DROP CONSTRAINT price_rate_key;
ALTER TABLE price_rate DROP CONSTRAINT price_rate_nights_chk;
ALTER TABLE price_rate
    DROP COLUMN price_type,
    DROP COLUMN extra_night_amount,
    DROP COLUMN short_stay_rule,
    DROP COLUMN min_nights,
    DROP COLUMN max_nights;
ALTER TABLE price_rate ADD CONSTRAINT price_rate_key UNIQUE NULLS NOT DISTINCT
    (price_season_id, room_category_id, package_id, occupancy, unit);

-- age_group.code musí byť cieľom cudzích kľúčov (je už UNIQUE).
-- occupancy_modifier: veková skupina namiesto vekového rozsahu.
ALTER TABLE occupancy_modifier ADD COLUMN age_group_code VARCHAR(30) NULL REFERENCES age_group (code);
UPDATE occupancy_modifier m SET age_group_code = g.code
FROM age_group g WHERE m.age_from IS NOT DISTINCT FROM g.age_from AND m.age_to IS NOT DISTINCT FROM g.age_to
  AND (m.age_from IS NOT NULL OR m.age_to IS NOT NULL);
-- Vekové pravidlo bez zodpovedajúcej skupiny by po zrušení rozsahu platilo pre všetkých.
DELETE FROM occupancy_modifier WHERE age_group_code IS NULL AND (age_from IS NOT NULL OR age_to IS NOT NULL);
ALTER TABLE occupancy_modifier DROP CONSTRAINT occupancy_modifier_age_chk;
ALTER TABLE occupancy_modifier DROP COLUMN age_from, DROP COLUMN age_to;

-- price_discount: veková skupina, zľavy sa nesčítavajú, vzťah k balíkom s fixným pobytom.
ALTER TABLE price_discount ADD COLUMN age_group_code VARCHAR(30) NULL REFERENCES age_group (code);
UPDATE price_discount d SET age_group_code = g.code
FROM age_group g WHERE d.age_from IS NOT NULL AND d.age_from = g.age_from AND g.age_to IS NULL;
DELETE FROM price_discount_target WHERE price_discount_id IN
    (SELECT id FROM price_discount WHERE age_group_code IS NULL AND age_from IS NOT NULL);
DELETE FROM price_discount WHERE age_group_code IS NULL AND age_from IS NOT NULL;
ALTER TABLE price_discount
    DROP COLUMN age_from,
    DROP COLUMN stackable,
    ADD COLUMN applies_to_fixed_stay BOOLEAN NOT NULL DEFAULT FALSE;

-- price_discount_target: len balík; package_id NULL = ubytovanie bez balíka.
DELETE FROM price_discount_target WHERE room_category_id IS NOT NULL;
ALTER TABLE price_discount_target DROP CONSTRAINT price_discount_target_one_chk;
ALTER TABLE price_discount_target DROP COLUMN room_category_id;
ALTER TABLE price_discount_target ADD CONSTRAINT price_discount_target_key UNIQUE NULLS NOT DISTINCT
    (price_discount_id, package_id);

-- price_surcharge: výhradné užívanie a držané lôžko sú doplnkové balíky.
DELETE FROM price_surcharge WHERE type IN ('SINGLE_USE', 'HELD_BED');
ALTER TABLE price_surcharge DROP CONSTRAINT price_surcharge_type_check;
ALTER TABLE price_surcharge ADD CONSTRAINT price_surcharge_type_check
    CHECK (type IN ('EXTRA_BED', 'EARLY_CHECK_IN', 'LATE_CHECK_OUT'));

-- package: druh balíka a typ doplnkového balíka. package_item zodpovedá v3 bez zmeny.
ALTER TABLE package
    ADD COLUMN kind VARCHAR(10) NOT NULL DEFAULT 'STANDARD' CHECK (kind IN ('STANDARD', 'COVERED', 'ADDON')),
    ADD COLUMN addon_type VARCHAR(20) NULL CHECK (addon_type IN ('UPGRADE', 'EXCLUSIVE_USE', 'OTHER')),
    ADD CONSTRAINT package_addon_type_chk CHECK (kind = 'ADDON' OR addon_type IS NULL);

-- payer_coverage: úhrada sa viaže na hradený balík a kategóriu (room_category_id už existuje z V18).
DELETE FROM payer_coverage;
ALTER TABLE payer_coverage
    DROP COLUMN covers,
    ADD COLUMN package_id BIGINT NOT NULL REFERENCES package (id);

-- reservation_package: viac balíkov na kartu, voliteľne za hosťa, s obdobím a pôvodom.
ALTER TABLE reservation_package DROP CONSTRAINT reservation_package_reservation_id_key;
ALTER TABLE reservation_package
    ADD COLUMN reservation_guest_id BIGINT NULL REFERENCES reservation_guest (id),
    ADD COLUMN date_from DATE NULL,
    ADD COLUMN date_to DATE NULL,
    ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'MANUAL' CHECK (source IN ('MANUAL', 'AUTO'));
UPDATE reservation_package rp SET date_from = r.arrival_date, date_to = r.departure_date
FROM reservation r WHERE r.id = rp.reservation_id;
ALTER TABLE reservation_package
    ALTER COLUMN date_from SET NOT NULL,
    ALTER COLUMN date_to SET NOT NULL,
    ADD CONSTRAINT reservation_package_dates_chk CHECK (date_from < date_to);
CREATE INDEX reservation_package_reservation_idx ON reservation_package (reservation_id);

-- reservation_guest_coverage: schválené obdobie namiesto druhu krytia.
ALTER TABLE reservation_guest_coverage
    ADD COLUMN date_from DATE NULL,
    ADD COLUMN date_to DATE NULL;
UPDATE reservation_guest_coverage c SET date_from = r.arrival_date, date_to = r.departure_date
FROM reservation_guest g JOIN reservation r ON r.id = g.reservation_id WHERE g.id = c.reservation_guest_id;
ALTER TABLE reservation_guest_coverage
    DROP COLUMN covers,
    ALTER COLUMN date_from SET NOT NULL,
    ALTER COLUMN date_to SET NOT NULL,
    ADD CONSTRAINT reservation_guest_coverage_dates_chk CHECK (date_from < date_to);

-- reservation_price_line: garancia cenníka, predbežná noc, balík, druh ADDON; NULL platiteľ = platí klient.
ALTER TABLE reservation_price_line DROP CONSTRAINT reservation_price_line_kind_check;
ALTER TABLE reservation_price_line ADD CONSTRAINT reservation_price_line_kind_check
    CHECK (kind IN ('ACCOMMODATION', 'PACKAGE', 'ADDON', 'SURCHARGE', 'DISCOUNT', 'COVERAGE', 'MANUAL'));
ALTER TABLE reservation_price_line
    ADD COLUMN price_list_id BIGINT NULL REFERENCES price_list (id),
    ADD COLUMN provisional BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN package_id BIGINT NULL REFERENCES package (id),
    ALTER COLUMN payer_id DROP NOT NULL;

-- reservation_price_day: zaúčtovanie až pri uzavretí karty.
ALTER TABLE reservation_price_day ADD COLUMN posted_at TIMESTAMPTZ NULL;
