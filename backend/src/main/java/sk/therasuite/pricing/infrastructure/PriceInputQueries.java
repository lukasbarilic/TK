package sk.therasuite.pricing.infrastructure;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;
import sk.therasuite.pricing.domain.PriceData;
import sk.therasuite.pricing.domain.PriceData.AmountKind;
import sk.therasuite.pricing.domain.PriceData.Frequency;
import sk.therasuite.pricing.domain.PriceData.ModifierKind;
import sk.therasuite.pricing.domain.PriceData.PackageKind;
import sk.therasuite.pricing.domain.PriceData.RateUnit;
import sk.therasuite.pricing.domain.PriceData.ServicePart;
import sk.therasuite.pricing.domain.PriceData.SurchargeType;
import sk.therasuite.pricing.domain.PriceRequest;

/** Čítanie vstupov výpočtu ceny: údaje karty a cenníkové dáta (len čítanie, bez entít). */
@Repository
public class PriceInputQueries {

  /** Karta s údajmi, ktoré ovplyvňujú cenu. */
  public record CardRow(
      long id,
      String status,
      LocalDate arrivalDate,
      LocalDate departureDate,
      long bookedCategoryId,
      long payerId,
      String promoCode,
      boolean earlyCheckIn,
      boolean lateCheckOut,
      boolean exclusiveRoomUse,
      LocalDate createdDate) {}

  /** Pobyt (lôžkový pásik) karty s izbou a typom lôžka. */
  public record StayRow(
      long id,
      long bedId,
      long roomId,
      PriceRequest.BedType bedType,
      long priceCategoryId,
      Long surchargeCategoryId,
      LocalDate dateFrom,
      LocalDate dateTo) {}

  private final JdbcTemplate jdbc;

