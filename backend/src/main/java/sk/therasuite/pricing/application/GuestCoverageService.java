package sk.therasuite.pricing.application;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.ReservationGuestCoverage;
import sk.therasuite.pricing.infrastructure.ReservationGuestCoverageRepository;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.AuditedRead;
import sk.therasuite.shared.AuditedReadResult;
import sk.therasuite.shared.DataScope;
import sk.therasuite.shared.application.ApiException;

/**
 * Krytie hosťa poisťovňou (docs/HLD-cenotvorba.md kap. 6 a 8): potvrdenie so schváleným obdobím.
 * Ide o osobné údaje, preto sa čítanie audituje ako {@code CONTACT}. Každá zmena prepočíta cenu
 * karty.
 */
@Service
public class GuestCoverageService {

  /** Krytie hosťa; noci v {@code [dateFrom, dateTo)} hradí platiteľ. */
  public record CoverageView(
      long guestId, long payerId, String approvalNo, LocalDate dateFrom, LocalDate dateTo) {}

  public record CoverageCommand(
      @NotNull Long payerId,
      @Size(max = 50) String approvalNo,
      @NotNull LocalDate dateFrom,
      @NotNull LocalDate dateTo) {}

  private final ReservationGuestCoverageRepository coverages;
  private final PriceInputQueries inputs;
  private final ReservationPriceService priceService;
  private final PermissionChecker permissions;

  public GuestCoverageService(
      ReservationGuestCoverageRepository coverages,
      PriceInputQueries inputs,
      ReservationPriceService priceService,
      PermissionChecker permissions) {
    this.coverages = coverages;
    this.inputs = inputs;
    this.priceService = priceService;
    this.permissions = permissions;
  }

  @AuditedRead(operation = "GUEST_COVERAGE_VIEW", scope = DataScope.CONTACT)
  @Transactional(readOnly = true)
  public AuditedReadResult<CoverageView> get(long reservationId, long guestId) {
    permissions.require(Permissions.PRICE_EDIT);
    long clientId = requireGuest(reservationId, guestId);
    ReservationGuestCoverage coverage =
        coverages.findByReservationGuestIdOrderById(guestId).stream()
            .findFirst()
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND, "NOT_FOUND", "Hosť nemá krytie poisťovňou."));
    return new AuditedReadResult<>(view(coverage), List.of(clientId));
  }

  /** Nastaví krytie hosťa (nahradí pôvodné) a prepočíta cenu karty. */
  @AuditedOperation(operation = "PRICE_COVERAGE_EDIT")
  @Transactional
  public CoverageView put(long reservationId, long guestId, CoverageCommand cmd) {
    permissions.require(Permissions.PRICE_EDIT);
    requireGuest(reservationId, guestId);
    validate(cmd);
    priceService.requireUnlocked(reservationId);
    List<ReservationGuestCoverage> existing = coverages.findByReservationGuestIdOrderById(guestId);
    ReservationGuestCoverage coverage;
    if (existing.isEmpty()) {
      coverage =
          coverages.save(
              new ReservationGuestCoverage(
                  guestId, cmd.payerId(), blankToNull(cmd.approvalNo()), cmd.dateFrom(), cmd.dateTo()));
    } else {
      coverage = existing.get(0);
      coverage.update(cmd.payerId(), blankToNull(cmd.approvalNo()), cmd.dateFrom(), cmd.dateTo());
      coverages.deleteAll(existing.subList(1, existing.size()));
    }
    coverages.flush();
    priceService.recalculate(reservationId);
    return view(coverage);
  }

  /** Zruší krytie hosťa (hosť je odteraz samoplatca) a prepočíta cenu karty. */
  @AuditedOperation(operation = "PRICE_COVERAGE_DELETE")
  @Transactional
  public void delete(long reservationId, long guestId) {
    permissions.require(Permissions.PRICE_EDIT);
    requireGuest(reservationId, guestId);
    priceService.requireUnlocked(reservationId);
    List<ReservationGuestCoverage> existing = coverages.findByReservationGuestIdOrderById(guestId);
    if (existing.isEmpty()) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Hosť nemá krytie poisťovňou.");
    }
    coverages.deleteAll(existing);
    coverages.flush();
    priceService.recalculate(reservationId);
  }

  private long requireGuest(long reservationId, long guestId) {
    Long clientId = inputs.guestClientId(reservationId, guestId);
    if (clientId == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Hosť na karte neexistuje.");
    }
    return clientId;
  }

  private void validate(CoverageCommand cmd) {
    if (!cmd.dateFrom().isBefore(cmd.dateTo())) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "VALIDATION_FAILED",
          "Začiatok schváleného obdobia musí byť pred jeho koncom.");
    }
    String type = inputs.payerType(cmd.payerId());
    if (type == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Platiteľ neexistuje.");
    }
    if ("SELF".equals(type)) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "VALIDATION_FAILED",
          "Krytie môže hradiť len poisťovňa alebo firma.");
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static CoverageView view(ReservationGuestCoverage c) {
    return new CoverageView(
        c.getReservationGuestId(), c.getPayerId(), c.getApprovalNo(), c.getDateFrom(), c.getDateTo());
  }
}
