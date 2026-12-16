# Návrh cenotvorby – ubytovanie, balíky a komerčný segment (TheraSuite)

| | |
|---|---|
| **Stav** | Návrh v4 (v3 s odpoveďami zákazníka z 26. 11. 2026 + komerčný segment zo 16. 12. 2026), na pripomienkovanie |
| **Dátum** | 24. 11. 2026 (v1), 26. 11. 2026 (v2, v3), 16. 12. 2026 (v4) |
| **Nadväzuje na** | [`HLD-ubytovanie.md`](HLD-ubytovanie.md) (kap. 5.5 Kategória pre cenu, 5.8 Obchodný deň, 8.3 Oprávnenia) |

**Zmeny v4 oproti v3** (stratégia cenotvorby pre komerčný segment, 16. 12. 2026), nová kap. 10; kap. 1–9 platia bez zmeny:

- Kanály predaja (priamy, OTA, cestovné kancelárie, zľavové portály) s províziou, navýšením ceny, stop-sale a kontingentmi.
- Sezónne koeficienty na generovanie sadzieb, minimálna dĺžka pobytu (MinLOS) a dni nástupu pre sezónu aj balík.
- Náklady a marža balíkov, produktové línie.
- Doplnkový predaj služieb a tovaru na kartu, časová zľava (happy hours), promo kód na ďalší pobyt; darčekové poukazy rieši pokladňa.
- Report KPI (TRevPAR, capture rate balneo, direct booking ratio, ALOS).
- Dynamická cena podľa obsadenosti hotela (BAR), rozhodnutie zákazníka zo 16. 12. 2026: cena karty závisí od obsadenosti hotela; tým sa mení rozhodnutie z 26. 11. „cena karty nezávisí od iných kariet“ (kap. 3, 10.4).

**Zmeny v3 oproti v2** (odpovede zákazníka z 26. 11. 2026):

- Cena je za lôžko a noc, jeden cenník pre všetky strediská a platiteľov (z `price_list` zmizli `centre_id` a `payer_id`, z `price_rate` `price_type`).
- Ceny sú brutto, DPH sa vyráta spätne z rozpisu balíka.
- Nová tabuľka `age_group` (dieťa 0–17, senior od 71, nastaviteľné); prvá osoba v izbe je vždy dospelý (`NO_ADULT_GUEST`).
- Balík s pevnou cenou: pri skrátení cena prepadá, noci navyše podľa aktuálneho cenníka (zrušené `PRORATE`, `short_stay_rule`, `extra_night_amount`).
- `SINGLE_USE` sa volá `EXCLUSIVE_USE` (výhradné užívanie izby, blokované lôžko): príplatok za noc cez balík.
- Nová rola Obchodné oddelenie spravuje cenníky; tržba sa zaúčtuje až pri uzavretí karty; storno a miestny poplatok sú mimo rozsahu.

**Zmeny v2 oproti v1** (rozhodnutia z 26. 11. 2026):

1. Kým karta nemá pobyt, jej cena sa počíta z rezervovanej kategórie a termínu karty (kap. 5, krok 1).
2. Poisťovňa hradí **len pacienta**: krytie je na hosťovi v schválenom období z potvrdenia poisťovne; sprievodná osoba a dni navyše platí klient (kap. 6).
3. Hradený balík (základné lôžko + strava) stojí pacienta 0 €; vyššia kategória a výhradné užívanie izby sú **doplnkové balíky** s vlastnou cenou, nie vypočítaný doplatok (kap. 2, 6).
4. Cena karty **nikdy nezávisí od iných kariet** (kap. 3, 5).
5. Cena ponúknutá pri založení karty sa **nemení** pri zmene cenníka (kap. 7).
6. Zľava sa uplatňuje len na to, čo platí klient nad rámec krytia (kap. 5, 6).
7. Zaokrúhľuje sa na riadku (kap. 5).
8. Cena je vždy za lôžko a noc, bez ohľadu na stredisko a platiteľa; cenník je jeden pre celú organizáciu (kap. 3, 4).
9. Všetky ceny sú brutto (s DPH); DPH sa len vyráta spätne podľa rozpisu balíka (kap. 4).
10. Vekové skupiny (dieťa, senior) sú v databáze a nastaviteľné; na začiatok dieťa do 18 rokov, senior nad 70. Prvá osoba v izbe je vždy dospelý (kap. 4, 5).
11. Balík s pevnou cenou: pri skrátení pobytu cena prepadá, noci navyše sa oceňujú podľa aktuálneho cenníka (kap. 5, 7).
12. Cenníky spravuje nová rola Obchodné oddelenie, ktorá vidí len cenotvorbu (kap. 8).
13. Tržba sa vedie po dňoch, ale zaúčtuje sa až pri uzavretí karty: v deň odubytovania alebo zrušenia (kap. 7).
14. Mimo rozsahu: storno poplatky a poplatok za „neprišiel“; miestny poplatok rieši fakturácia.

## 1. Cieľ, rozsah a východiská

Cenotvorba vypočíta cenu rezervačnej karty **po nociach** z cenníka podľa kategórie pre cenu, sezóny, platiteľa a obsadenosti; balíky, príplatky a zľavy sú pravidlá nad touto základnou cenou. Výsledok je uložená kalkulácia s riadkami rozdelenými medzi platiteľov, nie faktúra.

**V rozsahu**

- cenníky so sezónami a sadzbami podľa kategórie, typu ceny (za lôžko / za izbu) a obsadenosti
- pobytové balíky (ubytovanie + strava + procedúry za jednu cenu), hradený balík poisťovne a doplnkové balíky (vyššia kategória, výhradné užívanie izby)
- príplatky (prístelka, skorý príchod / neskorý odchod)
- zľavy (dĺžka pobytu, včasná rezervácia, senior, promo kód, ručná zľava)
- krytie hosťa poisťovňou v schválenom období a rozdelenie ceny medzi platiteľov po hosťoch: poisťovňa, firma, samoplatca; všetko nad krytie platí klient
- kalkulácia na karte s garanciou ceny od založenia karty, jej prepočet pri zmenách ubytovania a zamknutie ceny
- cenová ponuka pred založením karty

**Mimo rozsahu**: faktúry, zálohy, pokladňa, účtovanie DPH a export do účtovníctva. Kalkulácia si však pri každom riadku pamätá sadzbu DPH a platiteľa, aby na ňu fakturácia mohla nadviazať.

**Východiská v existujúcom návrhu** (`docs/HLD-ubytovanie.md`):

- `stay.price_category_id` – kategória pre cenu každého pobytu, určuje ju `PriceCategoryResolver` (kap. 5.5, UC12–UC14); cenotvorba ju preberá, neurčuje ju znova; karta bez pobytu používa `reservation.booked_category_id`
- `stay.surcharge_category_id` – kategória, z ktorej sa počíta úhrada poisťovne (len platiteľ typu `INSURER`)
- `reservation.price_type` – `PER_BED` alebo `PER_ROOM`; pri `PER_ROOM` a jednom klientovi už resolver vybral vedľajšiu kategóriu izby (UC14); cenotvorba ju nepoužíva, cena je vždy za lôžko a noc
- `reservation.payer_id` (platiteľ karty), `payer.type` = `SELF | INSURER | COMPANY`; krytie platiteľa je na hosťovi (nové `reservation_guest_coverage`, kap. 4)
- `reservation.exclusive_room_use`, `early_check_in`, `late_check_out` a typ lôžka (`bed.type` = `REGULAR | EXTRA`)
- obchodný deň (kap. 5.8) – „spätne“ a „dnes“ sa pri cene riadia ním, nie systémovým dátumom

Všetky ceny, sezóny a pravidlá sú **dáta** jednej inštalácie (HLD kap. 2.7), nič z nich nie je natvrdo v kóde. Návrh vychádza z bežnej praxe kúpeľov; body, ktoré musí potvrdiť zákazník, sú v poslednej kapitole.

**Väzba na moduly.** Nový modul `pricing` (vrstvy ako v HLD kap. 2.3). Kategóriu pre cenu určuje naďalej `pricecategory` (`stay.price_category_id`), `pricing` ju len číta; kategóriu izby berie z `room.category_id` a na `room_category` sa odkazuje len cez ID. Pobyty číta cez službu modulu `accommodation`, nie z jeho `infrastructure` (`ArchitectureTest`). Zmena pobytu vyvolá prepočet udalosťou po zápise pobytu v tej istej transakcii (listener `BEFORE_COMMIT`); pri hromadnom ubytovaní skupiny prebehne jeden prepočet na kartu, nie na pobyt. `HLD-ubytovanie.md` (kap. 2.5, 4.6, 5.8 `closing_rule`, 6.1, 6.3, 8.1, 8.3, 9) je s týmto návrhom zosúladený (tiket C7).

## 2. Pojmy

