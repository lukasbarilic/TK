package sk.therasuite.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import sk.therasuite.pricing.domain.PriceData.*;
import sk.therasuite.pricing.domain.PriceRequest.BedType;
import sk.therasuite.pricing.domain.PriceRequest.Guest;
import sk.therasuite.pricing.domain.PriceRequest.GuestCoverage;
import sk.therasuite.pricing.domain.PriceRequest.PackageAssignment;
import sk.therasuite.pricing.domain.PriceRequest.Stay;
import sk.therasuite.pricing.domain.PriceResult.Line;
import sk.therasuite.pricing.domain.PriceResult.LineKind;

/** Unit testy PriceCalculator vrátane príkladov z docs/HLD-cenotvorba.md (kap. 5 a 6). */
class PriceCalculatorTest {

  private static final long CAT = 1;
  private static final long PL = 1;
  private static final long INSURER = 100;
  private static final long COVERED_PKG = 10;
  private static final long WEEK_PKG = 11;
  private static final long EXCL_PKG = 12;
  private static final LocalDate ADULT = LocalDate.of(1980, 1, 1);
  private static final LocalDate KID = LocalDate.of(2018, 1, 1);

  private final PriceCalculator calc = new PriceCalculator();

  private static BigDecimal d(String v) {
    return new BigDecimal(v);
  }

  private static LocalDate day(int m, int d) {
    return LocalDate.of(2026, m, d);
  }

  // ------------------------------------------------------------------ pomocné zostavenie dát

  private static Season winter() {
    return new Season(1, "WINTER", day(12, 1), LocalDate.of(2027, 3, 1), 0);
  }

  private static Season xmas() {
    return new Season(2, "XMAS", day(12, 24), day(12, 27), 10);
  }

  private static Rate rate(long id, long season, Long pkg, Integer occ, String amount) {
    return new Rate(id, season, CAT, pkg, occ, d(amount), null, RateUnit.PER_NIGHT, null, d("10"));
  }

  private static PriceList list(
      List<Rate> rates, List<Modifier> mods, List<Surcharge> sur, List<Discount> disc) {
    return new PriceList(
        PL, day(1, 1), null, List.of(winter(), xmas()), rates, mods, sur, disc);
  }

  private static Discount lengthDiscount(String code, String pct, Set<Long> pkgs, boolean plain) {
    return new Discount(
        pct.hashCode(), code, d(pct), null, 7, null, null, null, null, null, 0, pkgs, plain, false);
  }

  private static PackageDef coveredPackage() {
    return new PackageDef(COVERED_PKG, "KUP_ZAKLAD", PackageKind.COVERED, null, d("10"), List.of());
  }

  private static PriceData data(PriceList pl, PackageDef... packages) {
    return new PriceData(
        List.of(pl),
        List.of(packages),
        List.of(new AgeGroup("CHILD", 0, 17), new AgeGroup("SENIOR", 71, null)),
        List.of(new PayerCoverage(INSURER, COVERED_PKG, CAT, day(1, 1), null, d("48.00"))),
        d("100"));
  }

  private static PriceRequest.Stay stay(long id, long guest, long room, BedType bed, int from, int to) {
    return new Stay(id, guest, room, CAT, null, bed, day(12, from), day(12, to));
  }

  private PriceRequest card(
      int from,
      int to,
      List<Guest> guests,
      List<Stay> stays,
      List<PackageAssignment> packages,
      List<GuestCoverage> coverages) {
    return new PriceRequest(
        day(12, from), day(12, to), CAT, day(12, 1), day(12, 1), guests, stays, packages,
        coverages, null, false, false, false, false);
  }

  private static List<Line> of(PriceResult r, LineKind kind) {
    return r.lines().stream().filter(l -> l.kind() == kind).toList();
  }

