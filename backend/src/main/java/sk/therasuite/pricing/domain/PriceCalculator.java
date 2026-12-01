package sk.therasuite.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import sk.therasuite.pricing.domain.PriceData.AgeGroup;
import sk.therasuite.pricing.domain.PriceData.Discount;
import sk.therasuite.pricing.domain.PriceData.PackageDef;
import sk.therasuite.pricing.domain.PriceData.PackageItem;
import sk.therasuite.pricing.domain.PriceData.PackageKind;
import sk.therasuite.pricing.domain.PriceData.PriceList;
import sk.therasuite.pricing.domain.PriceData.Rate;
import sk.therasuite.pricing.domain.PriceData.RateUnit;
import sk.therasuite.pricing.domain.PriceData.Season;
import sk.therasuite.pricing.domain.PriceData.Surcharge;
import sk.therasuite.pricing.domain.PriceData.SurchargeType;
import sk.therasuite.pricing.domain.PriceRequest.BedType;
import sk.therasuite.pricing.domain.PriceRequest.Guest;
import sk.therasuite.pricing.domain.PriceRequest.PackageAssignment;
import sk.therasuite.pricing.domain.PriceRequest.Stay;
import sk.therasuite.pricing.domain.PriceResult.Allocation;
import sk.therasuite.pricing.domain.PriceResult.Line;
import sk.therasuite.pricing.domain.PriceResult.LineKind;
import sk.therasuite.pricing.domain.PriceResult.Warning;

/**
 * Čistá funkcia výpočtu ceny karty (docs/HLD-cenotvorba.md kap. 5 a 6): z karty, pobytov, balíkov,
 * krytia a cenníkových dát vráti riadky kalkulácie. Bez Springu, bez systémového času a bez
 * údajov iných kariet.
 *
 * <p>Dohody tam, kde HLD nechalo voľnosť: poradie osôb v izbe je dospelí pred deťmi, bežné lôžka
 * pred prístelkami, starší pred mladšími, potom ID hosťa; noci bez pobytu tvoria jednu spoločnú
 * „izbu“ s obsadenosťou podľa počtu hostí; položky balíka {@code PER_ROOM} sa rozpisujú ako za
 * osobu; zľava so sumou je suma na riadok.
 */
public final class PriceCalculator {

  static final String CHILD_GROUP = "CHILD";
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final long NO_ROOM = -1L;

  public PriceResult calculate(PriceRequest request, PriceData data) {
    return new Run(request, data).run();
  }

  static BigDecimal round(BigDecimal value) {
    return value.setScale(2, RoundingMode.HALF_UP);
  }

  /** Jedna ocenená noc hosťa (alebo karty), ešte pred zlúčením do riadka. */
  private record NightCharge(
      Long guestId,
      LocalDate night,
      LineKind kind,
      Long packageId,
      BigDecimal unit,
      Long payerId,
      long priceListId,
      Long stayId,
      boolean provisional,
      String source,
      BigDecimal vatRate) {}

  /** Hosť v konkrétnu noc v izbe: pobyt (alebo rezervovaná kategória), poradie a obsadenosť. */
  private record Person(
      Guest guest,
      LocalDate night,
      Stay stay,
      long categoryId,
      BedType bed,
      boolean adult,
      int order,
      int occupancy) {}

  private static final class Run {
    private final PriceRequest req;
    private final PriceData data;
    private final Map<Long, Set<String>> groups = new LinkedHashMap<>();
    private final Map<Long, Boolean> adults = new LinkedHashMap<>();
    private final Map<Long, Map<LocalDate, Person>> persons = new TreeMap<>();
    private final Map<Long, Map<LocalDate, BigDecimal>> nightPrice = new TreeMap<>();
    private final List<NightCharge> charges = new ArrayList<>();
    private final List<Line> directLines = new ArrayList<>();
    private final List<LocalDate> nights = new ArrayList<>();

    Run(PriceRequest req, PriceData data) {
      this.req = req;
      this.data = data;
    }

