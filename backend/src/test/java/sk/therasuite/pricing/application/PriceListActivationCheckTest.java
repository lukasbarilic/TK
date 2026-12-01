package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import sk.therasuite.pricing.infrastructure.PackageItem;
import sk.therasuite.pricing.infrastructure.PriceList;
import sk.therasuite.pricing.infrastructure.PriceRate;
import sk.therasuite.pricing.infrastructure.PriceSeason;

class PriceListActivationCheckTest {

  private static final LocalDate FROM = LocalDate.of(2040, 1, 1);
  private static final LocalDate TO = LocalDate.of(2041, 1, 1);

  private static <T> T withId(T entity, long id) {
    ReflectionTestUtils.setField(entity, "id", id);
    return entity;
  }

  private static PriceList list(long id, String name, LocalDate from, LocalDate to) {
    return withId(new PriceList(name, from, to), id);
  }

  private static PriceSeason season(long id, String code, String from, String to) {
    return withId(
        new PriceSeason(1L, code, code, LocalDate.parse(from), LocalDate.parse(to), 0), id);
  }

  private static PriceRate rate(
      long seasonId, long category, Long pkg, String amount, String unit) {
    return new PriceRate(
        seasonId,
        category,
        pkg,
        null,
        new BigDecimal(amount),
        null,
        unit,
        "PER_STAY".equals(unit) ? 7 : null,
        new BigDecimal("19.00"));
  }

  @Test
  void listWithoutSeasonIsIncomplete() {
    assertThat(PriceListActivationCheck.completeness(list(1, "A", FROM, TO), List.of(), List.of()))
        .containsExactly("Cenník nemá žiadnu sezónu.");
  }

  @Test
  void seasonsMustCoverValidityWithoutGaps() {
    PriceList list = list(1, "A", FROM, TO);
    List<PriceSeason> seasons =
        List.of(
            season(1, "JAR", "2040-01-01", "2040-05-01"),
            season(2, "LETO", "2040-06-01", "2040-12-01"));
    List<PriceRate> rates =
        List.of(rate(1, 5, null, "50", "PER_NIGHT"), rate(2, 5, null, "60", "PER_NIGHT"));

    assertThat(PriceListActivationCheck.completeness(list, seasons, rates))
        .anyMatch(p -> p.contains("2040-05-01") && p.contains("2040-06-01"))
        .anyMatch(p -> p.contains("do konca platnosti"));
  }

  @Test
  void everySeasonNeedsNightlyRateForEachCategory() {
    PriceList list = list(1, "A", FROM, TO);
    List<PriceSeason> seasons =
        List.of(
            season(1, "JAR", "2040-01-01", "2040-07-01"),
            season(2, "LETO", "2040-07-01", "2041-01-01"));
    List<PriceRate> rates = List.of(rate(1, 5, null, "50", "PER_NIGHT"));

    List<String> problems = PriceListActivationCheck.completeness(list, seasons, rates);

    assertThat(problems).hasSize(1);
    assertThat(problems.get(0)).contains("kategóriu 5").contains("LETO");
  }

  @Test
  void completeListHasNoProblems() {
    PriceList list = list(1, "A", FROM, TO);
    List<PriceSeason> seasons = List.of(season(1, "ALL", "2040-01-01", "2041-01-01"));
    List<PriceRate> rates = List.of(rate(1, 5, null, "50", "PER_NIGHT"));

    assertThat(PriceListActivationCheck.completeness(list, seasons, rates)).isEmpty();
  }

  @Test
  void overlapIsDetectedAgainstHalfOpenIntervals() {
    PriceList candidate = list(2, "Nový", LocalDate.of(2040, 6, 1), LocalDate.of(2042, 1, 1));
    PriceList active = list(1, "Starý", FROM, TO);
    PriceList following = list(3, "Ďalší", TO, null);

    assertThat(PriceListActivationCheck.overlaps(candidate, List.of(active)))
        .singleElement()
        .asString()
        .contains("Starý");
    assertThat(PriceListActivationCheck.overlaps(list(4, "Nadväzuje", TO, null), List.of(active)))
        .isEmpty();
    assertThat(PriceListActivationCheck.overlaps(candidate, List.of(following))).hasSize(1);
    assertThat(PriceListActivationCheck.overlaps(active, List.of(active))).isEmpty();
  }

  @Test
  void packageBreakdownMustNotExceedPackagePrice() {
    PackageItem food =
        new PackageItem(
            9L,
            "STRAVA",
            "Strava",
            "FOOD",
            new BigDecimal("80.00"),
            new BigDecimal("19"),
            "PER_PERSON",
            "PER_NIGHT",
            1);
    PackageItem procedures =
        new PackageItem(
            9L,
            "PROC",
            "Procedúry",
            "SERVICES",
            new BigDecimal("10.00"),
            new BigDecimal("19"),
            "PER_PERSON",
            "PER_NIGHT",
            2);

    assertThat(
            PriceListActivationCheck.packageBreakdown(
                List.of(rate(1, 5, 9L, "60", "PER_NIGHT")),
                Map.of(9L, List.of(food)),
                Map.of(9L, "PB1")))
        .singleElement()
        .asString()
        .contains("PB1");
    assertThat(
            PriceListActivationCheck.packageBreakdown(
                List.of(rate(1, 5, 9L, "100", "PER_NIGHT")),
                Map.of(9L, List.of(food, procedures)),
                Map.of(9L, "PB1")))
        .isEmpty();
    // sadzba za pobyt (7 nocí) sa porovná so službami za celý pobyt
    assertThat(
            PriceListActivationCheck.packageBreakdown(
                List.of(rate(1, 5, 9L, "500", "PER_STAY")),
                Map.of(9L, List.of(food)),
                Map.of(9L, "PB1")))
        .hasSize(1);
  }
}
