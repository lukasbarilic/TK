package sk.therasuite.pricing.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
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
import sk.therasuite.shared.application.ApiException;

/**
 * Ponuka pred založením karty (docs/HLD-cenotvorba.md kap. 5 a 8): rovnaký výpočet ako pre kartu,
 * bez uloženia. Hostia nemajú pobyt, noci sa oceňujú z rezervovanej kategórie ako predbežné.
 */
@Service
public class PriceQuoteService {

  /** Krytie hosťa; chýbajúce obdobie = termín ponuky, chýbajúci platiteľ = platiteľ ponuky. */
  public record QuoteCoverage(Long payerId, LocalDate dateFrom, LocalDate dateTo) {}

  /** Hosť ponuky; bez dátumu narodenia sa oceňuje ako dospelý. */
  public record QuoteGuest(LocalDate birthDate, @Valid QuoteCoverage coverage) {}

  /** Balík ponuky; {@code guestIndex} (od 0) = balík hosťa, inak celej karty; obdobie voliteľné. */
  public record QuotePackage(
      Integer guestIndex, @NotNull Long packageId, LocalDate dateFrom, LocalDate dateTo) {}

  public record QuoteCommand(
      @NotNull Long receptionId,
      @NotNull Long categoryId,
      @NotNull LocalDate dateFrom,
      @NotNull LocalDate dateTo,
      Long payerId,
      @NotEmpty List<@Valid QuoteGuest> guests,
      List<@Valid QuotePackage> packages,
      String promoCode,
      Boolean earlyCheckIn,
      Boolean lateCheckOut) {}

  private final PriceInputQueries inputs;
  private final BusinessDateProvider businessDates;
  private final PermissionChecker permissions;
  private final PriceCalculator calculator = new PriceCalculator();

  public PriceQuoteService(
      PriceInputQueries inputs, BusinessDateProvider businessDates, PermissionChecker permissions) {
    this.inputs = inputs;
    this.businessDates = businessDates;
    this.permissions = permissions;
  }

  @Transactional(readOnly = true)
  public PriceView quote(QuoteCommand cmd) {
    permissions.require(Permissions.PRICE_VIEW);
    if (!cmd.dateFrom().isBefore(cmd.dateTo())) {
      throw invalid("Príchod musí byť pred odchodom.");
    }
    if (cmd.payerId() != null && inputs.payerType(cmd.payerId()) == null) {
      throw invalid("Platiteľ neexistuje.");
    }
    LocalDate today = businessDates.current(cmd.receptionId());
    List<PriceRequest.Guest> guests = new ArrayList<>();
    List<PriceRequest.GuestCoverage> coverages = new ArrayList<>();
    for (int i = 0; i < cmd.guests().size(); i++) {
      QuoteGuest g = cmd.guests().get(i);
      long id = i + 1L;
      guests.add(new PriceRequest.Guest(id, g.birthDate()));
      if (g.coverage() != null) {
        coverages.add(coverage(cmd, id, g.coverage()));
      }
    }
    List<PriceRequest.PackageAssignment> packages = new ArrayList<>();
    for (QuotePackage p : cmd.packages() == null ? List.<QuotePackage>of() : cmd.packages()) {
      packages.add(assignment(cmd, p));
    }
    PriceRequest request =
        new PriceRequest(
            cmd.dateFrom(),
            cmd.dateTo(),
            cmd.categoryId(),
            today,
            today,
            guests,
            List.of(),
            packages,
            coverages,
            cmd.promoCode(),
            Boolean.TRUE.equals(cmd.earlyCheckIn()),
            Boolean.TRUE.equals(cmd.lateCheckOut()),
            true,
            false);
    CardRow virtual =
        new CardRow(
            0,
            "RESERVED",
            cmd.dateFrom(),
            cmd.dateTo(),
            cmd.categoryId(),
            cmd.payerId() == null ? 0 : cmd.payerId(),
            cmd.promoCode(),
            Boolean.TRUE.equals(cmd.earlyCheckIn()),
            Boolean.TRUE.equals(cmd.lateCheckOut()),
            false,
            today);
    PriceData data =
        new PriceData(
            ReservationPriceService.effectiveLists(
                virtual, inputs.priceLists(new HashSet<>()), Map.of()),
            inputs.packageDefs(),
            inputs.ageGroups(),
            inputs.payerCoverages(),
            null);
    try {
      PriceResult result = calculator.calculate(request, data);
      return PriceView.of(null, result, List.of(), false);
    } catch (PricingException e) {
      throw PriceView.error(e);
    }
  }

  private PriceRequest.GuestCoverage coverage(QuoteCommand cmd, long guestId, QuoteCoverage c) {
    Long payer = c.payerId() != null ? c.payerId() : cmd.payerId();
    if (payer == null) {
      throw invalid("Krytie hosťa vyžaduje platiteľa.");
    }
    String type = inputs.payerType(payer);
    if (type == null || "SELF".equals(type)) {
      throw invalid("Krytie môže hradiť len existujúca poisťovňa alebo firma.");
    }
    LocalDate from = c.dateFrom() != null ? c.dateFrom() : cmd.dateFrom();
    LocalDate to = c.dateTo() != null ? c.dateTo() : cmd.dateTo();
    if (!from.isBefore(to)) {
      throw invalid("Začiatok schváleného obdobia musí byť pred jeho koncom.");
    }
    return new PriceRequest.GuestCoverage(guestId, payer, from, to);
  }

  private PriceRequest.PackageAssignment assignment(QuoteCommand cmd, QuotePackage p) {
    if (!inputs.packageActive(p.packageId())) {
      throw invalid("Balík neexistuje alebo nie je aktívny.");
    }
    Long guestId = null;
    if (p.guestIndex() != null) {
      if (p.guestIndex() < 0 || p.guestIndex() >= cmd.guests().size()) {
        throw invalid("Neplatný index hosťa pri balíku.");
      }
      guestId = p.guestIndex() + 1L;
    }
    LocalDate from = p.dateFrom() != null ? p.dateFrom() : cmd.dateFrom();
    LocalDate to = p.dateTo() != null ? p.dateTo() : cmd.dateTo();
    if (!from.isBefore(to) || from.isBefore(cmd.dateFrom()) || to.isAfter(cmd.dateTo())) {
      throw invalid("Obdobie balíka musí byť v termíne ponuky.");
    }
    return new PriceRequest.PackageAssignment(guestId, p.packageId(), from, to);
  }

  private static ApiException invalid(String message) {
    return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
  }
}