    PriceResult run() {
      for (LocalDate d = req.dateFrom(); d.isBefore(req.dateTo()); d = d.plusDays(1)) {
        nights.add(d);
      }
      List<Warning> warnings = new ArrayList<>();
      for (Guest g : req.guests()) {
        Integer age = ageOf(g);
        Set<String> codes = new HashSet<>();
        if (age != null) {
          for (AgeGroup ag : data.ageGroups()) {
            if (age >= ag.ageFrom() && (ag.ageTo() == null || age <= ag.ageTo())) {
              codes.add(ag.code());
            }
          }
        } else {
          warnings.add(new Warning("MISSING_AGE", g.id()));
        }
        groups.put(g.id(), codes);
        adults.put(g.id(), !codes.contains(CHILD_GROUP));
      }
      if (!req.guests().isEmpty() && adults.values().stream().noneMatch(a -> a)) {
        throw new PricingException(PricingError.NO_ADULT_GUEST, "karta nemá dospelého hosťa");
      }
      buildPersons();
      coverageWarnings(warnings);
      for (long guestId : persons.keySet()) {
        priceGuest(guestId);
      }
      priceAddons();
      List<Line> base = new ArrayList<>(merge(charges));
      base.addAll(directLines);
      base.sort(lineOrder());
      priceSurcharges(base);
      List<Line> all = new ArrayList<>(base);
      all.addAll(discounts(base));
      BigDecimal total = BigDecimal.ZERO;
      BigDecimal payer = BigDecimal.ZERO;
      for (Line l : all) {
        total = total.add(l.amount());
        if (l.payerId() != null) {
          payer = payer.add(l.amount());
        }
      }
      return new PriceResult(all, warnings, total, total.subtract(payer), payer);
    }

    private Integer ageOf(Guest g) {
      if (g.birthDate() == null) {
        return null;
      }
      return Math.max(0, Period.between(g.birthDate(), req.dateFrom()).getYears());
    }

    // ---------------------------------------------------------------- osoby v izbách

    private void buildPersons() {
      for (LocalDate night : nights) {
        Map<Long, List<Person>> rooms = new LinkedHashMap<>();
        for (Guest g : req.guests()) {
          Stay stay =
              req.stays().stream()
                  .filter(s -> s.guestId() == g.id() && covers(s.dateFrom(), s.dateTo(), night))
                  .findFirst()
                  .orElse(null);
          if (stay == null && !req.includeProvisional()) {
            continue;
          }
          long room = stay == null ? NO_ROOM : stay.roomId();
          long category = stay == null ? req.bookedCategoryId() : stay.priceCategoryId();
          BedType bed = stay == null ? BedType.REGULAR : stay.bedType();
          rooms
              .computeIfAbsent(room, k -> new ArrayList<>())
              .add(new Person(g, night, stay, category, bed, adults.get(g.id()), 0, 0));
        }
        for (List<Person> room : rooms.values()) {
          room.sort(
              Comparator.comparing((Person p) -> !p.adult())
                  .thenComparing(p -> p.bed() == BedType.EXTRA)
                  .thenComparing(
                      p -> p.guest().birthDate(), Comparator.nullsLast(Comparator.naturalOrder()))
                  .thenComparingLong(p -> p.guest().id()));
          if (!room.get(0).adult()) {
            throw new PricingException(
                PricingError.NO_ADULT_GUEST, "izba nemá dospelého hosťa v noci " + night);
          }
          for (int i = 0; i < room.size(); i++) {
            Person p = room.get(i);
            persons
                .computeIfAbsent(p.guest().id(), k -> new TreeMap<>())
                .put(
                    night,
                    new Person(
                        p.guest(), night, p.stay(), p.categoryId(), p.bed(), p.adult(), i + 1,
                        room.size()));
          }
        }
      }
    }

    /** Hosť s krytím má noci mimo schváleného obdobia: upozornenie, od kedy platí klient. */
    private void coverageWarnings(List<Warning> warnings) {
      for (var guest : persons.entrySet()) {
        long guestId = guest.getKey();
        if (req.coverages().stream().noneMatch(c -> c.guestId() == guestId)) {
          continue;
        }
        guest.getValue().keySet().stream()
            .filter(night -> !isCovered(guestId, night))
            .findFirst()
            .ifPresent(night -> warnings.add(new Warning("COVERAGE_ENDED", guestId, night)));
      }
    }