  private static BigDecimal sum(List<Line> lines) {
    return lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private static void assertInvariants(PriceResult r) {
    BigDecimal sum = r.lines().stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    assertThat(r.total()).isEqualByComparingTo(sum);
    assertThat(r.totalClient().add(r.totalPayer())).isEqualByComparingTo(r.total());
    for (Line l : r.lines()) {
      BigDecimal parts =
          l.allocations().stream()
              .map(PriceResult.Allocation::gross)
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      assertThat(parts).as("rozpis riadka %s", l.source()).isEqualByComparingTo(l.amount());
      l.allocations()
          .forEach(a -> assertThat(a.net().add(a.vat())).isEqualByComparingTo(a.gross()));
    }
  }

  // ------------------------------------------------------------------ príklady z HLD

  @Test
  void hldExample5_patientWithCompanion() {
    PriceList pl =
        list(
            List.of(rate(1, 1, null, null, "55.00"), rate(2, 2, null, null, "75.00")),
            List.of(),
            List.of(
                new Surcharge(1, "LATE", SurchargeType.LATE_CHECK_OUT, d("15.00"), AmountKind.PER_STAY, d("23"))),
            List.of(lengthDiscount("LEN5", "5", Set.of(), true)));
    PriceRequest req =
        new PriceRequest(
            day(12, 20), day(12, 27), CAT, day(12, 1), day(12, 1),
            List.of(new Guest(1, ADULT), new Guest(2, ADULT)),
            List.of(stay(1, 1, 5, BedType.REGULAR, 20, 27), stay(2, 2, 5, BedType.REGULAR, 20, 27)),
            List.of(new PackageAssignment(1L, COVERED_PKG, day(12, 20), day(12, 27))),
            List.of(new GuestCoverage(1, INSURER, day(12, 20), day(12, 27))),
            null, false, true, false, false);

    PriceResult r = calc.calculate(req, data(pl, coveredPackage()));

    Line coverage = of(r, LineKind.COVERAGE).get(0);
    assertThat(coverage.nights()).isEqualTo(7);
    assertThat(coverage.amount()).isEqualByComparingTo("336.00");
    assertThat(coverage.payerId()).isEqualTo(INSURER);
    List<Line> acc = of(r, LineKind.ACCOMMODATION);
    assertThat(acc).extracting(Line::nights).containsExactly(4, 3);
    assertThat(acc).extracting(Line::amount).usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .containsExactly(d("220.00"), d("225.00"));
    assertThat(of(r, LineKind.SURCHARGE).get(0).amount()).isEqualByComparingTo("15.00");
    assertThat(of(r, LineKind.DISCOUNT)).extracting(Line::amount)
        .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .containsExactly(d("-11.00"), d("-11.25"));
    assertThat(r.totalClient()).isEqualByComparingTo("437.75");
    assertThat(r.totalPayer()).isEqualByComparingTo("336.00");
    assertInvariants(r);
  }

  @Test
  void hldExample6_exclusiveUseAddonWithDiscount() {
    PackageDef excl =
        new PackageDef(EXCL_PKG, "EXKLUZIV", PackageKind.ADDON, null, d("10"), List.of());
    PriceList pl =
        list(
            List.of(rate(1, 1, EXCL_PKG, null, "30.00"), rate(2, 2, EXCL_PKG, null, "30.00")),
            List.of(), List.of(), List.of(lengthDiscount("LEN5", "5", Set.of(EXCL_PKG), false)));
    PriceRequest req =
        card(20, 27, List.of(new Guest(1, ADULT)),
            List.of(stay(1, 1, 5, BedType.REGULAR, 20, 27)),
            List.of(
                new PackageAssignment(1L, COVERED_PKG, day(12, 20), day(12, 27)),
                new PackageAssignment(null, EXCL_PKG, day(12, 20), day(12, 27))),
            List.of(new GuestCoverage(1, INSURER, day(12, 20), day(12, 27))));

    PriceResult r = calc.calculate(req, data(pl, coveredPackage(), excl));

    assertThat(r.totalPayer()).isEqualByComparingTo("336.00");
    assertThat(sum(of(r, LineKind.ADDON))).isEqualByComparingTo("210.00");
    assertThat(sum(of(r, LineKind.DISCOUNT))).isEqualByComparingTo("-10.50");
    assertThat(r.totalClient()).isEqualByComparingTo("199.50");
    assertInvariants(r);
  }

  private PackageDef weekPackage() {
    return new PackageDef(
        WEEK_PKG, "TYZDEN", PackageKind.STANDARD, 7, d("10"),
        List.of(
            new PackageItem("STRAVA", ServicePart.FOOD, d("18.00"), d("5"), Frequency.PER_NIGHT, 1),
            new PackageItem("PROCEDURY", ServicePart.SERVICES, d("10.00"), d("23"), Frequency.PER_NIGHT, 2),
            new PackageItem("UVITANIE", ServicePart.SERVICES, d("5.55"), d("23"), Frequency.PER_STAY, 1)));
  }

  private PriceList weekList() {
    Rate perStay =
        new Rate(3, 1, CAT, WEEK_PKG, null, d("690.00"), null, RateUnit.PER_STAY, 7, d("10"));
    return list(List.of(rate(1, 1, null, null, "95.00"), perStay), List.of(), List.of(), List.of());
  }

  private PriceRequest weekCard(int to, boolean shortened) {
    return new PriceRequest(
        day(12, 1), day(12, to), CAT, day(12, 1), day(12, 1),
        List.of(new Guest(1, ADULT), new Guest(2, ADULT)),
        List.of(
            new Stay(1, 1, 5, CAT, null, BedType.REGULAR, day(12, 1), day(12, to)),
            new Stay(2, 2, 5, CAT, null, BedType.REGULAR, day(12, 1), day(12, to))),
        List.of(new PackageAssignment(null, WEEK_PKG, day(12, 1), day(12, 31))),
        List.of(), null, false, false, false, shortened);
  }

  @Test
  void hldPerStay_extraNightsAtCurrentRate() {
    PriceResult r = calc.calculate(weekCard(10, false), data(weekList(), weekPackage()));

    assertThat(r.total()).isEqualByComparingTo("1760.00");
    List<Line> pkg = of(r, LineKind.PACKAGE);
    assertThat(pkg).hasSize(2).allMatch(l -> l.fixedStayPrice() && l.nights() == 7);
    assertThat(pkg.get(0).allocations()).extracting(PriceResult.Allocation::serviceCode)
        .containsExactly("STRAVA", "PROCEDURY", "UVITANIE", "ACCOMMODATION");
    assertThat(pkg.get(0).allocations().get(0).gross()).isEqualByComparingTo("126.00");
    assertThat(pkg.get(0).allocations().get(1).gross()).isEqualByComparingTo("140.00");
    assertThat(pkg.get(0).allocations().get(3).gross()).isEqualByComparingTo("418.45");
    assertThat(of(r, LineKind.ACCOMMODATION)).hasSize(2).allMatch(l -> l.nights() == 2);
    assertInvariants(r);
  }

  @Test
  void hldPerStay_shortenedStayForfeitsPrice() {
    PriceResult r = calc.calculate(weekCard(6, true), data(weekList(), weekPackage()));

    assertThat(r.total()).isEqualByComparingTo("1380.00");
    assertThat(of(r, LineKind.PACKAGE)).allMatch(l -> l.nights() == 5);
    assertInvariants(r);
  }

  @Test
  void packageTooShortOnNewCard() {
    assertThatThrownBy(() -> calc.calculate(weekCard(6, false), data(weekList(), weekPackage())))
        .isInstanceOfSatisfying(
            PricingException.class, e -> assertThat(e.code()).isEqualTo(PricingError.PACKAGE_TOO_SHORT));
  }

  // ------------------------------------------------------------------ sezóny, sadzby, chyby

  @Test
  void seasonPriorityWinsOnOverlap() {
    PriceList pl = list(List.of(rate(1, 1, null, null, "55.00"), rate(2, 2, null, null, "75.00")),
        List.of(), List.of(), List.of());
    PriceResult r =
        calc.calculate(
            card(23, 25, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 23, 25)),
                List.of(), List.of()),
            data(pl));
    assertThat(of(r, LineKind.ACCOMMODATION)).extracting(Line::amount)
        .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .containsExactly(d("55.00"), d("75.00"));
  }

  @Test
  void missingRateAndPriceList() {
    PriceRequest req =
        card(20, 22, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 20, 22)),
            List.of(), List.of());
    assertThatThrownBy(() -> calc.calculate(req, data(list(List.of(), List.of(), List.of(), List.of()))))
        .isInstanceOfSatisfying(PricingException.class, e -> assertThat(e.code()).isEqualTo(PricingError.NO_RATE));
    PriceData none = new PriceData(List.of(), List.of(), List.of(), List.of(), null);
    assertThatThrownBy(() -> calc.calculate(req, none))
        .isInstanceOfSatisfying(
            PricingException.class, e -> assertThat(e.code()).isEqualTo(PricingError.NO_PRICE_LIST));
  }

  @Test
  void noAdultGuest() {
    PriceList pl = list(List.of(rate(1, 1, null, null, "55.00")), List.of(), List.of(), List.of());
    PriceRequest req =
        card(20, 22, List.of(new Guest(1, KID)), List.of(stay(1, 1, 5, BedType.REGULAR, 20, 22)),
            List.of(), List.of());
    assertThatThrownBy(() -> calc.calculate(req, data(pl)))
        .isInstanceOfSatisfying(
            PricingException.class, e -> assertThat(e.code()).isEqualTo(PricingError.NO_ADULT_GUEST));
  }

  // ------------------------------------------------------------------ obsadenosť, osoby, vek

  @Test
  void occupancyCountsOnlyGuestsOfSameCard() {
    PriceList pl =
        list(List.of(rate(1, 1, null, 1, "80.00"), rate(2, 1, null, 2, "60.00")), List.of(), List.of(), List.of());
    PriceRequest together =
        card(1, 3, List.of(new Guest(1, ADULT), new Guest(2, ADULT)),
            List.of(stay(1, 1, 5, BedType.REGULAR, 1, 3), stay(2, 2, 5, BedType.REGULAR, 1, 3)),
            List.of(), List.of());
    assertThat(calc.calculate(together, data(pl)).total()).isEqualByComparingTo("240.00");

    // karta A a karta B v jednej izbe: každá cena je počítaná samostatne, sadzba pre 1 osobu
    PriceRequest a = card(1, 3, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 3)), List.of(), List.of());
    PriceRequest b = card(1, 3, List.of(new Guest(2, ADULT)), List.of(stay(2, 2, 5, BedType.REGULAR, 1, 3)), List.of(), List.of());
    PriceResult ra = calc.calculate(a, data(pl));
    assertThat(ra.total()).isEqualByComparingTo("160.00");
    assertThat(calc.calculate(b, data(pl)).total()).isEqualByComparingTo("160.00");
    assertThat(calc.calculate(a, data(pl))).isEqualTo(ra);
  }

  @Test
  void thirdPersonChildAndExtraBedModifiers() {
    List<Modifier> mods =
        List.of(
            new Modifier(1, null, 3, null, null, ModifierKind.PERCENT, d("-30"), 0),
            new Modifier(2, null, null, "CHILD", BedType.EXTRA, ModifierKind.FIXED_PRICE, d("20.00"), 0),
            new Modifier(3, null, null, "CHILD", null, ModifierKind.PERCENT, d("-50"), 0));
    Rate r1 = new Rate(1, 1, CAT, null, null, d("100.00"), d("40.00"), RateUnit.PER_NIGHT, null, d("10"));
    PriceList pl = list(List.of(r1), mods, List.of(), List.of());
    PriceRequest req =
        card(1, 2,
            List.of(new Guest(1, ADULT), new Guest(2, LocalDate.of(1985, 1, 1)), new Guest(3, ADULT.plusYears(1)),
                new Guest(4, KID)),
            List.of(
                stay(1, 1, 5, BedType.REGULAR, 1, 2), stay(2, 2, 5, BedType.REGULAR, 1, 2),
                stay(3, 3, 5, BedType.REGULAR, 1, 2), stay(4, 4, 5, BedType.EXTRA, 1, 2)),
            List.of(), List.of());

    PriceResult r = calc.calculate(req, data(pl));

    // poradie: 1 (1980), 3 (1981), 2 (1985); tretia osoba (č. 2) −30 %; dieťa na prístelke pevne 20
    assertThat(of(r, LineKind.ACCOMMODATION)).extracting(Line::guestId, l -> l.amount().toPlainString())
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(1L, "100.00"),
            org.assertj.core.groups.Tuple.tuple(2L, "70.00"),
            org.assertj.core.groups.Tuple.tuple(3L, "100.00"),
            org.assertj.core.groups.Tuple.tuple(4L, "20.00"));
    assertInvariants(r);
  }

  @Test
  void missingBirthDateIsAdultWithWarning() {
    PriceList pl = list(List.of(rate(1, 1, null, null, "55.00")), List.of(), List.of(), List.of());
    PriceResult r =
        calc.calculate(
            card(1, 2, List.of(new Guest(1, null)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 2)),
                List.of(), List.of()),
            data(pl));
    assertThat(r.warnings()).containsExactly(new PriceResult.Warning("MISSING_AGE", 1L));
    assertThat(r.total()).isEqualByComparingTo("55.00");
  }

  @Test
  void extraBedUsesExtraRateAndSurcharge() {
    Rate r1 = new Rate(1, 1, CAT, null, null, d("100.00"), d("40.00"), RateUnit.PER_NIGHT, null, d("10"));
    PriceList pl =
        list(List.of(r1), List.of(),
            List.of(new Surcharge(1, "PRISTELKA", SurchargeType.EXTRA_BED, d("5.00"), AmountKind.PER_NIGHT, d("10"))),
            List.of());
    PriceResult r =
        calc.calculate(
            card(1, 3, List.of(new Guest(1, ADULT), new Guest(2, ADULT)),
                List.of(stay(1, 1, 5, BedType.REGULAR, 1, 3), stay(2, 2, 5, BedType.EXTRA, 1, 3)),
                List.of(), List.of()),
            data(pl));
    assertThat(r.total()).isEqualByComparingTo("290.00");
    assertThat(of(r, LineKind.SURCHARGE).get(0).amount()).isEqualByComparingTo("10.00");
    assertInvariants(r);
  }

  @Test
  void provisionalNightsPricedFromBookedCategory() {
    PriceList pl = list(List.of(rate(1, 1, null, null, "55.00")), List.of(), List.of(), List.of());
    PriceRequest req =
        new PriceRequest(day(12, 1), day(12, 4), CAT, day(12, 1), day(12, 1),
            List.of(new Guest(1, ADULT)), List.of(), List.of(), List.of(), null, false, false, true, false);
    PriceResult r = calc.calculate(req, data(pl));
    assertThat(r.lines()).singleElement().satisfies(l -> {
      assertThat(l.provisional()).isTrue();
      assertThat(l.amount()).isEqualByComparingTo("165.00");
    });
    PriceRequest closed =
        new PriceRequest(day(12, 1), day(12, 4), CAT, day(12, 1), day(12, 1),
            List.of(new Guest(1, ADULT)), List.of(), List.of(), List.of(), null, false, false, false, false);
    assertThat(calc.calculate(closed, data(pl)).lines()).isEmpty();
  }

  // ------------------------------------------------------------------ zľavy a zaokrúhlenie

  @Test
  void discountsAreIndependentOneBestPerLineAndNotOnPayerLines() {
    PriceList pl =
        list(List.of(rate(1, 1, null, null, "55.00")), List.of(), List.of(),
            List.of(
                lengthDiscount("A5", "5", Set.of(), true),
                lengthDiscount("B10", "10", Set.of(), true),
                lengthDiscount("OTHER", "50", Set.of(WEEK_PKG), false)));
    PriceResult r =
        calc.calculate(
            card(1, 8, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 8)),
                List.of(), List.of()),
            data(pl));
    assertThat(of(r, LineKind.DISCOUNT)).singleElement().satisfies(l -> {
      assertThat(l.amount()).isEqualByComparingTo("-38.50");
      assertThat(l.source()).isEqualTo("discount:B10");
    });
    assertThat(r.total()).isEqualByComparingTo("346.50");
  }

  @Test
  void discountLimitedByMaxPercentAndPromoCode() {
    Discount promo =
        new Discount(1, "PROMO", d("50"), null, null, null, null, "LETO", null, null, 0, Set.of(), true, false);
    PriceList pl = list(List.of(rate(1, 1, null, null, "100.00")), List.of(), List.of(), List.of(promo));
    PriceData capped =
        new PriceData(List.of(pl), List.of(), List.of(), List.of(), d("20"));
    PriceRequest noCode =
        card(1, 2, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 2)), List.of(), List.of());
    assertThat(calc.calculate(noCode, capped).total()).isEqualByComparingTo("100.00");
    PriceRequest withCode =
        new PriceRequest(day(12, 1), day(12, 2), CAT, day(12, 1), day(12, 1),
            noCode.guests(), noCode.stays(), List.of(), List.of(), "leto", false, false, false, false);
    assertThat(calc.calculate(withCode, capped).total()).isEqualByComparingTo("80.00");
  }

  @Test
  void roundingIsHalfUpPerLine() {
    // 33,33 € × 30 % zľava na osobu = 23,331 → riadok 23,33; 3 noci × 23,331 = 69,993 → 69,99
    Rate r1 = new Rate(1, 1, CAT, null, null, d("33.33"), null, RateUnit.PER_NIGHT, null, d("10"));
    PriceList pl =
        list(List.of(r1),
            List.of(new Modifier(1, null, null, null, null, ModifierKind.PERCENT, d("-30"), 0)),
            List.of(), List.of());
    PriceResult r =
        calc.calculate(
            card(1, 4, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 4)),
                List.of(), List.of()),
            data(pl));
    Line l = of(r, LineKind.ACCOMMODATION).get(0);
    assertThat(l.amount()).isEqualByComparingTo("69.99");
    assertThat(l.unitAmount()).isEqualByComparingTo("23.33");
    Rate half = new Rate(1, 1, CAT, null, null, d("0.125"), null, RateUnit.PER_NIGHT, null, d("0"));
    PriceList pl2 = list(List.of(half), List.of(), List.of(), List.of());
    assertThat(
            calc.calculate(
                    card(1, 2, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 2)),
                        List.of(), List.of()),
                    data(pl2))
                .total())
        .isEqualByComparingTo("0.13");
  }

  @Test
  void packageBreakdownDoesNotExceedPrice() {
    PackageDef bad =
        new PackageDef(WEEK_PKG, "ZLY", PackageKind.STANDARD, null, d("10"),
            List.of(new PackageItem("X", ServicePart.FOOD, d("100.00"), d("5"), Frequency.PER_NIGHT, 1)));
    PriceList pl = list(List.of(rate(1, 1, WEEK_PKG, null, "50.00")), List.of(), List.of(), List.of());
    PriceRequest req =
        card(1, 3, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 3)),
            List.of(new PackageAssignment(null, WEEK_PKG, day(12, 1), day(12, 31))), List.of());
    assertThatThrownBy(() -> calc.calculate(req, data(pl, bad)))
        .isInstanceOfSatisfying(PricingException.class,
            e -> assertThat(e.code()).isEqualTo(PricingError.INVALID_PACKAGE_BREAKDOWN));
  }

  @Test
  void vatIsBackCalculatedFromGross() {
    PriceList pl = list(List.of(rate(1, 1, null, null, "110.00")), List.of(), List.of(), List.of());
    PriceResult r =
        calc.calculate(
            card(1, 2, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 2)),
                List.of(), List.of()),
            data(pl));
    PriceResult.Allocation a = r.lines().get(0).allocations().get(0);
    assertThat(a.net()).isEqualByComparingTo("100.00");
    assertThat(a.vat()).isEqualByComparingTo("10.00");
  }

  @Test
  void coverageOnlyInApprovedPeriodRestPaidByClient() {
    PriceList pl = list(List.of(rate(1, 1, null, null, "55.00")), List.of(), List.of(), List.of());
    List<PackageAssignment> pk = new ArrayList<>(List.of(new PackageAssignment(1L, COVERED_PKG, day(12, 1), day(12, 31))));
    PriceResult r =
        calc.calculate(
            card(1, 6, List.of(new Guest(1, ADULT)), List.of(stay(1, 1, 5, BedType.REGULAR, 1, 6)),
                pk, List.of(new GuestCoverage(1, INSURER, day(12, 1), day(12, 4)))),
            data(pl, coveredPackage()));
    assertThat(r.totalPayer()).isEqualByComparingTo("144.00");
    assertThat(r.totalClient()).isEqualByComparingTo("110.00");
    assertInvariants(r);
  }

  // ------------------------------------------------------------------ HLD kap. 6: tabuľka krytia

  private PriceList plainList() {
    return list(List.of(rate(1, 1, null, null, "55.00")), List.of(), List.of(), List.of());
  }

  private PriceRequest patient(int to, int coverageTo, List<PackageAssignment> extraPackages) {
    List<PackageAssignment> pk = new ArrayList<>(extraPackages);
    pk.add(new PackageAssignment(1L, COVERED_PKG, day(12, 1), day(12, 31)));
    return card(1, to, List.of(new Guest(1, ADULT)),
        List.of(stay(1, 1, 5, BedType.REGULAR, 1, to)), pk,
        List.of(new GuestCoverage(1, INSURER, day(12, 1), day(12, coverageTo))));
  }

  @Test
  void table_patientInApprovedPeriodPaysNothingInsurerPaysContract() {
    PriceResult r = calc.calculate(patient(8, 8, List.of()), data(plainList(), coveredPackage()));
    assertThat(r.totalClient()).isEqualByComparingTo("0.00");
    assertThat(r.totalPayer()).isEqualByComparingTo("336.00");
    assertThat(r.warnings()).isEmpty();
    assertInvariants(r);
  }

  @Test
  void table_patientAddonsAndSurchargesPaidByClientDiscountOnlyOnAddon() {
    PackageDef excl = new PackageDef(EXCL_PKG, "EXKLUZIV", PackageKind.ADDON, null, d("10"), List.of());
    PriceList pl =
        list(List.of(rate(1, 1, EXCL_PKG, null, "30.00")), List.of(),
            List.of(new Surcharge(1, "LATE", SurchargeType.LATE_CHECK_OUT, d("15.00"), AmountKind.PER_STAY, d("23"))),
            List.of(lengthDiscount("LEN5", "5", Set.of(EXCL_PKG), true)));
    PriceRequest base =
        patient(8, 8, List.of(new PackageAssignment(null, EXCL_PKG, day(12, 1), day(12, 8))));
    PriceRequest req =
        new PriceRequest(base.dateFrom(), base.dateTo(), CAT, day(12, 1), day(12, 1), base.guests(),
            base.stays(), base.packages(), base.coverages(), null, false, true, false, false);
    PriceResult r = calc.calculate(req, data(pl, coveredPackage(), excl));
    assertThat(r.totalPayer()).isEqualByComparingTo("336.00");
    // 7 × 30 = 210 − 5 % (10,50) + príplatok 15 (bez zľavy)
    assertThat(r.totalClient()).isEqualByComparingTo("214.50");
    assertThat(sum(of(r, LineKind.DISCOUNT))).isEqualByComparingTo("-10.50");
    assertInvariants(r);
  }

  @Test
  void table_nightsOutsideApprovedPeriodPaidByClientWithWarning() {
    PriceResult r = calc.calculate(patient(10, 8, List.of()), data(plainList(), coveredPackage()));
    assertThat(r.totalPayer()).isEqualByComparingTo("336.00");
    assertThat(r.totalClient()).isEqualByComparingTo("110.00");
    assertThat(of(r, LineKind.ACCOMMODATION)).singleElement().satisfies(l -> {
      assertThat(l.dateFrom()).isEqualTo(day(12, 8));
      assertThat(l.nights()).isEqualTo(2);
      assertThat(l.payerId()).isNull();
    });
    assertThat(r.warnings())
        .containsExactly(new PriceResult.Warning("COVERAGE_ENDED", 1L, day(12, 8)));
    assertInvariants(r);
  }

  @Test
  void extendingStayPricesNewNightsToClientWithoutNewInput() {
    PriceData data = data(plainList(), coveredPackage());
    PriceResult before = calc.calculate(patient(8, 8, List.of()), data);
    PriceResult after = calc.calculate(patient(10, 8, List.of()), data);
    assertThat(after.totalPayer()).isEqualByComparingTo(before.totalPayer());
    assertThat(after.totalClient().subtract(before.totalClient())).isEqualByComparingTo("110.00");
  }

  @Test
  void changingCoveragePeriodRecalculatesAffectedNights() {
    PriceData data = data(plainList(), coveredPackage());
    PriceResult shorter = calc.calculate(patient(8, 5, List.of()), data);
    assertThat(shorter.totalPayer()).isEqualByComparingTo("192.00");
    assertThat(shorter.totalClient()).isEqualByComparingTo("165.00");
    PriceResult longer = calc.calculate(patient(8, 8, List.of()), data);
    assertThat(longer.totalPayer()).isEqualByComparingTo("336.00");
    assertThat(longer.totalClient()).isEqualByComparingTo("0.00");
  }

  @Test
  void table_companionAndGuestWithoutCoverageArePaidByClient() {
    PriceRequest req =
        card(1, 4, List.of(new Guest(1, ADULT), new Guest(2, ADULT)),
            List.of(stay(1, 1, 5, BedType.REGULAR, 1, 4), stay(2, 2, 5, BedType.REGULAR, 1, 4)),
            List.of(new PackageAssignment(1L, COVERED_PKG, day(12, 1), day(12, 31))),
            List.of(new GuestCoverage(1, INSURER, day(12, 1), day(12, 4))));
    PriceResult r = calc.calculate(req, data(plainList(), coveredPackage()));
    assertThat(r.totalPayer()).isEqualByComparingTo("144.00");
    assertThat(r.totalClient()).isEqualByComparingTo("165.00");
    assertThat(of(r, LineKind.ACCOMMODATION)).singleElement().satisfies(l -> assertThat(l.guestId()).isEqualTo(2L));
    assertThat(r.warnings()).isEmpty();
  }

  @Test
  void table_companyCardPaysCoveredGuestsClientTheRest() {
    long company = 200;
    PriceData data =
        new PriceData(List.of(plainList()), List.of(coveredPackage()), List.of(), 
            List.of(new PayerCoverage(company, COVERED_PKG, CAT, day(1, 1), null, d("40.00"))), d("100"));
    PriceRequest req =
        card(1, 3, List.of(new Guest(1, ADULT), new Guest(2, ADULT)),
            List.of(stay(1, 1, 5, BedType.REGULAR, 1, 3), stay(2, 2, 6, BedType.REGULAR, 1, 3)),
            List.of(new PackageAssignment(1L, COVERED_PKG, day(12, 1), day(12, 31))),
            List.of(new GuestCoverage(1, company, day(12, 1), day(12, 3))));
    PriceResult r = calc.calculate(req, data);
    assertThat(r.totalPayer()).isEqualByComparingTo("80.00");
    assertThat(r.totalClient()).isEqualByComparingTo("110.00");
    assertInvariants(r);
  }

  // ------------------------------------------------------------------ návrh doplnkových balíkov

  private final AddonSuggester suggester = new AddonSuggester();
  private static final java.util.Map<AddonSuggester.AddonType, Long> ADDONS =
      java.util.Map.of(AddonSuggester.AddonType.UPGRADE, 20L, AddonSuggester.AddonType.EXCLUSIVE_USE, EXCL_PKG);

  @Test
  void suggestsExclusiveUseFromCardFlag() {
    PriceRequest req = patient(8, 8, List.of());
    assertThat(suggester.suggest(req, ADDONS, true))
        .singleElement()
        .satisfies(s -> {
          assertThat(s.type()).isEqualTo(AddonSuggester.AddonType.EXCLUSIVE_USE);
          assertThat(s.guestId()).isNull();
          assertThat(s.packageId()).isEqualTo(EXCL_PKG);
          assertThat(s.dateFrom()).isEqualTo(day(12, 1));
          assertThat(s.dateTo()).isEqualTo(day(12, 8));
        });
    assertThat(suggester.suggest(req, ADDONS, false)).isEmpty();
  }

  @Test
  void suggestsUpgradeWhenStayCategoryDiffersFromCoveredOne() {
    PriceRequest base = patient(8, 8, List.of());
    Stay upgraded = new Stay(1, 1, 5, 2, CAT, BedType.REGULAR, day(12, 1), day(12, 8));
    PriceRequest req =
        new PriceRequest(base.dateFrom(), base.dateTo(), CAT, day(12, 1), day(12, 1), base.guests(),
            List.of(upgraded), base.packages(), base.coverages(), null, false, false, false, false);
    assertThat(suggester.suggest(req, ADDONS, false))
        .singleElement()
        .satisfies(s -> {
          assertThat(s.type()).isEqualTo(AddonSuggester.AddonType.UPGRADE);
          assertThat(s.guestId()).isEqualTo(1L);
        });
    assertThat(suggester.suggest(base, ADDONS, false)).isEmpty();
  }
}