| Pojem | Tabuľka | Význam |
| --- | --- | --- |
| Cenník | `price_list` | Platné ceny brutto za lôžko a noc na obdobie; jeden pre všetky strediská a platiteľov |
| Sezóna | `price_season` | Časový úsek cenníka s vlastnými sadzbami (mimosezóna, hlavná sezóna, Vianoce); pri prekrytí vyhrá vyššia priorita |
| Sadzba | `price_rate` | Cena za noc (alebo za pobyt) pre kombináciu sezóna × kategória × balík × typ ceny × obsadenosť |
| Úprava ceny osoby | `occupancy_modifier` | Cena konkrétnej osoby podľa jej poradia v izbe, vekovej skupiny a lôžka (dieťa, tretia osoba, prístelka) |
| Veková skupina | `age_group` | Nastaviteľné rozpätie veku v databáze (dieťa, senior…), podľa ktorého sa vyberú úpravy ceny a zľavy |
| Balík | `package` | Pobyt za jednu cenu za noc alebo za pobyt: ubytovanie + strava + procedúry; má vlastné sadzby a minimálnu a maximálnu dĺžku. Druhy: základný (`STANDARD`), **hradený** (`COVERED`: základné lôžko + strava, ktoré hradí poisťovňa) a **doplnkový** (`ADDON`: vyššia kategória, výhradné užívanie izby) |
| Služba balíka | `package_item` | Časť balíka (strava, procedúry) s vlastnou čiastkou z ceny a DPH |
| Príplatok | `price_surcharge` | Suma navyše za noc alebo jednorazovo (prístelka, skorý príchod, neskorý odchod) |
| Zľava | `price_discount` | Pravidlo cenníka (dĺžka pobytu, včasná rezervácia, veková skupina, promo kód); nezávislá, nesčítava sa s inou a vzťahuje sa na vybrané balíky |
| Úhrada platiteľa | `payer_coverage` | Koľko za noc hradeného balíka zaplatí poisťovňa alebo firma podľa zmluvy |
| Doplatok | riadok kalkulácie | Časť ceny, ktorú platí klient nad krytie: doplnkové balíky, príplatky, sprievodná osoba a dni mimo schváleného obdobia |
| Balík karty | `reservation_package` | Balík priradený karte alebo hosťovi na obdobie: hradený, základný alebo doplnkový |
| Krytie hosťa | `reservation_guest_coverage` | Potvrdenie poisťovne pacienta: poisťovňa, číslo potvrdenia a schválené obdobie, v ktorom hradí hradený balík |
| Kalkulácia | `reservation_price` + `reservation_price_line` | Uložený výsledok výpočtu ceny karty: riadky po obdobiach, hosťoch a platiteľoch |
| Zamknutá cena | `reservation_price.locked_at` | Kalkulácia, ktorá sa pri zmene cenníka už nemení; mení sa len pri zmene pobytu a len cez prepočet |

Cena za **noc** patrí dňu príchodu na lôžko, rovnako ako noc v pláne ubytovania (HLD kap. 5.1): pobyt 20. – 27. 12. má 7 nocí, posledná je 26. 12.

## 3. Faktory ceny

Cenu určujú len údaje karty, jej pobytov a cenníkov. **Cena karty nikdy nezávisí od iných kariet**: ani od toho, kto ešte býva v tej istej izbe, ani od voľných lôžok. Zmena na jednej karte preto nemôže potichu zmeniť cenu inej (rozhodnutie 26. 11. 2026). **Výnimka od 16. 12. 2026**: cena karty závisí od obsadenosti hotela (dynamická cena, kap. 10.4). Obsadenosť sa však zachytí v okamihu ocenenia noci a ďalej sa nemení, takže zmena na inej karte ani potom nezmení cenu už ocenenej karty. Faktory sa čítajú z údajov, ktoré už karta a pobyty majú, okrem balíkov, krytia, promo kódu a cenníkových dát.

| Faktor | Odkiaľ sa vezme | Ako ovplyvní cenu |
| --- | --- | --- |
| **Kategória pre cenu** | `stay.price_category_id` (UC12–UC14); kým karta nemá pobyt, `reservation.booked_category_id` | Vyberie riadok sadzby; po presťahovaní môže mať každý pobyt inú |
| **Sezóna** | dátum noci → `price_season` cenníka | Vyberie sadzbu sezóny; pobyt cez hranicu sezón má noci s rôznou cenou |
| **Cenník** | aktívny cenník v deň založenia karty (kap. 7) | Cenu garantuje: použitý cenník sa uloží na riadok a neskoršia zmena cenníka kartu nemení; cena nezávisí od strediska ani platiteľa |
| **Krytie hosťa** | `reservation_guest_coverage` (potvrdenie poisťovne) | Noci hosťa v schválenom období majú hradený balík, ktorý platí poisťovňa; ostatné noci a ostatných hostí platí klient |
| **Balíky karty** | `reservation_package` | Hradený, základný alebo doplnkový balík hosťa či karty; sadzba balíka nahrádza sadzbu samotného ubytovania, určí minimálnu a maximálnu dĺžku a rozpis služieb s DPH |
| **Cena za pobyt** | `price_rate.unit = PER_STAY` | Pevná suma za celý pobyt s daným počtom nocí (napr. balík 7 nocí za 690 € za osobu); noci navyše podľa aktuálneho cenníka, pri skrátení pobytu cena prepadá |
| **Jednotka ceny** | – | Vždy lôžko a noc (hosť × noc). `reservation.price_type` rieši len výber kategórie izby v module ubytovania; cenotvorba ho ignoruje |
| **Obsadenosť izby** | počet hostí **tej istej karty** v izbe v danú noc | Sadzba pre 1, 2, 3… osoby; hostia iných kariet sa nepočítajú, dvaja cudzí hostia v jednej izbe majú každý sadzbu pre 1 osobu |
| **Prístelka** | `bed.type = EXTRA` | Sadzba prístelky (nižšia), prípadne podľa veku |
| **Vek a poradie hosťa** | `client.birth_date` k dátumu príchodu, poradie osoby v izbe | Cena osoby podľa poradia v izbe, veku a lôžka (pevná cena, percento alebo suma). Vekové skupiny `CHILD` a `SENIOR` sú v DB (`age_group`), na začiatok dieťa do 18 rokov a senior nad 70. Prvá osoba v izbe je vždy dospelý. Hosť bez dátumu narodenia sa oceňuje ako dospelý a karta dostane upozornenie „chýba vek“ |
| **Výhradné užívanie izby, vyššia kategória** | doplnkový balík `EXCLUSIVE_USE` / `UPGRADE`; `reservation.exclusive_room_use` a kategória pobytu ho navrhnú automaticky (`source = AUTO`) | Cena doplnkového balíka za noc; platí ho klient, nie poisťovňa |
| **Skorý príchod / neskorý odchod** | `early_check_in`, `late_check_out` | Jednorazový príplatok |
| **Dĺžka pobytu** | počet nocí karty | Zľava od N nocí (napr. 7 + 1 noc zadarmo alebo percento) |
| **Včasná rezervácia** | dátum založenia karty vs. príchod (pri importe z online systému jeho pôvodný dátum rezervácie) | Zľava, ak je karta založená aspoň N dní pred príchodom |
| **Promo kód / ručná zľava** | `reservation.promo_code` (nové), ručný riadok | Zľava podľa kódu; ručná zľava len s oprávnením a dôvodom |

**Zľavy** sa uplatňujú len na to, čo platí klient nad rámec krytia poisťovne (kap. 5, krok 8); hradený balík a krytie sa nezlacňujú. **Zľavy sa navzájom nesčítavajú**: každá zľava je nezávislá a vzťahuje sa len na konkrétne balíky, ktoré má v cenníku priradené (niektoré áno, niektoré nie); na jeden riadok sa uplatní najviac jedna zľava, a to najvýhodnejšia pre klienta. Zľava je obmedzená nastavením `pricing.maxDiscountPercent`.

## 4. Dátový model

Nový modul `pricing` má dve časti: **cenníkové dáta**, ktoré spravuje nová rola Obchodné oddelenie, a **kalkuláciu karty**, ktorú vypočíta systém. Každá tabuľka má ako ostatné `version`, `created_at/by` a `updated_at/by`; sumy sú `NUMERIC(12,2)` v mene organizácie (`organization_profile`, HLD kap. 2.7; zvyčajne EUR).

```mermaid
flowchart LR
    subgraph data["Cenníkové dáta (nové)"]
        price_list["price_list · cenník"]
        price_season["price_season · sezóny"]
        price_rate["price_rate · sadzby"]
        occupancy_modifier["occupancy_modifier · ceny osôb"]
        package["package · balíky"]
        package_item["package_item · služby balíka"]
        rules["price_surcharge, price_discount"]
        payer_coverage["payer_coverage · úhrady"]
        age_group["age_group · vekové skupiny"]
    end
    subgraph card["Karta a pobyty (existujúce)"]
        reservation["reservation · platiteľ, balíky karty"]
        stay["stay · kategória pre cenu"]
        guest["reservation_guest · vek, krytie"]
        bed["bed · lôžko alebo prístelka"]
    end
    calc(["PriceCalculator<br/>pricing/domain"])
    total["reservation_price · súčty, locked_at, stale"]
    lines["reservation_price_line · riadky po platiteľoch"]
    data --> calc
    card --> calc
    calc --> total --> lines
```

Cenníkové dáta a karta s pobytmi idú do jednej čistej funkcie; kalkulácia sa ukladá ako súčty a riadky po platiteľoch.

**Ceny a DPH.** Všetky sumy v cenníku, na riadkoch kalkulácie a pre klienta sú **brutto (s DPH)**; DPH sa k cene nepripočítava, len sa spätne vyráta z `vat_rate`. Preto je cena balíka rozpísaná na ubytovanie, stravu a služby (`package_item`) a pri každej položke je sadzba DPH.

**Cenníkové dáta**

