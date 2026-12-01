-- Kalkulácia karty (TK-58, docs/HLD-cenotvorba.md kap. 4 a 7).
-- price_rate.vat_rate z HLD kap. 4 chýbal vo V19; sadzba ubytovania bez balíka ho potrebuje na rozpis DPH.
ALTER TABLE price_rate ADD COLUMN vat_rate NUMERIC(5,2) NOT NULL DEFAULT 19.00 CHECK (vat_rate >= 0);

-- Pravidlo nočnej uzávierky: karta s neaktuálnou cenou (len na vedomie).
INSERT INTO closing_rule (code, enabled, severity) VALUES ('PRICE_STALE', TRUE, 'INFO');

-- Zámok môže nastaviť aj systém pri uzavretí karty (bez prihláseného používateľa).
ALTER TABLE reservation_price DROP CONSTRAINT reservation_price_lock_chk;
ALTER TABLE reservation_price ADD CONSTRAINT reservation_price_lock_chk
    CHECK (locked_by IS NULL OR locked_at IS NOT NULL);

-- Pobyt sa môže zmazať (storno, uvoľnenie, zrušenie pobytu); prepočet riadok nahradí v tej istej transakcii.
ALTER TABLE reservation_price_line DROP CONSTRAINT reservation_price_line_stay_id_fkey;
ALTER TABLE reservation_price_line ADD CONSTRAINT reservation_price_line_stay_id_fkey
    FOREIGN KEY (stay_id) REFERENCES stay (id) ON DELETE SET NULL;