    private static boolean covers(LocalDate from, LocalDate to, LocalDate night) {
      return !night.isBefore(from) && night.isBefore(to);
    }

    // ---------------------------------------------------------------- cenník a sadzby

    private PriceList priceListFor(LocalDate night) {
      return data.priceLists().stream()
          .filter(pl -> pl.covers(night))
          .max(Comparator.comparing(PriceList::validFrom))
          .orElseThrow(
              () ->
                  new PricingException(
                      PricingError.NO_PRICE_LIST, "pre noc " + night + " nie je platný cenník"));
    }

    private Season seasonFor(PriceList pl, LocalDate night, long categoryId) {
      return pl.seasons().stream()
          .filter(s -> covers(s.dateFrom(), s.dateTo(), night))
          .max(Comparator.comparingInt(Season::priority).thenComparing(Season::dateFrom))
          .orElseThrow(
              () ->
                  noRate("kategória " + categoryId + ", noc " + night + ": chýba sezóna"));
    }

    private static PricingException noRate(String what) {
      return new PricingException(PricingError.NO_RATE, what);
    }

    private Rate findRate(
        PriceList pl, Season season, long categoryId, Long packageId, RateUnit unit, int occ) {
      List<Rate> candidates =
          pl.rates().stream()
              .filter(
                  r ->
                      r.seasonId() == season.id()
                          && r.roomCategoryId() == categoryId
                          && Objects.equals(r.packageId(), packageId)
                          && r.unit() == unit)
              .toList();
      return candidates.stream()
          .filter(r -> r.occupancy() != null && r.occupancy() <= occ)
          .max(Comparator.comparingInt(Rate::occupancy))
          .orElseGet(
              () -> candidates.stream().filter(r -> r.occupancy() == null).findFirst().orElse(null));
    }

    private Rate requireRate(
        PriceList pl, Season season, long categoryId, Long packageId, int occ, LocalDate night) {
      Rate r = findRate(pl, season, categoryId, packageId, RateUnit.PER_NIGHT, occ);
      if (r == null) {
        throw noRate(
            "kategória " + categoryId + ", sezóna " + season.code() + ", noc " + night
                + (packageId == null ? "" : ", balík " + packageId));
      }
      return r;
    }

    /** Cena osoby za noc: základ (prístelka má vlastný) upravený najkonkrétnejšou úpravou. */
    private BigDecimal personUnit(PriceList pl, Rate rate, Person p) {
      BigDecimal base =
          p.bed() == BedType.EXTRA && rate.extraBedAmount() != null
              ? rate.extraBedAmount()
              : rate.amount();
      PriceData.Modifier best = null;
      int bestSpecificity = -1;
      Set<String> g = groups.get(p.guest().id());
      for (PriceData.Modifier m : pl.modifiers()) {
        boolean matches =
            (m.roomCategoryId() == null || m.roomCategoryId() == p.categoryId())
                && (m.personOrder() == null || m.personOrder() == p.order())
                && (m.ageGroupCode() == null || g.contains(m.ageGroupCode()))
                && (m.bedType() == null || m.bedType() == p.bed());
        if (!matches) {
          continue;
        }
        int spec =
            (m.roomCategoryId() == null ? 0 : 1)
                + (m.personOrder() == null ? 0 : 1)
                + (m.ageGroupCode() == null ? 0 : 1)
                + (m.bedType() == null ? 0 : 1);
        if (spec > bestSpecificity || (spec == bestSpecificity && m.priority() > best.priority())) {
          best = m;
          bestSpecificity = spec;
        }
      }
      if (best == null) {
        return base;
      }
      BigDecimal result =
          switch (best.kind()) {
            case FIXED_PRICE -> best.value();
            case PERCENT ->
                base.multiply(HUNDRED.add(best.value())).divide(HUNDRED, 6, RoundingMode.HALF_UP);
            case AMOUNT -> base.add(best.value());
          };
      return result.max(BigDecimal.ZERO);
    }

    // ---------------------------------------------------------------- ocenenie hosťa