  public PriceInputQueries(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public CardRow card(long reservationId) {
    return jdbc
        .query(
            "select id, status, arrival_date, departure_date, booked_category_id, payer_id,"
                + " promo_code, early_check_in, late_check_out, exclusive_room_use,"
                + " (created_at at time zone 'UTC')::date from reservation where id = ?",
            (rs, i) ->
                new CardRow(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getObject(3, LocalDate.class),
                    rs.getObject(4, LocalDate.class),
                    rs.getLong(5),
                    rs.getLong(6),
                    rs.getString(7),
                    rs.getBoolean(8),
                    rs.getBoolean(9),
                    rs.getBoolean(10),
                    rs.getObject(11, LocalDate.class)),
            reservationId)
        .stream()
        .findFirst()
        .orElse(null);
  }

  /** Hostia karty bez zrušených, v poradí ID; dátum narodenia môže byť NULL. */
  public List<PriceRequest.Guest> guests(long reservationId) {
    return jdbc.query(
        "select g.id, c.birth_date from reservation_guest g join client c on c.id = g.client_id"
            + " where g.reservation_id = ? and not g.cancelled order by g.id",
        (rs, i) -> new PriceRequest.Guest(rs.getLong(1), rs.getObject(2, LocalDate.class)),
        reservationId);
  }

  public List<StayRow> stays(long reservationId) {
    return jdbc.query(
        "select s.id, s.bed_id, b.room_id, b.type, s.price_category_id, s.surcharge_category_id,"
            + " s.date_from, s.date_to from stay s join bed b on b.id = s.bed_id"
            + " where s.reservation_id = ? order by s.date_from, s.bed_id, s.id",
        (rs, i) ->
            new StayRow(
                rs.getLong(1),
                rs.getLong(2),
                rs.getLong(3),
                PriceRequest.BedType.valueOf(rs.getString(4)),
                rs.getLong(5),
                (Long) rs.getObject(6),
                rs.getObject(7, LocalDate.class),
                rs.getObject(8, LocalDate.class)),
        reservationId);
  }

  public List<PriceRequest.PackageAssignment> packages(long reservationId) {
    return jdbc.query(
        "select reservation_guest_id, package_id, date_from, date_to from reservation_package"
            + " where reservation_id = ? order by id",
        (rs, i) ->
            new PriceRequest.PackageAssignment(
                (Long) rs.getObject(1),
                rs.getLong(2),
                rs.getObject(3, LocalDate.class),
                rs.getObject(4, LocalDate.class)),
        reservationId);
  }

  public List<PriceRequest.GuestCoverage> coverages(long reservationId) {
    return jdbc.query(
        "select c.reservation_guest_id, c.payer_id, c.date_from, c.date_to"
            + " from reservation_guest_coverage c join reservation_guest g on g.id = c.reservation_guest_id"
            + " where g.reservation_id = ? order by c.id",
        (rs, i) ->
            new PriceRequest.GuestCoverage(
                rs.getLong(1),
                rs.getLong(2),
                rs.getObject(3, LocalDate.class),
                rs.getObject(4, LocalDate.class)),
        reservationId);
  }

  /** ID klienta hosťa, ak hosť patrí na kartu a nie je zrušený; inak {@code null}. */
  public Long guestClientId(long reservationId, long guestId) {
    return jdbc
        .queryForList(
            "select client_id from reservation_guest where id = ? and reservation_id = ?"
                + " and not cancelled",
            Long.class,
            guestId,
            reservationId)
        .stream()
        .findFirst()
        .orElse(null);
  }

  /** Typ platiteľa ({@code SELF}, {@code INSURER}, {@code COMPANY}) alebo {@code null}. */
  public String payerType(long payerId) {
    return jdbc.queryForList("select type from payer where id = ?", String.class, payerId).stream()
        .findFirst()
        .orElse(null);
  }

  /** {@code true} ak balík existuje a je aktívny. */
  public boolean packageActive(long packageId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select count(*) > 0 from package where id = ? and active", Boolean.class, packageId));
  }

  /** Recepcie pobytov karty; bez pobytu všetky recepcie. */
  public List<Long> receptionIds(long reservationId) {
    List<Long> own =
        jdbc.queryForList(
            "select distinct bu.reception_id from stay s join bed b on b.id = s.bed_id"
                + " join room rm on rm.id = b.room_id join building bu on bu.id = rm.building_id"
                + " where s.reservation_id = ?",
            Long.class,
            reservationId);
    return own.isEmpty() ? jdbc.queryForList("select id from reception order by id", Long.class) : own;
  }

  /** Cenníky: všetky aktívne a ďalšie z {@code extraIds} (cenníky už ocenených riadkov). */
  public List<PriceData.PriceList> priceLists(Collection<Long> extraIds) {
    Map<Long, PriceListHead> heads = new LinkedHashMap<>();
    String extra = extraIds.isEmpty() ? "" : " or id in (" + ids(extraIds) + ")";
    jdbc.query(
        "select id, valid_from, valid_to from price_list where status = 'ACTIVE'"
            + extra
            + " order by id",
        rs -> {
          heads.put(
              rs.getLong(1),
              new PriceListHead(rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class)));
        });
    if (heads.isEmpty()) {
      return List.of();
    }
    String in = ids(heads.keySet());
    Map<Long, List<PriceData.Season>> seasons = new HashMap<>();
    Map<Long, Long> seasonToList = new HashMap<>();
    jdbc.query(
        "select id, price_list_id, code, date_from, date_to, priority from price_season"
            + " where price_list_id in ("
            + in
            + ")",
        rs -> {
          long listId = rs.getLong(2);
          seasonToList.put(rs.getLong(1), listId);
          seasons
              .computeIfAbsent(listId, k -> new ArrayList<>())
              .add(
                  new PriceData.Season(
                      rs.getLong(1),
                      rs.getString(3),
                      rs.getObject(4, LocalDate.class),
                      rs.getObject(5, LocalDate.class),
                      rs.getInt(6)));
        });
    Map<Long, List<PriceData.Rate>> rates = new HashMap<>();
    jdbc.query(
        "select r.id, r.price_season_id, r.room_category_id, r.package_id, r.occupancy, r.amount,"
            + " r.extra_bed_amount, r.unit, r.nights, r.vat_rate from price_rate r"
            + " join price_season s on s.id = r.price_season_id where s.price_list_id in ("
            + in
            + ")",
        (RowCallbackHandler) rs ->
            rates
                .computeIfAbsent(seasonToList.get(rs.getLong(2)), k -> new ArrayList<>())
                .add(
                    new PriceData.Rate(
                        rs.getLong(1),
                        rs.getLong(2),
                        rs.getLong(3),
                        (Long) rs.getObject(4),
                        (Integer) rs.getObject(5),
                        rs.getBigDecimal(6),
                        rs.getBigDecimal(7),
                        RateUnit.valueOf(rs.getString(8)),
                        (Integer) rs.getObject(9),
                        rs.getBigDecimal(10))));
    Map<Long, List<PriceData.Modifier>> modifiers = new HashMap<>();
    jdbc.query(
        "select id, price_list_id, room_category_id, person_order, age_group_code, bed_type, kind,"
            + " value, priority from occupancy_modifier where price_list_id in ("
            + in
            + ")",
        rs -> {
          String bed = rs.getString(6);
          modifiers
              .computeIfAbsent(rs.getLong(2), k -> new ArrayList<>())
              .add(
                  new PriceData.Modifier(
                      rs.getLong(1),
                      (Long) rs.getObject(3),
                      (Integer) rs.getObject(4),
                      rs.getString(5),
                      bed == null ? null : PriceRequest.BedType.valueOf(bed),
                      ModifierKind.valueOf(rs.getString(7)),
                      rs.getBigDecimal(8),
                      rs.getInt(9)));
        });
    Map<Long, List<PriceData.Surcharge>> surcharges = new HashMap<>();
    jdbc.query(
        "select id, price_list_id, code, type, amount, amount_kind, vat_rate from price_surcharge"
            + " where price_list_id in ("
            + in
            + ")",
        (RowCallbackHandler) rs ->
            surcharges
                .computeIfAbsent(rs.getLong(2), k -> new ArrayList<>())
                .add(
                    new PriceData.Surcharge(
                        rs.getLong(1),
                        rs.getString(3),
                        SurchargeType.valueOf(rs.getString(4)),
                        rs.getBigDecimal(5),
                        AmountKind.valueOf(rs.getString(6)),
                        rs.getBigDecimal(7))));
    Map<Long, Set<Long>> targets = new HashMap<>();
    Map<Long, Boolean> plain = new HashMap<>();
    jdbc.query(
        "select t.price_discount_id, t.package_id from price_discount_target t"
            + " join price_discount d on d.id = t.price_discount_id where d.price_list_id in ("
            + in
            + ")",
        rs -> {
          long discountId = rs.getLong(1);
          Long packageId = (Long) rs.getObject(2);
          if (packageId == null) {
            plain.put(discountId, true);
          } else {
            targets.computeIfAbsent(discountId, k -> new java.util.HashSet<>()).add(packageId);
          }
        });
    Map<Long, List<PriceData.Discount>> discounts = new HashMap<>();
    jdbc.query(
        "select id, price_list_id, code, percent, amount, min_nights, min_days_before,"
            + " age_group_code, promo_code, valid_from, valid_to, priority, applies_to_fixed_stay"
            + " from price_discount where price_list_id in ("
            + in
            + ")",
        rs -> {
          long id = rs.getLong(1);
          discounts
              .computeIfAbsent(rs.getLong(2), k -> new ArrayList<>())
              .add(
                  new PriceData.Discount(
                      id,
                      rs.getString(3),
                      rs.getBigDecimal(4),
                      rs.getBigDecimal(5),
                      (Integer) rs.getObject(6),
                      (Integer) rs.getObject(7),
                      rs.getString(8),
                      rs.getString(9),
                      rs.getObject(10, LocalDate.class),
                      rs.getObject(11, LocalDate.class),
                      rs.getInt(12),
                      targets.getOrDefault(id, Set.of()),
                      plain.getOrDefault(id, false),
                      rs.getBoolean(13)));
        });
    List<PriceData.PriceList> result = new ArrayList<>();
    heads.forEach(
        (id, head) ->
            result.add(
                new PriceData.PriceList(
                    id,
                    head.validFrom(),
                    head.validTo(),
                    seasons.get(id),
                    rates.get(id),
                    modifiers.get(id),
                    surcharges.get(id),
                    discounts.get(id))));
    return result;
  }

