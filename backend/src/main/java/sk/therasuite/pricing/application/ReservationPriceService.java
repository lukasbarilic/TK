package sk.therasuite.pricing.application;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.businessday.application.BusinessDateProvider;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.domain.PriceCalculator;
import sk.therasuite.pricing.domain.PriceData;
import sk.therasuite.pricing.domain.PriceRequest;
import sk.therasuite.pricing.domain.PriceResult;
import sk.therasuite.pricing.domain.PricingException;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.CardRow;
import sk.therasuite.pricing.infrastructure.ReservationPrice;
import sk.therasuite.pricing.infrastructure.ReservationPriceDay;
import sk.therasuite.pricing.infrastructure.ReservationPriceDayRepository;
import sk.therasuite.pricing.infrastructure.ReservationPriceLine;
import sk.therasuite.pricing.infrastructure.ReservationPriceLineRepository;
import sk.therasuite.pricing.infrastructure.ReservationPriceRepository;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.AuthenticatedUser;
import sk.therasuite.shared.application.ApiException;

/**
 * Kalkulácia karty (docs/HLD-cenotvorba.md kap. 5 a 7): ukladá riadky, drží garanciu ceny
 * (cenník pripnutý na riadku), po zmene prepočíta len zmenené riadky, pri chýbajúcej sadzbe označí
 * kalkuláciu ako neaktuálnu a pri uzavretí karty cenu zamkne a zaúčtuje tržbu po dňoch.
 */
@Service
public class ReservationPriceService {

  private static final Set<String> CLOSED = Set.of("CHECKED_OUT", "CANCELLED", "NO_SHOW");
  private static final Set<String> OPEN = Set.of("RESERVED", "CHECKED_IN");
  private static final String MANUAL = "MANUAL";

  /**
   * Zmenené vstupy pre výpočet „čo ak“ a preceňovanie; {@code null} znamená vstup karty bez zmeny.
   *
   * @param currentPriceLists oceniť všetky noci aktuálnymi cenníkmi (bez garancie pôvodného)
   */
  public record WhatIf(
      String promoCode,
      List<PriceRequest.PackageAssignment> packages,
      boolean currentPriceLists) {
    static final WhatIf NONE = new WhatIf(null, null, false);
  }

  private final PriceInputQueries inputs;
  private final ReservationPriceRepository prices;
  private final ReservationPriceLineRepository lines;
  private final ReservationPriceDayRepository days;
  private final BusinessDateProvider businessDates;
  private final PermissionChecker permissions;
  private final EntityManager entityManager;
  private final PriceCalculator calculator = new PriceCalculator();

  public ReservationPriceService(
      PriceInputQueries inputs,
      ReservationPriceRepository prices,
      ReservationPriceLineRepository lines,
      ReservationPriceDayRepository days,
      BusinessDateProvider businessDates,
      PermissionChecker permissions,
      EntityManager entityManager) {
    this.inputs = inputs;
    this.prices = prices;
    this.lines = lines;
    this.days = days;
    this.businessDates = businessDates;
    this.permissions = permissions;
    this.entityManager = entityManager;
  }

  /**
   * Prepočet po zmene karty v tej istej transakcii. Zamknutú cenu nemení. Chyba ceny zmenu nikdy
   * nezruší: kalkulácia sa označí {@code stale}. Uzavretá karta (odubytovaná, zrušená, neprišiel)
   * sa po prepočte zamkne a tržba sa zaúčtuje.
   */
  @Transactional
  public void recalculate(long reservationId) {
    entityManager.flush();
    CardRow card = inputs.card(reservationId);
    if (card == null) {
      return;
    }
    ReservationPrice price = prices.findByReservationId(reservationId).orElse(null);
    boolean existed = price != null;
    if (price == null) {
      price = prices.saveAndFlush(new ReservationPrice(reservationId));
    }
    if (price.isLocked()) {
      return;
    }
    apply(card, price, existed, WhatIf.NONE, false);
    if (CLOSED.contains(card.status())) {
      close(card, price);
    }
  }