    private PackageAssignment mainAssignment(long guestId, LocalDate night) {
      PackageAssignment found = null;
      for (PackageAssignment a : req.packages()) {
        PackageDef pkg = pkg(a.packageId());
        if (pkg.kind() == PackageKind.ADDON || !covers(a.dateFrom(), a.dateTo(), night)) {
          continue;
        }
        if (a.guestId() != null && a.guestId() == guestId) {
          return a;
        }
        if (a.guestId() == null && found == null) {
          found = a;
        }
      }
      return found;
    }

    private PackageDef pkg(long id) {
      return data.packages().stream()
          .filter(p -> p.id() == id)
          .findFirst()
          .orElseThrow(() -> new IllegalArgumentException("neznámy balík " + id));
    }

    private boolean isCovered(long guestId, LocalDate night) {
      return req.coverages().stream()
          .anyMatch(c -> c.guestId() == guestId && covers(c.dateFrom(), c.dateTo(), night));
    }

    /** Stav balíka s cenou za pobyt: noci hosťa, ktoré spotrebuje. */
    private static final class FixedStay {
      final Rate rate;
      final PackageDef pkg;
      final List<Person> nights = new ArrayList<>();
      final PriceList priceList;

      FixedStay(Rate rate, PackageDef pkg, PriceList priceList) {
        this.rate = rate;
        this.pkg = pkg;
        this.priceList = priceList;
      }
    }

    private void priceGuest(long guestId) {
      Map<PackageAssignment, FixedStay> fixed = new LinkedHashMap<>();
      Map<PackageAssignment, Integer> nightlyCount = new LinkedHashMap<>();
      for (Person p : persons.get(guestId).values()) {
        LocalDate night = p.night();
        PriceList pl = priceListFor(night);
        Season season = seasonFor(pl, night, p.categoryId());
        PackageAssignment a = mainAssignment(guestId, night);
        PackageDef main = a == null ? null : pkg(a.packageId());
        Long stayId = p.stay() == null ? null : p.stay().id();
        boolean provisional = p.stay() == null;

        if (main != null && main.kind() == PackageKind.COVERED && isCovered(guestId, night)) {
          addCovered(p, pl, main, stayId, provisional);
          continue;
        }
        if (main != null && main.kind() == PackageKind.STANDARD) {
          FixedStay fs = fixed.get(a);
          if (fs == null && !fixed.containsKey(a)) {
            Rate stayRate =
                findRate(pl, season, p.categoryId(), main.id(), RateUnit.PER_STAY, p.occupancy());
            fs = stayRate == null ? null : new FixedStay(stayRate, main, pl);
            fixed.put(a, fs);
          }
          if (fs != null) {
            if (fs.nights.size() < fs.rate.nights()) {
              fs.nights.add(p);
              continue;
            }
            // noci navyše: bežná nočná sadzba podľa aktuálneho cenníka
            addPlain(p, pl, season, stayId, provisional);
            continue;
          }
          nightlyCount.merge(a, 1, Integer::sum);
          Rate rate = requireRate(pl, season, p.categoryId(), main.id(), p.occupancy(), night);
          BigDecimal unit = personUnit(pl, rate, p);
          record(guestId, night, p, LineKind.PACKAGE, main.id(), unit, null, pl, stayId,
              provisional, "rate:" + rate.id(), null);
          continue;
        }
        addPlain(p, pl, season, stayId, provisional);
      }
      checkMinNights(nightlyCount);
      fixed.forEach((a, fs) -> {
        if (fs != null) {
          addFixedStay(guestId, fs);
        }
      });
    }

    private void checkMinNights(Map<PackageAssignment, Integer> nightlyCount) {
      if (req.packageShorteningAllowed()) {
        return;
      }
      nightlyCount.forEach((a, count) -> {
        Integer min = pkg(a.packageId()).minNights();
        if (min != null && count < min) {
          throw tooShort(a.packageId(), count, min);
        }
      });
    }

    private static PricingException tooShort(long packageId, int nights, int required) {
      return new PricingException(
          PricingError.PACKAGE_TOO_SHORT,
          "balík " + packageId + " vyžaduje " + required + " nocí, pobyt má " + nights);
    }

