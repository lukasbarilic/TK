package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import sk.therasuite.businessday.application.BusinessDateProvider;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.application.PriceQuoteService.QuoteCommand;
import sk.therasuite.pricing.application.PriceQuoteService.QuoteCoverage;
import sk.therasuite.pricing.application.PriceQuoteService.QuoteGuest;
import sk.therasuite.pricing.application.PriceQuoteService.QuotePackage;
import sk.therasuite.pricing.domain.PriceData;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.shared.application.ApiException;

class PriceQuoteServiceTest {

  private static final LocalDate FROM = LocalDate.of(2031, 3, 1);
  private static final LocalDate TO = LocalDate.of(2031, 3, 4);
  private static final long CATEGORY = 3;

  private final PriceInputQueries inputs = mock(PriceInputQueries.class);
  private final BusinessDateProvider dates = mock(BusinessDateProvider.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private PriceQuoteService service;

  @BeforeEach
  void setUp() {
    service = new PriceQuoteService(inputs, dates, permissions);
    when(dates.current(1)).thenReturn(FROM);
    when(inputs.payerType(9)).thenReturn("INSURER");
    when(inputs.packageActive(10)).thenReturn(true);
    PriceData.PriceList list =
        new PriceData.PriceList(
            1,
            FROM.minusDays(10),
            null,
            List.of(new PriceData.Season(1, "ALL", FROM.minusDays(10), TO.plusDays(30), 0)),
            List.of(
                new PriceData.Rate(
                    1,
                    1,
                    CATEGORY,
                    null,
                    null,
                    new BigDecimal("50.00"),
                    null,
                    PriceData.RateUnit.PER_NIGHT,
                    null,
                    new BigDecimal("19.00"))),
            List.of(),
            List.of(),
            List.of());
    when(inputs.priceLists(anyCollection())).thenReturn(List.of(list));
  }

  private static QuoteCommand cmd(
      Long payer, List<QuoteGuest> guests, List<QuotePackage> packages, LocalDate to) {
    return new QuoteCommand(1L, CATEGORY, FROM, to, payer, guests, packages, null, false, false);
  }

  private static List<QuoteGuest> oneAdult() {
    return List.of(new QuoteGuest(LocalDate.of(1970, 1, 1), null));
  }

  @Test
  void quotesProvisionalNightsFromBookedCategory() {
    PriceView view = service.quote(cmd(null, oneAdult(), null, TO));

    assertThat(view.reservationId()).isNull();
    assertThat(view.total()).isEqualByComparingTo("150.00");
    assertThat(view.totalClient()).isEqualByComparingTo("150.00");
    assertThat(view.lines()).allSatisfy(l -> assertThat(l.provisional()).isTrue());
  }

  @Test
  void permissionIsRequired() {
    doThrow(new AccessDeniedException("x")).when(permissions).require(Permissions.PRICE_VIEW);

    assertThatThrownBy(() -> service.quote(cmd(null, oneAdult(), null, TO)))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void termMustBeOrdered() {
    assertThatThrownBy(() -> service.quote(cmd(null, oneAdult(), null, FROM)))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void coverageNeedsPayerAndMustNotBeSelfPayer() {
    var covered = List.of(new QuoteGuest(null, new QuoteCoverage(null, null, null)));
    assertThatThrownBy(() -> service.quote(cmd(null, covered, null, TO)))
        .isInstanceOf(ApiException.class);
    when(inputs.payerType(2)).thenReturn("SELF");
    assertThatThrownBy(() -> service.quote(cmd(2L, covered, null, TO)))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void packageIndexAndPeriodAreValidated() {
    assertThatThrownBy(
            () ->
                service.quote(
                    cmd(null, oneAdult(), List.of(new QuotePackage(3, 10L, null, null)), TO)))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(
            () ->
                service.quote(
                    cmd(
                        null,
                        oneAdult(),
                        List.of(new QuotePackage(null, 10L, FROM, TO.plusDays(1))),
                        TO)))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(
            () ->
                service.quote(
                    cmd(null, oneAdult(), List.of(new QuotePackage(null, 99L, null, null)), TO)))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void missingRateIsReportedAsUnprocessableWithCode() {
    when(inputs.priceLists(anyCollection())).thenReturn(List.of());

    ApiException e =
        (ApiException)
            assertThatThrownBy(() -> service.quote(cmd(null, oneAdult(), null, TO)))
                .isInstanceOf(ApiException.class)
                .actual();

    assertThat(e.getCode()).isEqualTo("NO_PRICE_LIST");
    assertThat(e.getStatus().value()).isEqualTo(422);
  }
}