  public List<PriceData.PackageDef> packageDefs() {
    Map<Long, List<PriceData.PackageItem>> items = new HashMap<>();
    jdbc.query(
        "select package_id, service_code, part, allocated_amount, vat_rate, frequency, quantity"
            + " from package_item order by id",
        (RowCallbackHandler) rs ->
            items
                .computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                .add(
                    new PriceData.PackageItem(
                        rs.getString(2),
                        ServicePart.valueOf(rs.getString(3)),
                        rs.getBigDecimal(4),
                        rs.getBigDecimal(5),
                        Frequency.valueOf(rs.getString(6)),
                        rs.getInt(7))));
    return jdbc.query(
        "select p.id, p.code, p.kind, p.min_nights,"
            + " (select i.vat_rate from package_item i where i.package_id = p.id"
            + "  and i.part = 'ACCOMMODATION' order by i.id limit 1) from package p order by p.id",
        (rs, i) ->
            new PriceData.PackageDef(
                rs.getLong(1),
                rs.getString(2),
                PackageKind.valueOf(rs.getString(3)),
                (Integer) rs.getObject(4),
                rs.getBigDecimal(5) == null ? java.math.BigDecimal.valueOf(19) : rs.getBigDecimal(5),
                items.get(rs.getLong(1))));
  }

  public List<PriceData.AgeGroup> ageGroups() {
    return jdbc.query(
        "select code, age_from, age_to from age_group order by id",
        (rs, i) -> new PriceData.AgeGroup(rs.getString(1), rs.getInt(2), (Integer) rs.getObject(3)));
  }

  public List<PriceData.PayerCoverage> payerCoverages() {
    return jdbc.query(
        "select payer_id, package_id, room_category_id, valid_from, valid_to, amount_per_night"
            + " from payer_coverage order by id",
        (rs, i) ->
            new PriceData.PayerCoverage(
                rs.getLong(1),
                rs.getLong(2),
                rs.getLong(3),
                rs.getObject(4, LocalDate.class),
                rs.getObject(5, LocalDate.class),
                rs.getBigDecimal(6)));
  }

  private record PriceListHead(LocalDate validFrom, LocalDate validTo) {}

  private static String ids(Collection<Long> ids) {
    return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
  }

}