    private void addPlain(
        Person p, PriceList pl, Season season, Long stayId, boolean provisional) {
      Rate rate = requireRate(pl, season, p.categoryId(), null, p.occupancy(), p.night());
      BigDecimal unit = personUnit(pl, rate, p);
      record(p.guest().id(), p.night(), p, LineKind.ACCOMMODATION, null, unit, null, pl, stayId,
          provisional, "rate:" + rate.id(), rate.vatRate());
    }

    private void addCovered(
        Person p, PriceList pl, PackageDef main, Long stayId, boolean provisional) {
      PriceRequest.GuestCoverage cov =
          req.coverages().stream()
              .filter(c -> c.guestId() == p.guest().id() && covers(c.dateFrom(), c.dateTo(), p.night()))
              .findFirst()
              .orElseThrow();
      long category =
          p.stay() != null && p.stay().surchargeCategoryId() != null
              ? p.stay().surchargeCategoryId()
              : p.categoryId();
      PriceData.PayerCoverage pc =
          data.payerCoverages().stream()
              .filter(
                  c ->
                      c.payerId() == cov.payerId()
                          && c.packageId() == main.id()
                          && c.roomCategoryId() == category
                          && !p.night().isBefore(c.validFrom())
                          && (c.validTo() == null || p.night().isBefore(c.validTo())))
              .findFirst()
              .orElseThrow(
                  () ->
                      noRate(
                          "úhrada platiteľa " + cov.payerId() + ", balík " + main.id()
                              + ", kategória " + category + ", noc " + p.night()));
      record(p.guest().id(), p.night(), p, LineKind.COVERAGE, main.id(), pc.amountPerNight(),
          cov.payerId(), pl, stayId, provisional, "coverage:" + main.code(), null);
    }

    private void record(
        long guestId,
        LocalDate night,
        Person p,
        LineKind kind,
        Long packageId,
        BigDecimal unit,
        Long payerId,
        PriceList pl,
        Long stayId,
        boolean provisional,
        String source,
        BigDecimal vat) {
      charges.add(
          new NightCharge(
              guestId, night, kind, packageId, unit, payerId, pl.id(), stayId, provisional,
              source, vat));
      nightPrice.computeIfAbsent(guestId, k -> new TreeMap<>()).put(night, unit);
    }

    private void addFixedStay(long guestId, FixedStay fs) {
      int n = fs.nights.size();
      int required = fs.rate.nights();
      Integer min = fs.pkg.minNights();
      if (!req.packageShorteningAllowed()
          && (n < required || (min != null && n < min))) {
        throw tooShort(fs.pkg.id(), n, Math.max(required, min == null ? 0 : min));
      }
      Person first = fs.nights.get(0);
      Person last = fs.nights.get(n - 1);
      BigDecimal amount = round(fs.rate.amount());
      directLines.add(
          new Line(
              LineKind.PACKAGE, guestId, first.stay() == null ? null : first.stay().id(),
              first.night(), last.night().plusDays(1), n, amount, amount, null, fs.priceList.id(),
              fs.pkg.id(), first.stay() == null, true, "rate:" + fs.rate.id(),
              allocate(fs.pkg, null, amount, n)));
      BigDecimal perNight = amount.divide(BigDecimal.valueOf(n), 6, RoundingMode.HALF_UP);
      for (Person p : fs.nights) {
        nightPrice.computeIfAbsent(guestId, k -> new TreeMap<>()).put(p.night(), perNight);
      }
    }

    // ---------------------------------------------------------------- doplnkové balíky

    private void priceAddons() {
      for (PackageAssignment a : req.packages()) {
        PackageDef addon = pkg(a.packageId());
        if (addon.kind() != PackageKind.ADDON) {
          continue;
        }
        for (LocalDate night : nights) {
          if (!covers(a.dateFrom(), a.dateTo(), night)) {
            continue;
          }
          Person p;
          if (a.guestId() != null) {
            p = persons.getOrDefault(a.guestId(), Map.of()).get(night);
          } else {
            p =
                persons.values().stream()
                    .map(m -> m.get(night))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
          }
          if (p == null) {
            continue;
          }
          PriceList pl = priceListFor(night);
          Season season = seasonFor(pl, night, p.categoryId());
          Rate rate = requireRate(pl, season, p.categoryId(), addon.id(), 1, night);
          Long stayId = a.guestId() == null || p.stay() == null ? null : p.stay().id();
          charges.add(
              new NightCharge(
                  a.guestId(), night, LineKind.ADDON, addon.id(), rate.amount(), null, pl.id(),
                  stayId, p.stay() == null, "rate:" + rate.id(), null));
        }
      }
    }

