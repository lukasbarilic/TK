package sk.therasuite.pricing.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.CardRow;
import sk.therasuite.pricing.infrastructure.ReservationPackage;
import sk.therasuite.pricing.infrastructure.ReservationPackageRepository;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.application.ApiException;

/**
 * Balíky karty (hradený, základný, doplnkový; docs/HLD-cenotvorba.md kap. 8). Uloženie zoznamu
 * potvrdí navrhnuté balíky ({@code AUTO}) a odoberie tie, ktoré v zozname chýbajú.
 */
@Service
public class ReservationPackageService {

  public record PackageView(
      Long id, Long guestId, long packageId, LocalDate dateFrom, LocalDate dateTo, String source) {}

  public record PackageItem(
      Long guestId, @NotNull Long packageId, @NotNull LocalDate dateFrom, @NotNull LocalDate dateTo) {}

  public record PackagesCommand(@NotNull List<@Valid PackageItem> packages) {}

  private final ReservationPackageRepository packages;
  private final PriceInputQueries inputs;
  private final ReservationPriceService priceService;
  private final PermissionChecker permissions;

  public ReservationPackageService(
      ReservationPackageRepository packages,
      PriceInputQueries inputs,
      ReservationPriceService priceService,
      PermissionChecker permissions) {
    this.packages = packages;
    this.inputs = inputs;
    this.priceService = priceService;
    this.permissions = permissions;
  }

  @Transactional(readOnly = true)
  public List<PackageView> list(long reservationId) {
    permissions.require(Permissions.PRICE_EDIT);
    requireCard(reservationId);
    return packages.findByReservationIdOrderById(reservationId).stream()
        .map(ReservationPackageService::view)
        .toList();
  }

  /** Nahradí balíky karty zadaným zoznamom a prepočíta cenu. */
  @AuditedOperation(operation = "PRICE_PACKAGES_EDIT")
  @Transactional
  public List<PackageView> replace(long reservationId, PackagesCommand cmd) {
    permissions.require(Permissions.PRICE_EDIT);
    CardRow card = requireCard(reservationId);
    for (PackageItem item : cmd.packages()) {
      validate(card, item);
    }
    priceService.requireUnlocked(reservationId);
    List<ReservationPackage> remaining = new ArrayList<>(packages.findByReservationIdOrderById(reservationId));
    List<PackageItem> toAdd = new ArrayList<>();
    for (PackageItem item : cmd.packages()) {
      ReservationPackage same =
          remaining.stream().filter(r -> matches(r, item)).findFirst().orElse(null);
      if (same == null) {
        toAdd.add(item);
      } else {
        remaining.remove(same);
        if (!"MANUAL".equals(same.getSource())) {
          same.confirm();
        }
      }
    }
    packages.deleteAll(remaining);
    packages.flush();
    for (PackageItem item : toAdd) {
      packages.save(
          new ReservationPackage(
              reservationId, item.guestId(), item.packageId(), item.dateFrom(), item.dateTo(), "MANUAL"));
    }
    packages.flush();
    priceService.recalculate(reservationId);
    return packages.findByReservationIdOrderById(reservationId).stream()
        .map(ReservationPackageService::view)
        .toList();
  }

  private static boolean matches(ReservationPackage r, PackageItem item) {
    return java.util.Objects.equals(r.getReservationGuestId(), item.guestId())
        && r.getPackageId().equals(item.packageId())
        && r.getDateFrom().equals(item.dateFrom())
        && r.getDateTo().equals(item.dateTo());
  }

  private CardRow requireCard(long reservationId) {
    CardRow card = inputs.card(reservationId);
    if (card == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Karta neexistuje.");
    }
    return card;
  }

  private void validate(CardRow card, PackageItem item) {
    if (!item.dateFrom().isBefore(item.dateTo())
        || item.dateFrom().isBefore(card.arrivalDate())
        || item.dateTo().isAfter(card.departureDate())) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "VALIDATION_FAILED",
          "Obdobie balíka musí byť v termíne karty a jeho začiatok pred koncom.");
    }
    if (!inputs.packageActive(item.packageId())) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Balík neexistuje alebo nie je aktívny.");
    }
    if (item.guestId() != null && inputs.guestClientId(card.id(), item.guestId()) == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Hosť na karte neexistuje.");
    }
  }

  private static PackageView view(ReservationPackage p) {
    return new PackageView(
        p.getId(),
        p.getReservationGuestId(),
        p.getPackageId(),
        p.getDateFrom(),
        p.getDateTo(),
        p.getSource());
  }
}