  /**
   * Zmena zamknutej ceny: len s oprávnením {@code PRICE_OVERRIDE} a dôvodom. Cena sa prepočíta a
   * zámok ostáva; zaúčtované dni sa nahradia novým rozpisom.
   */
  @AuditedOperation(operation = "PRICE_OVERRIDE")
  @Transactional
  public void overrideLockedPrice(long reservationId, String reason) {
    permissions.require(Permissions.PRICE_OVERRIDE);
    if (reason == null || reason.isBlank()) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Dôvod zmeny zamknutej ceny je povinný.");
    }
    entityManager.flush();
    CardRow card = inputs.card(reservationId);
    ReservationPrice price = prices.findByReservationId(reservationId).orElse(null);
    if (card == null || price == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Karta nemá kalkuláciu ceny.");
    }
    apply(card, price, true, WhatIf.NONE, false);
    if (price.isLocked()) {
      days.deleteAll(days.findByReservationPriceIdOrderById(price.getId()));
      days.flush();
      post(card, price);
    }
  }

  // ---------------------------------------------------------------- REST API (kap. 8)

  /** Uložená kalkulácia karty (PRICE_VIEW). */
  @Transactional(readOnly = true)
  public PriceView view(long reservationId) {
    permissions.require(Permissions.PRICE_VIEW);
    requireCard(reservationId);
    ReservationPrice price = requirePrice(reservationId);
    return PriceView.of(price, lines.findByReservationPriceIdOrderById(price.getId()));
  }

  /**
   * „Čo ak“: výpočet so zmenenými vstupmi bez uloženia a rozdiel oproti uloženej cene
   * (PRICE_VIEW).
   */
  @Transactional(readOnly = true)
  public PriceView.Comparison preview(long reservationId, WhatIf whatIf) {
    permissions.require(Permissions.PRICE_VIEW);
    return compare(reservationId, whatIf);
  }

  /** Prepočet zmenených a chýbajúcich riadkov, aj pri neaktuálnej cene (PRICE_EDIT). */
  @AuditedOperation(operation = "PRICE_RECALCULATE")
  @Transactional
  public PriceView recalculateOnRequest(long reservationId) {
    permissions.require(Permissions.PRICE_EDIT);
    CardRow card = requireCard(reservationId);
    entityManager.flush();
    boolean existed = prices.findByReservationId(reservationId).isPresent();
    ReservationPrice price = existingOrNew(reservationId);
    requireUnlocked(price);
    apply(card, price, existed, WhatIf.NONE, false);
    return PriceView.of(price, lines.findByReservationPriceIdOrderById(price.getId()));
  }

  /**
   * Zámerné preceňovanie podľa aktuálnych cenníkov (PRICE_OVERRIDE). Vráti nový stav a rozdiel
   * oproti pôvodnému súčtu; chyba výpočtu (napr. chýbajúca sadzba) nič nezmení.
   */
  @AuditedOperation(operation = "PRICE_REPRICE")
  @Transactional
  public PriceView.Comparison reprice(long reservationId) {
    permissions.require(Permissions.PRICE_OVERRIDE);
    CardRow card = requireCard(reservationId);
    entityManager.flush();
    ReservationPrice price = requirePrice(reservationId);
    requireUnlocked(price);
    BigDecimal previous = price.getTotal();
    apply(card, price, true, new WhatIf(null, null, true), true);
    PriceView view = PriceView.of(price, lines.findByReservationPriceIdOrderById(price.getId()));
    return new PriceView.Comparison(view, previous, view.total().subtract(previous));
  }

  /** Zamknutie ceny; už zamknutú cenu nemení (PRICE_OVERRIDE). */
  @AuditedOperation(operation = "PRICE_LOCK")
  @Transactional
  public PriceView lock(long reservationId) {
    permissions.require(Permissions.PRICE_OVERRIDE);
    requireCard(reservationId);
    ReservationPrice price = requirePrice(reservationId);
    if (!price.isLocked()) {
      price.lock(Instant.now(), currentUserId().orElse(null));
      prices.saveAndFlush(price);
    }
    return PriceView.of(price, lines.findByReservationPriceIdOrderById(price.getId()));
  }

  /** Odomknutie ceny (PRICE_OVERRIDE); nezamknutú cenu nemení. */
  @AuditedOperation(operation = "PRICE_UNLOCK")
  @Transactional
  public PriceView unlock(long reservationId) {
    permissions.require(Permissions.PRICE_OVERRIDE);
    requireCard(reservationId);
    ReservationPrice price = requirePrice(reservationId);
    if (price.isLocked()) {
      price.unlock();
      prices.saveAndFlush(price);
    }
    return PriceView.of(price, lines.findByReservationPriceIdOrderById(price.getId()));
  }

  /** Zmena vstupov ceny (krytie, balíky, ručné riadky) je na zamknutej cene zakázaná. */
  public void requireUnlocked(long reservationId) {
    prices.findByReservationId(reservationId).ifPresent(this::requireUnlocked);
  }

  private void requireUnlocked(ReservationPrice price) {
    if (price.isLocked()) {
      throw new ApiException(
          HttpStatus.CONFLICT, "PRICE_LOCKED", "Cena karty je zamknutá. Najprv ju odomknite.");
    }
  }

  private PriceView.Comparison compare(long reservationId, WhatIf whatIf) {
    CardRow card = requireCard(reservationId);
    ReservationPrice stored = prices.findByReservationId(reservationId).orElse(null);
    List<ReservationPriceLine> all =
        stored == null ? List.of() : lines.findByReservationPriceIdOrderById(stored.getId());
    List<ReservationPriceLine> existing =
        all.stream().filter(l -> !MANUAL.equals(l.getKind())).toList();
    List<ReservationPriceLine> manual =
        all.stream().filter(l -> MANUAL.equals(l.getKind())).toList();
    PriceResult result;
    try {
      result = calculate(card, existing, stored != null, whatIf);
    } catch (PricingException e) {
      throw PriceView.error(e);
    }
    PriceView view =
        PriceView.of(reservationId, result, manual, stored != null && stored.isLocked());
    BigDecimal previous = stored == null ? BigDecimal.ZERO : stored.getTotal();
    return new PriceView.Comparison(view, previous, view.total().subtract(previous));
  }

  private CardRow requireCard(long reservationId) {
    CardRow card = inputs.card(reservationId);
    if (card == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Karta neexistuje.");
    }
    return card;
  }

  private ReservationPrice requirePrice(long reservationId) {
    return prices
        .findByReservationId(reservationId)
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND, "NOT_FOUND", "Karta nemá kalkuláciu ceny."));
  }

  private ReservationPrice existingOrNew(long reservationId) {
    return prices
        .findByReservationId(reservationId)
        .orElseGet(() -> prices.saveAndFlush(new ReservationPrice(reservationId)));
  }

  // ---------------------------------------------------------------- prepočet

  private void apply(
      CardRow card, ReservationPrice price, boolean existed, WhatIf whatIf, boolean failOnError) {
    List<ReservationPriceLine> existing =
        lines.findByReservationPriceIdOrderById(price.getId()).stream()
            .filter(l -> !MANUAL.equals(l.getKind()))
            .toList();
    PriceResult result;
    try {
      result = calculate(card, existing, existed, whatIf);
    } catch (PricingException e) {
      if (failOnError) {
        throw PriceView.error(e);
      }
      price.setStale(true);
      prices.save(price);
      return;
    }
    persistLines(price, existing, result.lines());
    BigDecimal manual = manualTotal(price);
    price.setTotals(
        result.total().add(manual), result.totalClient().add(manual), result.totalPayer());
    price.setStale(false);
    prices.saveAndFlush(price);
  }

  private BigDecimal manualTotal(ReservationPrice price) {
    return lines.findByReservationPriceIdOrderById(price.getId()).stream()
        .filter(l -> MANUAL.equals(l.getKind()))
        .map(ReservationPriceLine::getAmount)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private PriceResult calculate(
      CardRow card, List<ReservationPriceLine> existing, boolean shorteningAllowed, WhatIf whatIf) {
    List<PriceRequest.Guest> guests = inputs.guests(card.id());
    List<PriceRequest.Stay> stays =
        StayGuestAssigner.assign(
            guests, inputs.stays(card.id()), card.arrivalDate(), card.departureDate());
    PriceRequest request =
        new PriceRequest(
            card.arrivalDate(),
            card.departureDate(),
            card.bookedCategoryId(),
            pricingDate(card),
            card.createdDate(),
            guests,
            stays,
            whatIf.packages() != null ? whatIf.packages() : inputs.packages(card.id()),
            inputs.coverages(card.id()),
            whatIf.promoCode() != null ? whatIf.promoCode() : card.promoCode(),
            card.earlyCheckIn(),
            card.lateCheckOut(),
            OPEN.contains(card.status()),
            shorteningAllowed);
    Map<LocalDate, Long> pinned =
        whatIf.currentPriceLists() ? Map.of() : pinnedPriceLists(card, existing);
    List<PriceData.PriceList> loaded = inputs.priceLists(new HashSet<>(pinned.values()));
    PriceData data =
        new PriceData(
            effectiveLists(card, loaded, pinned),
            inputs.packageDefs(),
            inputs.ageGroups(),
            inputs.payerCoverages(),
            null);
    return calculator.calculate(request, data);
  }

  /** Obchodný deň karty: neskorší z obchodných dní recepcií jej pobytov; inak deň založenia. */
  private LocalDate pricingDate(CardRow card) {
    LocalDate latest = null;
    for (long reception : inputs.receptionIds(card.id())) {
      try {
        LocalDate day = businessDates.current(reception);
        if (latest == null || day.isAfter(latest)) {
          latest = day;
        }
      } catch (ApiException e) {
        // recepcia bez otvoreného obchodného dňa sa preskočí
      }
    }
    return latest != null ? latest : card.createdDate();
  }

  /** Cenník každej už ocenenej noci (garancia ceny); zrušené noci mimo termínu karty sa vynechajú. */
  private static Map<LocalDate, Long> pinnedPriceLists(
      CardRow card, List<ReservationPriceLine> existing) {
    Map<LocalDate, Long> pinned = new HashMap<>();
    for (ReservationPriceLine l : existing) {
      if (l.getPriceListId() == null) {
        continue;
      }
      for (LocalDate d = l.getDateFrom(); d.isBefore(l.getDateTo()); d = d.plusDays(1)) {
        if (!d.isBefore(card.arrivalDate()) && d.isBefore(card.departureDate())) {
          pinned.putIfAbsent(d, l.getPriceListId());
        }
      }
    }
    return pinned;
  }

  /**
   * Pre každú noc práve jeden cenník: pripnutý, inak aktívny cenník platný pre dátum noci. Súvislé
   * noci s rovnakým cenníkom sa zlúčia do jedného okna platnosti.
   */
  static List<PriceData.PriceList> effectiveLists(
      CardRow card, List<PriceData.PriceList> loaded, Map<LocalDate, Long> pinned) {
    Map<Long, PriceData.PriceList> byId = new LinkedHashMap<>();
    loaded.forEach(l -> byId.put(l.id(), l));
    List<PriceData.PriceList> result = new ArrayList<>();
    Long runList = null;
    LocalDate runFrom = null;
    LocalDate previous = null;
    for (LocalDate night = card.arrivalDate();
        night.isBefore(card.departureDate());
        night = night.plusDays(1)) {
      Long id = pinned.get(night);
      if (id == null) {
        id = activeFor(loaded, night);
      }
      if (runList != null && !runList.equals(id)) {
        result.add(window(byId.get(runList), runFrom, previous.plusDays(1)));
        runList = null;
      }
      if (id != null && runList == null) {
        runList = id;
        runFrom = night;
      }
      previous = night;
    }
    if (runList != null) {
      result.add(window(byId.get(runList), runFrom, previous.plusDays(1)));
    }
    return result;
  }

  private static Long activeFor(List<PriceData.PriceList> loaded, LocalDate night) {
    return loaded.stream()
        .filter(l -> !night.isBefore(l.validFrom()) && (l.validTo() == null || night.isBefore(l.validTo())))
        .max(java.util.Comparator.comparing(PriceData.PriceList::validFrom))
        .map(PriceData.PriceList::id)
        .orElse(null);
  }

  private static PriceData.PriceList window(PriceData.PriceList l, LocalDate from, LocalDate to) {
    return new PriceData.PriceList(
        l.id(), from, to, l.seasons(), l.rates(), l.modifiers(), l.surcharges(), l.discounts());
  }

  // ---------------------------------------------------------------- uloženie riadkov

  /**
   * Nezmenené riadky ostanú nedotknuté; zmenené sa nahradia a nepotrebné zmažú, takže audit
   * zaznamená len skutočné zmeny.
   */
  private void persistLines(
      ReservationPrice price, List<ReservationPriceLine> existing, List<PriceResult.Line> fresh) {
    Map<String, List<ReservationPriceLine>> old = new HashMap<>();
    for (ReservationPriceLine l : existing) {
      old.computeIfAbsent(signature(l), k -> new ArrayList<>()).add(l);
    }
    List<ReservationPriceLine> toInsert = new ArrayList<>();
    for (PriceResult.Line l : fresh) {
      ReservationPriceLine entity = toEntity(price.getId(), l);
      List<ReservationPriceLine> same = old.get(signature(entity));
      if (same != null && !same.isEmpty()) {
        same.remove(0);
      } else {
        toInsert.add(entity);
      }
    }
    List<ReservationPriceLine> toDelete =
        old.values().stream().flatMap(List::stream).toList();
    lines.deleteAll(toDelete);
    lines.saveAll(toInsert);
    lines.flush();
  }

  private static ReservationPriceLine toEntity(long priceId, PriceResult.Line l) {
    return new ReservationPriceLine(
        priceId,
        l.kind().name(),
        l.stayId(),
        l.guestId(),
        l.dateFrom(),
        l.dateTo(),
        l.nights(),
        l.unitAmount(),
        l.amount(),
        l.payerId(),
        l.priceListId(),
        l.provisional(),
        l.packageId(),
        l.allocations().isEmpty() ? null : l.allocations().get(0).vatRate(),
        l.source());
  }

  private static String signature(ReservationPriceLine l) {
    return String.join(
        "|",
        l.getKind(),
        String.valueOf(l.getStayId()),
        String.valueOf(l.getReservationGuestId()),
        String.valueOf(l.getDateFrom()),
        String.valueOf(l.getDateTo()),
        String.valueOf(l.getNights()),
        norm(l.getUnitAmount()),
        norm(l.getAmount()),
        String.valueOf(l.getPayerId()),
        String.valueOf(l.getPriceListId()),
        String.valueOf(l.isProvisional()),
        String.valueOf(l.getPackageId()),
        norm(l.getVatRate()),
        String.valueOf(l.getSource()));
  }

  private static String norm(BigDecimal v) {
    return v == null ? "null" : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  // ---------------------------------------------------------------- zámok a zaúčtovanie

  private void close(CardRow card, ReservationPrice price) {
    price.lock(Instant.now(), currentUserId().orElse(null));
    prices.saveAndFlush(price);
    post(card, price);
  }

  private static Optional<Long> currentUserId() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
      return Optional.of(user.id());
    }
    return Optional.empty();
  }

  /**
   * Zaúčtuje tržbu po dňoch z riadkov kalkulácie. Platí klient ({@code payer_id} NULL na riadku)
   * sa účtuje na platiteľa karty. Zrušená karta nemá riadky, takže jej tržba je 0 €.
   */
  private void post(CardRow card, ReservationPrice price) {
    Instant postedAt = Instant.now();
    List<ReservationPriceDay> rows = new ArrayList<>();
    for (ReservationPriceLine line : lines.findByReservationPriceIdOrderById(price.getId())) {
      rows.addAll(PriceDays.of(price.getId(), line, card.payerId(), postedAt));
    }
    days.saveAll(rows);
    days.flush();
  }
}