| Tabuľka | Stĺpce | Poznámka |
| --- | --- | --- |
| `price_list` | `name`, `valid_from`, `valid_to`, `status` `DRAFT \| ACTIVE \| ARCHIVED` | Jeden cenník pre všetky strediská a platiteľov; zmluvu poisťovne nesie `payer_coverage`. Aktívny cenník sa nemení, zmena = nový cenník (kópia) |
| `price_season` | `price_list_id`, `code`, `name`, `date_from`, `date_to`, `priority` | Polootvorený interval ako pobyt; pri prekrytí vyhrá vyššia `priority` (Vianoce nad zimnou sezónou) |
| `price_rate` | `price_season_id`, `room_category_id`, `package_id` NULL, `occupancy`, `amount`, `extra_bed_amount`, `unit`, `nights`, `vat_rate` | Cena **brutto za lôžko a noc**; `occupancy` = počet hostí **tej istej karty** v izbe (1, 2, 3…), hostia iných kariet sa nepočítajú. Unikátne na (sezóna, kategória, balík, obsadenosť, jednotka) s `NULLS NOT DISTINCT` (PostgreSQL 17); minimálnu a maximálnu dĺžku určuje balík. `unit` = `PER_NIGHT` (predvolené) alebo `PER_STAY`: `amount` je cena za hosťa za celý pobyt s `nights` nocami; pri skrátení pobytu cena prepadá (celá suma ostáva), noci navyše sa oceňujú bežnou nočnou sadzbou podľa aktuálneho cenníka |
| `occupancy_modifier` | `price_list_id`, `room_category_id` NULL, `person_order` NULL, `age_group_code` NULL, `bed_type` NULL, `kind` `FIXED_PRICE \| PERCENT \| AMOUNT`, `value`, `priority` | Úprava ceny osoby podľa poradia v izbe, vekovej skupiny a typu lôžka, napr. „3. osoba na prístelke −30 %“, „dieťa (`CHILD`) na prístelke 20 €“, „dieťa do 3 rokov (`INFANT`) 0 €“. NULL = platí pre každé poradie, skupinu, lôžko a kategóriu |
| `age_group` | `code`, `name`, `age_from`, `age_to` NULL | Vekové skupiny v dokončených rokoch (vrátane oboch hraníc) k dátumu príchodu; spravuje ich Obchodné oddelenie. Seed: `CHILD` 0–17, `SENIOR` od 71. Ďalšie skupiny (napr. `INFANT` do 2 rokov) sa pridajú záznamom, nie zmenou kódu. Skupiny sa nesmú prekrývať v rámci rovnakého účelu (dieťa vs. senior je jasné, jemnejšie pásma kontroluje validácia) |
| `package` | `code`, `name`, `board_type` `NONE \| BB \| HB \| FB`, `procedures_per_day`, `min_nights`, `max_nights`, `kind` `STANDARD \| COVERED \| ADDON`, `addon_type` NULL (`UPGRADE \| EXCLUSIVE_USE \| OTHER`), `active` | Obsah balíka je popis pre recepciu a výstupy; procedúry samotné tento návrh neplánuje. Balík `EXCLUSIVE_USE` (výhradné užívanie izby, blokované lôžko) je príplatok za noc za celú kartu |
| `package_item` | `package_id`, `service_code`, `name`, `part` `ACCOMMODATION \| FOOD \| SERVICES`, `allocated_amount`, `vat_rate`, `unit` `PER_PERSON \| PER_ROOM`, `frequency` `PER_NIGHT \| PER_STAY \| PER_WEEK`, `quantity` | Služby balíka s čiastkou z jeho ceny (brutto) a DPH, napr. polpenzia 18,00 € za osobu a noc, procedúry 2× za deň; zvyšok ceny balíka sa dorovná do ubytovania (krok 9 výpočtu; záporný zvyšok cenník pri aktivácii odmietne) |
| `price_surcharge` | `price_list_id`, `code`, `type`, `amount`, `amount_kind` `PER_NIGHT \| PER_STAY \| PERCENT`, `vat_rate` | `type`: `EXTRA_BED`, `EARLY_CHECK_IN`, `LATE_CHECK_OUT`; výhradné užívanie izby a vyššia kategória sú doplnkové balíky, cena dieťaťa a ďalšej osoby je v `occupancy_modifier` |
| `price_discount` | `price_list_id`, `code`, `type`, `percent` alebo `amount`, `min_nights`, `min_days_before`, `age_group_code` NULL, `promo_code`, `applies_to_fixed_stay`, `valid_from`, `valid_to` | `type`: `LENGTH`, `EARLY_BOOKING`, `SENIOR`, `PROMO`; ručná zľava nie je pravidlo, ale riadok kalkulácie. Zľavy sú nezávislé a nesčítavajú sa; uplatňujú sa len na riadky platené klientom (kap. 5, krok 8) a len na balíky z `price_discount_target`; na cenu za pobyt (`PER_STAY`) sa uplatní, len ak je `applies_to_fixed_stay = true` (predvolene nie) |
| `price_discount_target` | `price_discount_id`, `package_id` NULL | Na ktoré balíky sa zľava vzťahuje; `package_id` NULL = bežné ubytovanie bez balíka. Zľava bez cieľov sa neuplatní nikde |
| `payer_coverage` | `payer_id`, `package_id` (hradený balík), `room_category_id` (hradená kategória, zhoduje sa so `stay.surcharge_category_id`), `valid_from`, `valid_to`, `amount_per_night` | Zmluvná úhrada poisťovne alebo firmy za noc hradeného balíka; pacient za hradený balík neplatí |

**Nové stĺpce existujúcich tabuliek**: `reservation.promo_code`. Cenník, ktorý cenu garantuje, nie je na karte, ale na každom riadku kalkulácie (`price_list_id`).

**Balíky a krytie karty**

| Tabuľka | Stĺpce | Poznámka |
| --- | --- | --- |
| `reservation_package` | `reservation_id`, `reservation_guest_id` NULL (NULL = celá karta), `package_id`, `date_from`, `date_to`, `source` `MANUAL \| AUTO` | Balíky karty a ich obdobie: hradený alebo základný balík hosťa a doplnkové balíky. `AUTO` navrhne systém z údajov karty (kategória pobytu iná než hradená → `UPGRADE`, `exclusive_room_use` → `EXCLUSIVE_USE`) a recepcia ho potvrdí alebo odoberie |
| `reservation_guest_coverage` | `reservation_guest_id`, `payer_id`, `approval_no` NULL, `date_from`, `date_to` | Potvrdenie poisťovne pacienta: noci v polootvorenom intervale `[date_from, date_to)` hradí poisťovňa (hradený balík), všetky ostatné noci hosťa platí klient. Hosť bez záznamu je samoplatca. Ide o osobné údaje, ich čítanie sa audituje (kap. 8) |

**Kalkulácia karty**

| Tabuľka | Stĺpce | Poznámka |
| --- | --- | --- |
| `reservation_price` | `reservation_id` (unikátne), `calculated_at`, `total`, `total_client`, `total_payer`, `locked_at`, `locked_by`, `stale` | Posledný výsledok; `stale = true`, keď sa zmenil pobyt a prepočet ešte nebežal |
| `reservation_price_line` | `reservation_price_id`, `kind` `ACCOMMODATION \| PACKAGE \| ADDON \| SURCHARGE \| DISCOUNT \| COVERAGE \| MANUAL`, `stay_id` NULL, `reservation_guest_id` NULL, `date_from`, `date_to`, `nights`, `unit_amount`, `amount`, `payer_id` NULL, `price_list_id`, `provisional`, `vat_rate`, `source` (kód sadzby / pravidla), `note` | Riadky sa tvoria za hosťa a zlúčia sa len za rovnaké noci, balík, sadzbu a cenník; `payer_id` NULL = platí klient; `price_list_id` nesie garanciu ceny; `provisional` = noc bez pobytu ocenená z rezervovanej kategórie; ručný riadok vyžaduje `note` (dôvod) |
| `reservation_price_day` | `reservation_price_id`, `date`, `part`, `service_code`, `reservation_guest_id` NULL, `payer_id`, `gross`, `vat_rate`, `net`, `vat`, `posted_at` NULL | Rozpis tržby a DPH po dňoch a službách pre nočnú uzávierku a fakturáciu; DPH sa vyráta spätne z ceny brutto; súčet za kartu = `reservation_price.total`. `posted_at` sa nastaví až pri uzavretí karty (kap. 7) |

Kalkulácia je **snapshot**: číta sa z nej spätne, aká cena platila, aj keď sa cenník neskôr zmení. História zmien kalkulácie je v audite (zmena riadkov = `audit_change`).

## 5. Výpočet ceny

`PriceCalculator` je čistá funkcia v `pricing/domain` (unit testy bez Springu, ako `PriceCategoryResolver`): z karty, jej pobytov, balíkov, krytia a cenníkových dát vráti riadky kalkulácie. Rovnaký výpočet slúži pre kartu aj pre ponuku pred jej založením. Počíta sa výlučne z údajov jednej karty (kap. 3).