    // ---------------------------------------------------------------- príplatky

    private Surcharge surcharge(PriceList pl, SurchargeType type) {
      return pl.surcharges().stream().filter(s -> s.type() == type).findFirst().orElse(null);
    }

    private BigDecimal surchargeUnit(Surcharge s, BigDecimal percentBase) {
      return s.amountKind() == PriceData.AmountKind.PERCENT
          ? percentBase.multiply(s.amount()).divide(HUNDRED, 6, RoundingMode.HALF_UP)
          : s.amount();
    }

    private void priceSurcharges(List<Line> base) {
      List<NightCharge> extra = new ArrayList<>();
      for (var guest : persons.entrySet()) {
        boolean stayChargeDone = false;
        for (Person p : guest.getValue().values()) {
          if (p.bed() != BedType.EXTRA) {
            continue;
          }
          PriceList pl = priceListFor(p.night());
          Surcharge s = surcharge(pl, SurchargeType.EXTRA_BED);
          if (s == null || (s.amountKind() == PriceData.AmountKind.PER_STAY && stayChargeDone)) {
            continue;
          }
          stayChargeDone = true;
          BigDecimal price =
              nightPrice.getOrDefault(guest.getKey(), Map.of()).getOrDefault(p.night(), BigDecimal.ZERO);
          extra.add(
              new NightCharge(
                  guest.getKey(), p.night(), LineKind.SURCHARGE, null, surchargeUnit(s, price),
                  null, pl.id(), p.stay() == null ? null : p.stay().id(), p.stay() == null,
                  "surcharge:" + s.code(), s.vatRate()));
        }
      }
      base.addAll(merge(extra));
      if (req.earlyCheckIn() && !nights.isEmpty()) {
        cardSurcharge(base, SurchargeType.EARLY_CHECK_IN, nights.get(0), req.dateFrom());
      }
      if (req.lateCheckOut() && !nights.isEmpty()) {
        cardSurcharge(
            base, SurchargeType.LATE_CHECK_OUT, nights.get(nights.size() - 1), req.dateTo());
      }
    }

    private void cardSurcharge(List<Line> base, SurchargeType type, LocalDate night, LocalDate day) {
      PriceList pl = priceListFor(night);
      Surcharge s = surcharge(pl, type);
      if (s == null) {
        throw noRate("príplatok " + type + " nie je v cenníku " + pl.id());
      }
      BigDecimal nightTotal =
          nightPrice.values().stream()
              .map(m -> m.getOrDefault(night, BigDecimal.ZERO))
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      BigDecimal amount = round(surchargeUnit(s, nightTotal));
      base.add(
          new Line(
              LineKind.SURCHARGE, null, null, day, day, 0, amount, amount, null, pl.id(), null,
              false, false, "surcharge:" + s.code(),
              List.of(allocation(PriceData.ServicePart.SERVICES, s.code(), amount, s.vatRate()))));
    }

    // ---------------------------------------------------------------- zľavy