1. **Noci a jednotky.** Každá noc termínu karty a každý hosť dostane riadok. Ak má noc pobyt, ocení sa podľa neho; inak sa ocení z `reservation.booked_category_id` a riadok je `provisional`, kým sa nepridelí lôžko (karta bez pobytov, alebo pridelená len čiastočne). Provisional riadky sa nevytvárajú pri kartách v stave `CHECKED_OUT`, `CANCELLED` a `NO_SHOW`. Jednotka je vždy hosť × noc (cena za lôžko a noc).
2. **Cenník (garancia).** Pre každú noc, ktorá ešte nemá riadok, sa použije aktívny cenník platný pre dátum noci v deň oceňovania (obchodný deň recepcie, nie systémový dátum); cenník je jeden, nezávisí od strediska ani platiteľa. Pri založení karty je to deň založenia. Použitý cenník sa uloží na riadok (`price_list_id`) a ocenená noc sa neprepočítava, kým sa nezmení jej vstup (kap. 7). Žiadny cenník = chyba `NO_PRICE_LIST` s dátumom.
3. **Sezóna.** Sezóna cenníka, ktorá obsahuje dátum noci, s najvyššou `priority`.
4. **Balíky a krytie.** Pre každého hosťa a noc sa z `reservation_package` určí balík. Ak má hosť krytie a noc leží v jeho schválenom období `[date_from, date_to)`, ide o **hradený balík** (základné lôžko + strava); inak platí základný balík alebo samotná sadzba ubytovania.
5. **Základná sadzba a úpravy osôb.** `price_rate` pre sezónu, kategóriu pre cenu pobytu (`stay.price_category_id`), balík a obsadenosť izby v tú noc. Obsadenosť je počet hostí **tej istej karty** v izbe. Cena tretej a ďalšej osoby je definovaná v cenotvorbe: sadzbou pre obsadenosť 3 a viac, alebo úpravou podľa poradia (`occupancy_modifier.person_order`). Hostia karty sa zoradia vždy rovnako: najprv dospelí od najstaršieho (dospelý = hosť mimo skupiny `CHILD` alebo bez dátumu narodenia), potom deti; v rámci toho osoby na bežných lôžkach pred prístelkami, pri zhode podľa ID hosťa; poradie je `person_order`. **Prvá osoba je vždy dospelý**: karta bez dospelého hosťa je neplatná (chyba `NO_ADULT_GUEST`, kontroluje sa pri založení karty a pri zmene hostí). Na každého hosťa sa uplatní jedna `occupancy_modifier`: vyhrá najkonkrétnejšia zhoda (poradie, veková skupina, typ lôžka, kategória), pri rovnakej konkrétnosti vyššia `priority`; pravidlo s vyplneným poradím platí len pre tú osobu. Úprava dá pevnú cenu, percento alebo sumu, nikdy menej než 0. Prístelka bez úpravy stojí `extra_bed_amount`. Pre hradený balík sa sadzba nepoužije, výška úhrady je zmluvná (krok 7). Chýbajúca sadzba = chyba `NO_RATE` s kategóriou a sezónou, nikdy cena 0.
6. **Doplnkové balíky a príplatky.** Doplnkové balíky karty (`UPGRADE`, `EXCLUSIVE_USE`) sa oceňujú sadzbou balíka podľa sezóny a kategórie. Príplatky: prístelka a skorý príchod / neskorý odchod (raz za pobyt). Príplatok za dieťa už nie je: vek rieši `occupancy_modifier` v kroku 5.
7. **Platitelia.** Riadky hradeného balíka sa rozdelia na `COVERAGE` (platí poisťovňa alebo firma podľa `payer_coverage`) a 0 € pre klienta; všetky ostatné riadky platí klient (kap. 6).
8. **Zľavy.** Vyhodnotia sa všetky platné pravidlá cenníka (dĺžka pobytu, včasná rezervácia, veková skupina, promo kód). Každá zľava je nezávislá a nesčítava sa s inou: uplatní sa len na riadky platené klientom, ktorých balík je v `price_discount_target` (riadok `ACCOMMODATION`, `PACKAGE` alebo `ADDON`; nikdy nie príplatok ani krytie poisťovňou). Ak na riadok sedí viac zliav, použije sa jedna, najvýhodnejšia pre klienta (percentá a sumy sa porovnajú v eurách na rovnakom základe). Zľava nepresiahne `pricing.maxDiscountPercent` a je samostatný riadok `DISCOUNT` platený klientom.
9. **Zaokrúhlenie, zlúčenie a rozpis balíka.** Riadky sa tvoria za hosťa; noci hosťa s rovnakým balíkom, sadzbou a cenníkom sa zlúčia do jedného riadku (`20. – 24. 12., 4 noci × 55,00`). **Zaokrúhľuje sa na riadku**: suma riadka = jednotková cena × noci (alebo percento základu), zaokrúhlená raz na 2 desatinné miesta (`HALF_UP`); súčet kalkulácie je súčet zaokrúhlených riadkov. Cena balíka sa rozpíše na služby z `package_item` (čiastka × množstvo × frekvencia, s ich DPH); rozdiel medzi cenou balíka a súčtom služieb sa dorovná do položky ubytovania, takže rozpis vždy sedí na cent. Cena je brutto, DPH sa vyráta spätne z rozpisu. Rozpis tržby a DPH po dňoch (`reservation_price_day`) sa vedie pre nočnú uzávierku, ale do tržby sa zaúčtuje až pri uzavretí karty (kap. 7); služba raz za týždeň sa účtuje v prvú noc každého začatého týždňa pobytu.
10. **Uloženie.** Zmenia sa len riadky, ktorých vstup sa zmenil; ostatné ostanú nedotknuté, takže audit zaznamená len skutočné zmeny. Všetko v jednej transakcii s auditom.

**Cena za pobyt** (`unit = PER_STAY`): sadzba sa vyberie podľa sezóny noci príchodu a platí pre celý pobyt aj cez hranicu sezón. Je to suma za hosťa.

- **Pobyt s presne `nights` nocami**: jeden riadok „Balík N nocí“ so sumou `amount`.
- **Dlhší pobyt**: riadok balíka + noci navyše za bežnú nočnú sadzbu podľa aktuálneho cenníka platného v deň predĺženia (kroky 3–5); pôvodná cena balíka sa nemení.
- **Kratší pobyt** (skrátenie po založení karty): cena balíka **prepadá**, hosť platí celú sumu `amount`. Kartu kratšiu než `nights` nemožno s balíkom založiť (chyba `PACKAGE_TOO_SHORT`).
- **Rozpočítanie na noci**: pre platiteľov, zľavy a prepočet pri presťahovaní sa suma balíka rozdelí rovnomerne na jeho noci; zvyšok po zaokrúhlení ide na poslednú noc, takže súčet sedí na cent.
- **Zľavy**: na cenu za pobyt sa uplatňujú len pravidlá, ktoré to výslovne povoľujú (zľava za dĺžku pobytu býva už v cene balíka).

Príklad (ilustračné ceny): „Relaxačný týždeň“ 7 nocí za 690,00 € za osobu, aktuálna nočná sadzba 95,00 €. Dvaja hostia na 9 nocí zaplatia 2 × 690,00 € + 2 × 2 × 95,00 € = 1 760,00 €. Ak sa pobyt skráti na 5 nocí, cena balíka prepadá: každý hosť platí aj tak 690,00 €, spolu 1 380,00 €.

**Príklad** (ilustračné ceny): karta s pacientom poisťovne a sprievodnou osobou (samoplatca), kategória Štandard 2L, pobyt 20. – 27. 12. (7 nocí), neskorý odchod. Cenník: zimná sezóna 55,00 € a Vianoce (`date_from` 24. 12., `date_to` 27. 12., teda noci 24., 25. a 26. 12.) 75,00 € za osobu a noc, neskorý odchod 15,00 €, zľava 5 % od 7 nocí. Poisťovňa hradí hradený balík „Kúpeľný pobyt – základ“ za 48,00 € na noc, pacient má schválené obdobie 20. – 27. 12. Intervaly sa zapisujú polootvorené ako pobyt (od – do, noc odchodu sa nepočíta).

| Riadok | Hosť | Noci | Sadzba | Platí | Suma |
| --- | --- | --- | --- | --- | --- |
| Hradený balík, 20. – 27. 12. | pacient | 7 | 48,00 € | poisťovňa | 336,00 € |
| Ubytovanie, zimná sezóna, 20. – 24. 12. | sprievod | 4 | 55,00 € | klient | 220,00 € |
| Ubytovanie, Vianoce, 24. – 27. 12. | sprievod | 3 | 75,00 € | klient | 225,00 € |
| Neskorý odchod | karta | – | 15,00 € | klient | 15,00 € |
| Zľava za dĺžku pobytu 5 % (z 445,00 €) | – | – | – | klient | −22,25 € |
| **Spolu platí klient** | | | | | **437,75 €** |
| **Spolu platí poisťovňa** | | | | | **336,00 €** |

Zľava sa tu vzťahuje na bežné ubytovanie (cieľ zľavy bez balíka) sprievodnej osoby (445,00 €); príplatok ani hradený balík pacienta sa nezlacňujú.

## 6. Krytie hosťa a rozdelenie ceny medzi platiteľov

Poisťovňa hradí **len pacienta** (rozhodnutie 26. 11. 2026). Krytie preto nie je na karte, ale na hosťovi: pacient má potvrdenie poisťovne so schváleným obdobím a v ňom hradený balík (základné lôžko + strava). Cena hradeného balíka je pre pacienta **0 €**, poisťovni sa účtuje zmluvná úhrada za noc. Všetko ostatné platí klient.