    private List<Line> discounts(List<Line> base) {
      BigDecimal maxPct = data.maxDiscountPercent() == null ? HUNDRED : data.maxDiscountPercent();
      List<Line> result = new ArrayList<>();
      for (Line l : base) {
        if (l.payerId() != null
            || l.amount().signum() <= 0
            || !(l.kind() == LineKind.ACCOMMODATION
                || l.kind() == LineKind.PACKAGE
                || l.kind() == LineKind.ADDON)) {
          continue;
        }
        PriceList pl =
            data.priceLists().stream().filter(x -> x.id() == l.priceListId()).findFirst().orElseThrow();
        Discount best = null;
        BigDecimal bestValue = BigDecimal.ZERO;
        for (Discount d : pl.discounts()) {
          if (!applies(d, l)) {
            continue;
          }
          BigDecimal cap = round(l.amount().multiply(maxPct).divide(HUNDRED, 6, RoundingMode.HALF_UP));
          BigDecimal value =
              d.percent() != null
                  ? round(l.amount().multiply(d.percent()).divide(HUNDRED, 6, RoundingMode.HALF_UP))
                  : d.amount();
          value = value.min(cap).min(l.amount());
          int cmp = value.compareTo(bestValue);
          if (cmp > 0
              || (cmp == 0 && best != null && d.priority() > best.priority())) {
            best = d;
            bestValue = value;
          }
        }
        if (best == null || bestValue.signum() <= 0) {
          continue;
        }
        BigDecimal amount = bestValue.negate();
        result.add(
            new Line(
                LineKind.DISCOUNT, l.guestId(), l.stayId(), l.dateFrom(), l.dateTo(), 0, amount,
                amount, null, l.priceListId(), l.packageId(), l.provisional(), false,
                "discount:" + best.code(), scale(l.allocations(), l.amount(), amount)));
      }
      return result;
    }

    private boolean applies(Discount d, Line l) {
      boolean target =
          l.kind() == LineKind.ACCOMMODATION
              ? d.plainAccommodation()
              : d.packageIds().contains(l.packageId());
      if (!target || (l.fixedStayPrice() && !d.appliesToFixedStay())) {
        return false;
      }
      LocalDate day = req.pricingDate();
      if ((d.validFrom() != null && day.isBefore(d.validFrom()))
          || (d.validTo() != null && day.isAfter(d.validTo()))) {
        return false;
      }
      if (d.minNights() != null && nights.size() < d.minNights()) {
        return false;
      }
      if (d.minDaysBefore() != null
          && ChronoUnit.DAYS.between(req.bookingDate(), req.dateFrom()) < d.minDaysBefore()) {
        return false;
      }
      if (d.ageGroupCode() != null
          && (l.guestId() == null || !groups.get(l.guestId()).contains(d.ageGroupCode()))) {
        return false;
      }
      return d.promoCode() == null || d.promoCode().equalsIgnoreCase(req.promoCode());
    }

    // ---------------------------------------------------------------- zlučovanie a rozpis

    private static Comparator<Line> lineOrder() {
      return Comparator.comparing((Line l) -> l.guestId() == null ? Long.MAX_VALUE : l.guestId())
          .thenComparing(Line::dateFrom)
          .thenComparing(Line::kind);
    }

    private List<Line> merge(List<NightCharge> list) {
      List<NightCharge> sorted = new ArrayList<>(list);
      sorted.sort(
          Comparator.comparing((NightCharge c) -> c.guestId() == null ? Long.MAX_VALUE : c.guestId())
              .thenComparing(NightCharge::kind)
              .thenComparing(c -> c.packageId() == null ? 0L : c.packageId())
              .thenComparing(NightCharge::source)
              .thenComparing(NightCharge::night));
      List<Line> lines = new ArrayList<>();
      List<NightCharge> group = new ArrayList<>();
      for (NightCharge c : sorted) {
        if (!group.isEmpty() && !continues(group.get(group.size() - 1), c)) {
          lines.add(toLine(group));
          group.clear();
        }
        group.add(c);
      }
      if (!group.isEmpty()) {
        lines.add(toLine(group));
      }
      return lines;
    }

    private static boolean continues(NightCharge a, NightCharge b) {
      return Objects.equals(a.guestId(), b.guestId())
          && a.kind() == b.kind()
          && Objects.equals(a.packageId(), b.packageId())
          && Objects.equals(a.payerId(), b.payerId())
          && a.priceListId() == b.priceListId()
          && Objects.equals(a.stayId(), b.stayId())
          && a.provisional() == b.provisional()
          && a.source().equals(b.source())
          && a.unit().compareTo(b.unit()) == 0
          && a.night().plusDays(1).equals(b.night());
    }

    private Line toLine(List<NightCharge> group) {
      NightCharge first = group.get(0);
      int n = group.size();
      BigDecimal amount = round(first.unit().multiply(BigDecimal.valueOf(n)));
      List<Allocation> allocations;
      if (first.kind() == LineKind.SURCHARGE) {
        allocations =
            List.of(
                allocation(
                    PriceData.ServicePart.SERVICES,
                    first.source().substring("surcharge:".length()),
                    amount,
                    first.vatRate()));
      } else {
        PackageDef pkg = first.packageId() == null ? null : pkg(first.packageId());
        allocations = allocate(pkg, first.vatRate(), amount, n);
      }
      return new Line(
          first.kind(), first.guestId(), first.stayId(), first.night(),
          group.get(n - 1).night().plusDays(1), n, round(first.unit()), amount, first.payerId(),
          first.priceListId(), first.packageId(), first.provisional(), false, first.source(),
          allocations);
    }

    /**
     * Rozpis sumy riadka na služby balíka (čiastka × množstvo × frekvencia); zvyšok sa dorovná do
     * ubytovania, takže súčet sedí na cent. Bez balíka je všetko ubytovanie.
     */
    private List<Allocation> allocate(
        PackageDef pkg, BigDecimal plainVat, BigDecimal amount, int nights) {
      BigDecimal zero = BigDecimal.ZERO;
      if (pkg == null) {
        return List.of(
            allocation(PriceData.ServicePart.ACCOMMODATION, "ACCOMMODATION", amount,
                plainVat == null ? zero : plainVat));
      }
      List<Allocation> result = new ArrayList<>();
      BigDecimal sum = BigDecimal.ZERO;
      int accIndex = -1;
      for (PackageItem item : pkg.items()) {
        long multiplier =
            switch (item.frequency()) {
              case PER_NIGHT -> nights;
              case PER_STAY -> 1;
              case PER_WEEK -> (nights + 6) / 7;
            };
        BigDecimal gross =
            round(item.allocatedAmount().multiply(BigDecimal.valueOf(item.quantity() * multiplier)));
        sum = sum.add(gross);
        if (accIndex < 0 && item.part() == PriceData.ServicePart.ACCOMMODATION) {
          accIndex = result.size();
        }
        result.add(allocation(item.part(), item.serviceCode(), gross, item.vatRate()));
      }
      BigDecimal rest = amount.subtract(sum);
      if (rest.signum() < 0) {
        throw new PricingException(
            PricingError.INVALID_PACKAGE_BREAKDOWN,
            "služby balíka " + pkg.code() + " (" + sum + ") presahujú cenu " + amount);
      }
      if (accIndex >= 0) {
        Allocation a = result.get(accIndex);
        result.set(
            accIndex, allocation(a.part(), a.serviceCode(), a.gross().add(rest), a.vatRate()));
      } else if (rest.signum() > 0 || result.isEmpty()) {
        result.add(
            allocation(PriceData.ServicePart.ACCOMMODATION, "ACCOMMODATION", rest,
                pkg.accommodationVatRate()));
      }
      return result;
    }

    /** Pomerne rozpíše zľavu podľa rozpisu základu; zvyšok po zaokrúhlení ide do poslednej. */
    private List<Allocation> scale(List<Allocation> base, BigDecimal baseAmount, BigDecimal part) {
      List<Allocation> result = new ArrayList<>();
      BigDecimal used = BigDecimal.ZERO;
      for (int i = 0; i < base.size(); i++) {
        Allocation a = base.get(i);
        BigDecimal gross =
            i == base.size() - 1
                ? part.subtract(used)
                : round(a.gross().multiply(part).divide(baseAmount, 6, RoundingMode.HALF_UP));
        used = used.add(gross);
        result.add(allocation(a.part(), a.serviceCode(), gross, a.vatRate()));
      }
      return result;
    }

    private static Allocation allocation(
        PriceData.ServicePart part, String code, BigDecimal gross, BigDecimal vatRate) {
      BigDecimal net =
          gross.divide(BigDecimal.ONE.add(vatRate.divide(HUNDRED)), 2, RoundingMode.HALF_UP);
      return new Allocation(part, code, gross, vatRate, net, gross.subtract(net));
    }
  }
}