| Kto a kedy | Platí platiteľ | Platí klient |
| --- | --- | --- |
| Pacient, noc v schválenom období | úhradu za noc hradeného balíka (`payer_coverage`) | 0 € za hradený balík |
| Pacient, doplnkové balíky (vyššia kategória, výhradné užívanie izby) a príplatky | – | všetko; na balíky sa smie uplatniť zľava |
| Pacient, noc mimo schváleného obdobia (dni navyše) | – | všetko podľa bežnej sadzby |
| Sprievodná osoba a každý hosť bez krytia (samoplatca) | – | všetko |
| Karta firmy (`COMPANY`) | riadky hostí s krytím podľa zmluvy (`payer_coverage`) | to, čo zmluva nekryje |

**Schválené obdobie a dni navyše.** Pri založení karty recepcia označí, kto je pacient, vyberie poisťovňu a zadá obdobie z potvrdenia (predvolene termín karty) a voliteľne číslo potvrdenia. Pri predĺžení pobytu alebo posune termínu sa noci mimo obdobia ocenia automaticky ako platené klientom, bez ďalšieho zadávania („všetky dni navyše si hradí klient sám“); recepcia dostane upozornenie, že od istého dňa platí klient. Ak poisťovňa obdobie predĺži, recepcia ho zmení jednou úpravou krytia a dotknuté noci sa prepočítajú.

**Vyššia kategória a výhradné užívanie izby** nie sú doplatok vypočítaný z rozdielu cien, ale **doplnkové balíky s vlastnou cenou**. Ak je pobyt pacienta v inej kategórii, než hradí poisťovňa (`stay.surcharge_category_id`), alebo má karta `exclusive_room_use`, systém navrhne balík `UPGRADE` alebo `EXCLUSIVE_USE` a recepcia ho potvrdí alebo odoberie. Pacient sám v dvojlôžkovej izbe tak platí len cenu balíka „Výhradné užívanie izby“, bez ohľadu na to, kto býva v susedných izbách (kap. 3). Balík výhradného užívania izby (blokované lôžko) je príplatok za noc za celú kartu, nie plná cena držaného lôžka.

**Zľava** sa počíta zo základu: riadky `ACCOMMODATION`, `PACKAGE` a `ADDON` platené klientom, nie z hradeného balíka a nie z príplatkov. Či sa má vzťahovať aj na bežné ubytovanie sprievodnej osoby, určuje cieľ zľavy v cenníku (kap. 9).

**Príklad** (ilustračné ceny): pacient sám v dvojlôžkovej izbe na 7 nocí, doplnkový balík „Výhradné užívanie izby“ 30,00 € za noc, zľava 5 % od 7 nocí. Poisťovňa zaplatí 7 × 48,00 € = 336,00 €, klient 7 × 30,00 € = 210,00 € − 10,50 € = 199,50 €.

## 7. Zmeny, garancia a zamknutie ceny

**Cena sa garantuje pri založení karty** (rozhodnutie 26. 11. 2026): ak je karta založená tri mesiace pred pobytom, ponúknutá cena za zvolený rozsah sa nezmení, ani keď sa cenník medzitým zmení. Garanciu nesie `price_list_id` na každom riadku (kap. 5, krok 2): noc sa ocení cenníkom platným v deň oceňovania a už ocenená noc sa neprepočítava, kým sa nezmení jej vstup. Prepočítaný riadok si ponechá pôvodný cenník (zmena kategórie pobytu zmení sadzbu, nie tarifu); nový cenník dostanú len noci, ktoré riadok ešte nemali. Prepočet spúšťajú len zmeny na samotnej karte; zmena na inej karte (príchod hosťa do susedného lôžka, uvoľnenie izby) ho nespustí.

| Udalosť | Čo sa stane s cenou |
| --- | --- |
| Založenie karty | Prvý výpočet podľa cenníkov aktívnych v deň založenia (obchodný deň recepcie, HLD kap. 5.8); bez pobytu z rezervovanej kategórie (`provisional`); cenníky sa pripnú na riadky |
| Pridelenie lôžka, presťahovanie, výmena (UC7–UC11) | Prepočet riadkov dotknutých pobytov v tej istej transakcii ako zmena pobytu; `provisional` riadky nahradia skutočné, ktoré si ponechajú pôvodný cenník |
| Zmena kategórie pre cenu, typu ceny (UC12–UC14) | Prepočet dotknutých pobytov s ich pôvodným cenníkom |
| Skrátenie pobytu | Zvyšné noci ostanú za pôvodné ceny, riadky zrušených nocí sa odstránia; pri balíku s pevnou cenou za pobyt cena prepadá (ostáva celá suma) |
| Predĺženie, posun termínu | Pôvodné noci sa nemenia; nové noci sú nová ponuka a ocenia sa cenníkmi platnými v deň zmeny (podľa aktuálnej cenotvorby, rozhodnutie 26. 11. 2026). Noci mimo schváleného obdobia poisťovne platí klient (kap. 6) |
| Zmena krytia, balíkov, hostí, promo kódu | Prepočet dotknutých riadkov |
| Zmena platiteľa karty | Prepočet; po príchode len s oprávnením `PRICE_OVERRIDE` |
| Nový alebo upravený cenník | Existujúce kalkulácie sa **nemenia**. Recepcia môže kartu zámerne **preceniť podľa aktuálneho cenníka** (`PRICE_OVERRIDE`) a vidí rozdiel pred potvrdením |
| Odchod (check-out) | Poradie: skrátenie pobytov → prepočet → **zámok** (`locked_at`) a **zaúčtovanie tržby** po dňoch (`posted_at`): suma sa účtuje až po uzavretí karty, teda v deň odubytovania. Ak je kalkulácia `stale`, odchod ponúkne potvrditeľné upozornenie `PRICE_STALE` (HLD kap. 6.3); ďalšia zmena zamknutej ceny len s `PRICE_OVERRIDE` a dôvodom |
| Zrušenie, neprišiel | Karta sa uzavrie a jej tržba sa zaúčtuje v deň zrušenia; storno poplatky a poplatok za „neprišiel“ sú zatiaľ mimo rozsahu, takže sa nepočítajú. Kalkulácia sa zachová v audite |

**Prepočet počas ubytovania nikdy nezlyhá kvôli cene**: ak chýba sadzba (`NO_RATE`), zmena pobytu prejde a kalkulácia dostane `stale = true` s upozornením. Recepcia vidí na karte „Cena nie je aktuálna“ a nočná uzávierka to hlási ako zistenie na vedomie (nové pravidlo `PRICE_STALE`).

**Ručná úprava**: riadok `MANUAL` (zľava alebo príplatok) s povinným dôvodom. Limit percenta ručnej zľavy je číslo pri roli, rovnako ako limit nocí pri `STAY_CREATE` (HLD kap. 8.3). Prepočet ručné riadky zachová.

## 8. REST API, oprávnenia a audit

Všetky endpointy sú pod `/api`, chyby v jednotnom formáte `ProblemDetail` (HLD kap. 6.3), každý zápis cez `@AuditedOperation`.

| Endpoint | Účel | Oprávnenie |
| --- | --- | --- |
| `GET /reservations/{id}/price` | Kalkulácia karty s riadkami a súčtami za platiteľa a klienta | `PRICE_VIEW` |
| `POST /reservations/{id}/price/preview` | „Čo ak“: výpočet so zmenenými vstupmi (balík, promo kód, cenník) bez uloženia; rozdiel oproti uloženej cene | `PRICE_VIEW` |
| `POST /reservations/{id}/price/recalculate` | Prepočet zmenených a chýbajúcich riadkov (aj pri `stale`); ceny už ocenených nocí nemení | `PRICE_EDIT` |
| `POST /reservations/{id}/price/reprice` | Zámerné preceňovanie podľa aktuálnych cenníkov s náhľadom rozdielu | `PRICE_OVERRIDE` |
| `POST /reservations/{id}/price/manual-lines`, `DELETE …/manual-lines/{lineId}` | Ručná zľava alebo príplatok s dôvodom | `PRICE_OVERRIDE` (limit %) |
| `POST /reservations/{id}/price/lock`, `/unlock` | Zamknutie a odomknutie ceny | `PRICE_OVERRIDE` |
| `GET/PUT/DELETE /reservations/{id}/guests/{guestId}/coverage` | Krytie hosťa: poisťovňa, číslo potvrdenia, schválené obdobie | `PRICE_EDIT` |
| `GET/PUT /reservations/{id}/packages` | Balíky karty (hradený, základný, doplnkový); potvrdenie alebo odobratie navrhnutých (`AUTO`) | `PRICE_EDIT` |
| `POST /pricing/quote` | Ponuka pred založením karty: kategória, termín, hostia s vekom a krytím, platiteľ, balíky | `PRICE_VIEW` |
| `GET/POST/PATCH /price-lists`, `POST /price-lists/{id}/copy`, `/activate`, `/archive` | Správa cenníkov; aktívny cenník sa nemení, mení sa jeho kópia | `PRICE_LIST_EDIT` |
| `GET/PUT /price-lists/{id}/seasons`, `/rates`, `/modifiers`, `/surcharges`, `/discounts` | Sezóny, sadzby (tabuľka kategória × sezóna), úpravy osôb, príplatky, zľavy | `PRICE_LIST_EDIT` |
| `GET/POST/PATCH /packages`, `/packages/{id}/items`, `/payers/{id}/coverage` | Balíky, ich služby a úhrady platiteľov | `PRICE_LIST_EDIT` |
| `GET/PUT /age-groups` | Vekové skupiny (dieťa, senior…) | `PRICE_LIST_EDIT` |

**Nové oprávnenia** (modul `pricing`, HLD kap. 8.3):

| Oprávnenie | Limit | Recepčná | Vedúca recepcie | Administrátor | Obchodné oddelenie |
| --- | --- | --- | --- | --- | --- |
| `PRICE_VIEW` – vidieť cenu a ponuku | – | áno | áno | áno | áno |
| `PRICE_EDIT` – prepočítať cenu | – | áno | áno | – | – |
| `PRICE_OVERRIDE` – ručná zľava, odomknutie ceny, preceňovanie podľa aktuálneho cenníka | max. % zľavy | 10 % | 100 % | – | – |
| `PRICE_LIST_EDIT` – cenníky, balíky, úhrady, vekové skupiny | – | – | – | áno | áno |

**Nová rola Obchodné oddelenie** má v aplikácii dostupnú len cenotvorbu (cenníky, sezóny, balíky, úhrady, vekové skupiny, ponuka); k rezerváciám, hosťom a plánu nemá prístup. Správu cenníkov som jej priradil výlučne (pôvodne ju mala aj vedúca recepcie; vedúca recepcie cenníky len číta). Ak ju má mať vedúca recepcie aj naďalej, zmení sa to jedným riadkom v matici rolí.

Limity v tabuľke sú návrh a menia sa pri roli, nie v kóde. Audit: zmena cenníka zapíše `audit_change` s hodnotami pred a po; kalkulácia karty sa zapisuje spolu so zmenou, ktorá ju vyvolala (jedna udalosť auditu). Ceny nie sú osobné údaje, čítanie kalkulácie sa preto neaudituje, okrem mien hostí v riadkoch (podľa HLD kap. 7.4). Údaje o krytí (poisťovňa, číslo potvrdenia, obdobie) sú osobné údaje o hosťovi: ich čítanie sa audituje ako `CONTACT`.

**Zobrazenie na karte.** V paneli Hostia je pri každom hosťovi vidieť, kto je hradený poisťovňou a od kedy do kedy (napr. „Poisťovňa · 20. 12. – 27. 12.“) a kto je samoplatca. Sekcia Cena zobrazí riadky po hosťoch s doplnkovými balíkmi a súčty „Platí klient“ a „Platí poisťovňa“; v bočnom paneli je súčet klienta, ktorý je pri plne hradenom pacientovi 0,00 €. Dni mimo schváleného obdobia sú označené ako „platí klient“.

## 9. Otvorené otázky a návrh tiketov

**Rozhodnuté 26. 11. 2026**

| Otázka | Rozhodnutie |
| --- | --- |
| Cena podľa cenníka v dátum noci, alebo v dátum založenia karty? | V deň založenia karty; ponúknutá cena sa nemení (kap. 7) |
| Cena za lôžko alebo za izbu; závisí od strediska či platiteľa? | Za lôžko a noc; od strediska ani platiteľa nezávisí (kap. 3, 4) |
| Ceny s DPH alebo bez? | Brutto; DPH sa vyráta spätne z rozpisu balíka (kap. 4) |
| Koho hradí poisťovňa? | Len pacienta; sprievodná osoba je samoplatca (kap. 6) |
| Čo sú dni mimo potvrdenia poisťovne? | Platí ich klient, automaticky a jednoducho (kap. 6) |
| Ako sa rieši doplatok (vyššia kategória, osoba sama v izbe)? | Doplnkovými balíkmi; výhradné užívanie izby je príplatok za noc cez balík, nie plná cena držaného lôžka (kap. 6) |
| Na čo sa smie uplatniť zľava? | Len na platbu nad rámec krytia poisťovňou (kap. 5, krok 8) |
| Sčítavanie zliav | Zľavy sa nesčítavajú; každá je nezávislá a vzťahuje sa na konkrétne balíky (kap. 3, 5) |
| Zaokrúhľovanie | Na riadku (kap. 5, krok 9) |
| Zdražie presun do vyššej kategórie kartu? | O presune a cene rozhoduje recepcia pri presune (UC12–UC13); cenotvorba berie `stay.price_category_id` |
| Dvaja samoplatci na rôznych kartách v jednej izbe | Každý platí sadzbu pre 1 osobu (kap. 3) |
| Cena tretej a ďalšej osoby | Definuje ju cenotvorba v cenníku: sadzba pre obsadenosť 3+ alebo úprava podľa poradia osoby (kap. 5, krok 5) |
| Smie cena karty závisieť od iných kariet? | Nie (kap. 3) |
| Odkiaľ cenotvorba berie kategóriu izby? | Z `room.category_id` / `stay.price_category_id`, bez pobytu z `booked_category_id` (kap. 1) |
| Vekové hranice | Konfigurovateľné v DB (`age_group`); na začiatok dieťa 0–17 a senior od 71 rokov, v dokončených rokoch k príchodu (kap. 4) |
| Kto je prvá osoba v izbe? | Vždy dospelý; karta bez dospelého je neplatná (kap. 5) |
| Skrátenie balíka s pevnou cenou a noci navyše | Cena prepadá; noci navyše podľa aktuálneho cenníka (kap. 5, 7) |
| Storno a „neprišiel“ | Zatiaľ mimo rozsahu; pri zrušení rezervácie je tržba 0 € |
| Miestny poplatok | Rieši fakturácia, nie cenotvorba |
| Kto spravuje cenníky? | Nová rola Obchodné oddelenie (kap. 8) |
| Kedy sa tržba účtuje? | Rozpis je po dňoch v nočnej uzávierke, zaúčtuje sa až pri uzavretí karty: odubytovanie alebo zrušenie (kap. 7) |

**Na overenie so zákazníkom**

- [ ] Má sa nejaká zľava vzťahovať aj na bežné ubytovanie sprievodnej osoby (cieľ zľavy bez balíka), alebo len na balíky?
- [ ] Ceny detí: dieťa na bežnom lôžku, dieťa na prístelke a dieťa bez lôžka (cenu tretej a ďalšej osoby definuje cenník). Majú deti vždy vlastný záznam hosťa s dátumom narodenia? Bez neho sa hosť oceňuje ako dospelý.
- [ ] Katalóg balíkov (názvy, strava, počet procedúr za deň, minimálna dĺžka), rozpis ich cien na ubytovanie, stravu a služby s DPH a zmluvná úhrada za noc podľa poisťovne a kategórie; čo presne obsahuje potvrdenie poisťovne (číslo, obdobie, kategória).

**Návrh tiketov** (poradie = závislosti)

| # | Tiket | Výsledok |
| --- | --- | --- |
| C1 | Modul `pricing`: migrácie cenníkov, sezón, sadzieb, úprav osôb, balíkov (základný, hradený, doplnkový) a ich služieb, príplatkov, zliav a úhrad; `reservation_package`, `reservation_guest_coverage`, `age_group`; oprávnenia a nová rola Obchodné oddelenie | Schéma a seed demo cenníka (fiktívne dáta) |
| C1b | Zosúladenie schémy `pricing` s v3 novou migráciou (nad C1, bez zásahu do existujúcich migrácií) | Schéma zodpovedá HLD v3 |
| C2 | `PriceCalculator` v `pricing/domain` s unit testami (sezóny, obsadenosť v rámci karty, poradie osôb (prvý vždy dospelý), vekové skupiny, prístelka, cena za pobyt, doplnkové balíky, nezávislé zľavy len na vybrané balíky a platby klienta, rozpis balíka, zaokrúhlenie na riadku) a testami invariantov: cena karty nezávisí od iných kariet, súčet riadkov = celkom, klient + platiteľ = celkom | Jadro výpočtu |
| C3 | Krytie hosťa: schválené obdobie, dni navyše, rozdelenie medzi platiteľov | `COVERAGE` riadky |
| C4 | Kalkulácia karty: uloženie po riadkoch, garancia (pripnutý cenník, prepočet len zmenených vstupov), `provisional` pred pridelením lôžka, `stale`, zamknutie a zaúčtovanie tržby pri uzavretí karty, pravidlo uzávierky `PRICE_STALE`, voliteľný rozpis po dňoch | Cena na karte vždy aktuálna a garantovaná |
| C5 | API ceny, krytia a balíkov karty, ponuka (`/pricing/quote`), ručné riadky, preceňovanie | Endpointy s testami |
| C6 | Správa cenníkov: API + kópia a aktivácia (kontrola úplnosti sadzieb a prekrytia cenníkov) | Cenníky ako dáta |
| C7 | Doplnenie `HLD-ubytovanie.md` (kap. 2.5, 4, 6.1, 8.3 vrátane novej roly Obchodné oddelenie, 9, `closing_rule`) a väzba modulov: udalosť po zápise pobytu, jeden prepočet na kartu | Dokumenty a moduly v súlade |
| F-C1 | Frontend: cena a krytie na detaile karty (kto je hradený poisťovňou od kedy do kedy, kto je samoplatca, súčet klienta v bočnom paneli), cena v bočnom paneli plánu, náhľad zmeny ceny pri presťahovaní | Recepcia vidí cenu a krytie |
| F-C2 | Frontend: ponuka pri novej rezervácii, označenie pacienta, výber poisťovne a obdobia | Cena pred založením karty |
| F-C3 | Frontend: správa cenníkov (mriežka sadzieb kategória × sezóna) | Údržba cien bez vývojára |

## 10. Komerčný segment – revenue manažment pre samoplatcov (v4)

Kapitoly 1–9 počítajú cenu jednej karty. Táto kapitola k nim pridáva nástroje, ktorými obchodné oddelenie riadi tržbu zo samoplatcov: kanály predaja a ich provízie, sezónne koeficienty a obmedzenia pobytu, cenu podľa obsadenosti, maržu balíkov, doplnkový predaj a ukazovatele. Vychádza zo stratégie cenotvorby pre komerčný segment, ktorú dodal zákazník 16. 12. 2026. Všetky čísla v príkladoch sú ilustračné.

**Rozsah.** Platí pre hostí, ktorých platí klient (samoplatca, sprievodná osoba, dni mimo krytia). Hradený balík poisťovne (kap. 6) sa týmito pravidlami **nemení**: neplatí naň koeficient, cena podľa obsadenosti, provízia ani zľava kanála. Spojenie s Booking.com a inými portálmi je naďalej 2. generácia (HLD-ubytovanie kap. 5.9); v 1. generácii recepcia zadá kanál na karte ručne a pravidlá kanála slúžia na výpočet ceny, provízie a reporty.

### 10.1 Produktové línie a marža balíka

Balíky z kap. 4 (`package`, `package_item`) pokrývajú obsah aj cenu produktových línií (napr. „Wellness & Relax“ 2 noci, polpenzia, 1× masáž, termálny kúpeľ). Doplní sa:

- **Produktová línia** `package.product_line` (napr. `WELLNESS`, `SENIOR`, `MEDICAL`, `DETOX`) na zoskupenie v ponuke a reportoch.
- **Dni nástupu** `package.arrival_weekdays` (zoznam dní ISO 1–7, NULL = ľubovoľný deň), napr. „Wellness & Relax“ len piatok, „Seniorský oddych“ len nedeľa alebo pondelok. Recepciu deň nástupu neobmedzuje (kap. 10.2).
- **Náklad služby** `package_item.cost_amount` (netto, za jednotku) a **náklad ubytovania** `price_rate.cost_amount` NULL. Z nich sa počíta **marža balíka** = (cena bez DPH − náklady − provízia kanála) / cena bez DPH. Marža je len informácia pre obchodné oddelenie (správa cenníkov a report, kap. 10.6); cenu pre hosťa neovplyvní a recepcia ju nevidí. Náklady zadáva ručne obchodné oddelenie a sú **nepovinné**: ak nie sú zadané, do výpočtu nevstupujú (nepredpokladá sa náklad 0 €) a marža balíka sa zobrazí ako „neurčená“ (rozhodnutie 16. 12. 2026).

Príklad: balík 229,00 € s DPH, bez DPH napr. 205,00 €, náklady 72,60 € → marža pri priamom predaji 64,6 %; pri predaji cez portál s províziou 15 % je to (205,00 − 72,60 − 30,75) / 205,00 = 49,6 %.

### 10.2 Sezóny: koeficienty, minimálna dĺžka a dni nástupu

Výpočet ceny naďalej číta **absolútne sadzby** sezóny (`price_rate`), takže kap. 5 sa nemení. Koeficient je pomôcka pri tvorbe cenníka:

| Stĺpec `price_season` | Význam |
| --- | --- |
| `coefficient` NULL | Násobok základnej sezóny, napr. mimosezóna 0,85, vedľajšia 1,00 (báza), hlavná 1,25, top špičky (Veľká noc, Silvester) 1,45–1,60 |
| `base_season_id` NULL | Sezóna, ktorej sadzby sa násobia (báza) |
| `min_nights` NULL | Minimálna dĺžka pobytu (MinLOS) pre príchod v tejto sezóne, napr. hlavná sezóna 2 noci, špičky 3–4 noci |
| `arrival_weekdays` NULL | Povolené dni nástupu v sezóne |

Akcia **„Vygenerovať sadzby z koeficientu“** v správe cenníkov (len cenník v stave `DRAFT`) vypočíta sadzby sezóny = sadzba bázy × koeficient, zaokrúhlené podľa nastavenia `pricing.rateRounding` (napr. na celé eurá). Vygenerované sadzby sa uložia ako bežné riadky a dajú sa ručne upraviť; zmena koeficientu ich prepíše len po potvrdení. Ceny za pobyt (`PER_STAY`) sa negenerujú, balíky majú cenu stanovenú zámerne.

**MinLOS a dni nástupu pre recepciu neplatia** (rozhodnutie 16. 12. 2026): karta sa pri recepcii založí s ľubovoľnou dĺžkou a dňom príchodu, bez chyby aj bez upozornenia. Pravidlá sa v 1. generácii len evidujú v cenníku a uplatnia sa pri online predaji (2. generácia, HLD-ubytovanie kap. 5.9) podľa sezóny noci príchodu, len pre karty platené klientom. Minimálna dĺžka balíka s cenou za pobyt (`PACKAGE_TOO_SHORT`, kap. 5) sa tým nemení.

### 10.3 Kanály predaja, provízie a ochrana marže

Nová tabuľka **`sales_channel`** a stĺpec **`reservation.sales_channel_id`** (povinný pre nové karty; predvolený je kanál recepcie, existujúce karty dostanú kanál `DIRECT` v migrácii).

| Tabuľka | Stĺpce | Poznámka |
| --- | --- | --- |
| `sales_channel` | `code`, `name`, `type` `DIRECT \| OTA \| AGENCY \| DISCOUNT_PORTAL`, `commission_percent`, `price_adjust_percent`, `board_types` NULL, `active` | Napr. priamy predaj 0 % provízia; Booking.com 15–18 % provízia a cena +15 %, len raňajky alebo polpenzia; cestovné kancelárie 15–20 %; zľavové portály 18–25 % |
| `sales_channel_rule` | `sales_channel_id`, `rule` `STOP_SALE \| SEASON_ONLY \| PACKAGE_ONLY`, `price_season_id` NULL, `package_id` NULL, `occupancy_above_percent` NULL, `date_from` NULL, `date_to` NULL | Kedy kanál nesmie predávať: stop-sale nad obsadenosť (napr. OTA pri > 70 %), predaj len v určitých sezónach (zľavové portály len mimosezóna) alebo len vybrané balíky |
| `sales_channel_allotment` | `sales_channel_id`, `room_category_id`, `date_from`, `date_to`, `beds`, `release_days` | Zazmluvnená kapacita cestovnej kancelárie; voľné lôžka kontingentu sa uvoľnia `release_days` (napr. 14) dní pred nocou. Kontingent je evidencia pre ponuku a report, lôžka v pláne neblokuje |

**Cena podľa kanála.** Sadzba z kap. 5, krok 5 sa vynásobí `1 + price_adjust_percent / 100` a zaokrúhli na riadku. Provízia nie je súčasť ceny pre hosťa: kalkulácia ju uloží ako informačný riadok `kind = COMMISSION` (nezapočíta sa do `total`, platí ju kúpeľ kanálu) a ide do marže a reportov. **Garancia najnižšej ceny** pri priamom predaji teda znamená, že priamy kanál má `price_adjust_percent = 0` a ostatné kanály nesmú mať záporné navýšenie; správa cenníkov to kontroluje. Zľavy obmedzené na kanál určuje `price_discount.sales_channel_id` (NULL = všetky kanály). **Výhody kanála** (pri priamom predaji napr. parkovanie, skorý príchod) sa na karte účtujú ako **položka za 0 €** (rozhodnutie 16. 12. 2026): tabuľka `sales_channel_benefit` (`sales_channel_id`, `service_code` alebo `surcharge_type`, `unit` `PER_STAY | PER_NIGHT`) určí, čo kanál dáva; kalkulácia pridá riadok `kind = BENEFIT` s bežnou cenou služby v `unit_amount`, sumou 0,00 € a zdrojom „výhoda kanála“. Recepcia tak vidí, na čo má hosť nárok, a report ukáže hodnotu poskytnutých výhod. Príplatok, ktorý výhoda pokrýva (napr. `EARLY_CHECK_IN`), sa potom neúčtuje.

**Stop-sale a pravidlá kanála** sa vyhodnotia pri ponuke a založení karty. Porušenie dá upozornenie `CHANNEL_CLOSED`, ktoré vedúca recepcie môže potvrdiť; recepciu neblokuje, lebo v 1. generácii zadáva rezervácie z kanála ručne a izba už bola predaná. V 2. generácii sa tie isté pravidlá posielajú do online systému.

### 10.4 Dynamická cena podľa obsadenosti (BAR)

**Rozhodnutie zákazníka zo 16. 12. 2026: cena karty závisí od obsadenosti hotela.** Mení sa tým rozhodnutie z 26. 11. 2026 „cena karty nikdy nezávisí od iných kariet“ (kap. 3). Garancia ceny (kap. 7) ostáva: obsadenosť ovplyvní cenu len v okamihu ocenenia noci, potom je noc zamrznutá. Dynamická cena sa dá pre inštaláciu vypnúť nastavením `pricing.dynamic.enabled` (predvolene zapnutá) alebo tým, že cenník nemá žiadne kroky obsadenosti.

- Tabuľka `occupancy_price_step`: `price_list_id`, `occupancy_above_percent`, `price_adjust_percent`, `sales_channel_type` NULL; napr. obsadenosť > 70 % → +15 %, > 85 % → +25 %. Uplatní sa najvyšší dosiahnutý krok.
- **Obsadenosť hotela** = obsadené lôžka **strediska** (`centre`, všetky jeho budovy) v danú noc / lôžka v predaji (bez blokovaných), tak ako ju ukazuje plán ubytovania (HLD-ubytovanie kap. 5.1). Počíta sa **v okamihu oceňovania** noci, teda pri ponuke, založení karty alebo pri predĺžení.
- Stredisko sa určí z kategórie pre cenu (`room_category.centre_id`), takže je známe aj pri ponuke a pri karte bez pridelenia lôžka (rezervovaná kategória).
- Výsledok sa uloží na riadok (`occupancy_step_percent`) a ďalej sa už nemení: ocenená noc sa neprepočíta, ani keď obsadenosť klesne alebo stúpne. Zmena na inej karte tak cenu existujúcej karty nezmení, iba cenu **nových** ponúk.
- Krok sa uplatní len na riadky `ACCOMMODATION` a `PACKAGE` platené klientom; nie na hradený balík, príplatky ani doplnkové balíky. Poradie: sadzba → úprava osoby → kanál → krok obsadenosti → zľava.

### 10.5 Doplnkový predaj (upsell) a doplnkové tržby

Lievik zo stratégie má štyri fázy. Systém ich podporí takto:

| Fáza | Ponuka | Ako to rieši TheraSuite |
| --- | --- | --- |
| Pred príchodom (e-mail, SMS) | upgrade izby (+15 € / noc), včasná rezervácia procedúr | Upgrade = doplnkový balík `UPGRADE` (kap. 6). Rozosielanie e-mailov a SMS je mimo rozsahu (systém beží v internej sieti); recepcia ponuku pridá na kartu |
| Check-in (recepcia) | neskorý odchod v nedeľu, uvítací balíček | Príplatok `LATE_CHECK_OUT` (môže mať platnosť podľa dňa v týždni), uvítací balíček = položka doplnkového predaja |
| Počas pobytu (balneo, gastro) | happy hours 14:00–17:00 −20 % na masáže pondelok až štvrtok, párové procedúry | Doplnkový predaj služieb s časovou zľavou (nižšie) |
| Pri odchode | kozmetika, darčekové poukazy, zľava na ďalší pobyt | Doplnkový predaj tovaru; zľava na ďalší pobyt = jednorazový promo kód; darčekové poukazy predáva a uplatňuje pokladňa, mimo TheraSuite |

**Doplnkový predaj na kartu** (nové):

| Tabuľka | Stĺpce | Poznámka |
| --- | --- | --- |
| `service_catalog` | `service_code`, `name`, `part` `SERVICES \| FOOD \| GOODS`, `category` (napr. `MASSAGE`, `COSMETICS`), `amount`, `vat_rate`, `cost_amount` NULL, `active` | Cenník samostatne predávaných procedúr a tovaru; patrí k cenníku (`price_list_id`) |
| `reservation_service` | `reservation_id`, `reservation_guest_id` NULL, `service_code`, `date`, `time` NULL, `quantity`, `unit_amount`, `discount_id` NULL, `amount`, `vat_rate` | Predaná služba na karte; vstupuje do kalkulácie ako riadok `kind = SERVICE` platený klientom a do rozpisu tržby po dňoch (`reservation_price_day`) |

**Časová zľava** (happy hours): `price_discount.type = TIME_WINDOW` s doplnenými stĺpcami `weekdays`, `time_from`, `time_to` a cieľom na kategóriu služby (`price_discount_target.service_category`). Platí pre čas termínu služby, nie pre čas predaja. Pravidlo „zľavy sa nesčítavajú“ (kap. 3) platí aj tu.

**Zľava na ďalší pobyt**: pri odchode recepcia vygeneruje jednorazový promo kód (`price_discount.type = PROMO`, nové `max_uses = 1`, `issued_for_client_id`), ktorý sa uplatní ako bežný promo kód.

Plánovanie procedúr (termíny, terapeuti, kapacita balnea) nie je súčasťou cenotvorby; `reservation_service` eviduje len predaj a cenu.

### 10.6 Ukazovatele (KPI)

Nový report **Revenue manažment** v module `report` pre rolu Obchodné oddelenie, za zvolené obdobie a stredisko. Tržba sa berie zo zaúčtovaného rozpisu (`reservation_price_day.posted_at`), teda z uzavretých kariet (kap. 7).

| Ukazovateľ | Výpočet | Cieľ zo stratégie |
| --- | --- | --- |
| **TRevPAR** | celková tržba (ubytovanie + balíky + doplnkový predaj, bez DPH) / izbové noci v predaji | – |
| **RevPAR, ADR** | tržba za ubytovanie / izbové noci v predaji; tržba za ubytovanie / predané izbové noci | – |
| **Capture rate balneo** | hostia s aspoň jednou službou kategórie balneo z doplnkového predaja / všetci hostia s pobytom | > 45 % |
| **Direct booking ratio** | karty kanála `DIRECT` / všetky karty platené klientom | > 65 % |
| **ALOS** | noci / karty | – |
| **Marža a provízie podľa kanála** | tržba, provízia (`COMMISSION`) a marža za kanál a produktovú líniu | – |
| **Využitie kontingentov** | predané / zazmluvnené lôžka kontingentu, uvoľnené lôžka | – |

### 10.7 Oprávnenia, API a väzby

- Správa kanálov, pravidiel, kontingentov, krokov obsadenosti, katalógu služieb a koeficientov: `PRICE_LIST_EDIT` (Obchodné oddelenie, administrátor). Endpointy `GET/POST/PATCH /sales-channels`, `/sales-channels/{id}/rules`, `/allotments`, `GET/PUT /price-lists/{id}/occupancy-steps`, `/services`, `POST /price-lists/{id}/seasons/{seasonId}/generate-rates`.
- Doplnkový predaj na karte: `GET/POST/DELETE /reservations/{id}/services`, oprávnenie `PRICE_EDIT` (recepcia).
- Report: `GET /reports/revenue?from&to&centreId`, nové oprávnenie `REVENUE_REPORT_VIEW` (Obchodné oddelenie, vedúca recepcie). Marža a náklady sú viditeľné len s týmto oprávnením alebo `PRICE_LIST_EDIT`.
- `POST /pricing/quote` a `/reservations/{id}/price/preview` dostanú vstup `salesChannelId` a vo výsledku upozornenie `CHANNEL_CLOSED`. Ide o rozšírenie verejného API, nie zmenu existujúcich polí.
- Všetky zmeny schémy sú nové migrácie; existujúce sa nemenia.

### 10.8 Otázky na zákazníka (v4)

- [x] **Dynamická cena podľa obsadenosti**: áno, cena karty závisí od obsadenosti hotela (rozhodnutie 16. 12. 2026, kap. 10.4).
- [x] Obsadenosť hotela sa počíta za celé stredisko (rozhodnutie 16. 12. 2026); stredisko určí kategória pre cenu, aj pri ponuke bez lôžka.
- [x] Krok obsadenosti sa nepočíta osobitne za kategóriu izby, len za celé stredisko (rozhodnutie 16. 12. 2026).
- [x] MinLOS a dni nástupu pre recepciu neplatia, len pre online predaj v 2. generácii (rozhodnutie 16. 12. 2026, kap. 10.2).
- [x] Náklady pre maržu zadáva ručne obchodné oddelenie; nezadané do výpočtu nevstupujú (rozhodnutie 16. 12. 2026, kap. 10.1).
- [x] Výhody priameho predaja sa účtujú na karte ako položka za 0 € (rozhodnutie 16. 12. 2026, kap. 10.3).
- [x] Darčekové poukazy sa predávajú aj uplatňujú v pokladni, nie v TheraSuite (rozhodnutie 16. 12. 2026).
- [x] Vedľajšia sezóna má koeficient 1,00 a je báza; údaj „1 %“ v stratégii je chyba (rozhodnutie 16. 12. 2026).

### 10.9 Návrh tiketov (v4)

| # | Tiket | Výsledok |
| --- | --- | --- |
| C9 | Kanály predaja: `sales_channel`, `reservation.sales_channel_id`, navýšenie ceny kanála, riadok `COMMISSION`, zľavy obmedzené na kanál, výhody kanála ako položky za 0 € | Cena a provízia podľa kanála |
| C10 | Pravidlá kanála a kontingenty: stop-sale, len sezóna, len balík, uvoľnenie kontingentu; upozornenie `CHANNEL_CLOSED` | Ochrana marže |
| C11 | Sezóny: koeficient a generovanie sadzieb, evidencia MinLOS a dní nástupu (sezóna aj balík) pre online predaj | Rýchlejšia tvorba cenníka |
| C12 | Marža: náklady na službách a sadzbách, výpočet marže balíka v správe cenníkov | Obchodné oddelenie vidí maržu |
| C13 | Doplnkový predaj: `service_catalog`, `reservation_service`, časová zľava, jednorazový promo kód pri odchode | Upsell na karte |
| C14 | Dynamická cena podľa obsadenosti hotela (kap. 10.4) | BAR s garanciou ceny |
| C15 | Report Revenue manažment (KPI kap. 10.6) | Ukazovatele pre obchodné oddelenie |
| F-C4 | Frontend: kanál na karte a v ponuke, upozornenie stop-sale | Recepcia zadá kanál |
| F-C5 | Frontend: správa kanálov, kontingentov, koeficientov a katalógu služieb; marža v mriežke sadzieb | Údržba bez vývojára |
| F-C6 | Frontend: doplnkový predaj na karte a report KPI | Upsell a prehľad tržieb |
