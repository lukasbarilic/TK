package sk.therasuite.pricing.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * Vstup výpočtu: údaje jednej karty (nikdy iných kariet, HLD kap. 3). Dátumy sú polootvorené
 * intervaly {@code [dateFrom, dateTo)}, noc patrí dňu príchodu na lôžko.
 *
 * @param pricingDate obchodný deň oceňovania (platnosť zliav), nie systémový dátum
 * @param bookingDate dátum založenia karty (včasná rezervácia)
 * @param includeProvisional či sa noci bez pobytu ocenia z rezervovanej kategórie
 * @param packageShorteningAllowed pobyt sa po založení skrátil: balík prepadá namiesto chyby
 *     {@code PACKAGE_TOO_SHORT}
 */
public record PriceRequest(
    LocalDate dateFrom,
    LocalDate dateTo,
    long bookedCategoryId,
    LocalDate pricingDate,
    LocalDate bookingDate,
    List<Guest> guests,
    List<Stay> stays,
    List<PackageAssignment> packages,
    List<GuestCoverage> coverages,
    String promoCode,
    boolean earlyCheckIn,
    boolean lateCheckOut,
    boolean includeProvisional,
    boolean packageShorteningAllowed) {

  public enum BedType {
    REGULAR,
    EXTRA
  }

  /** Hosť; bez dátumu narodenia sa oceňuje ako dospelý. */
  public record Guest(long id, LocalDate birthDate) {}

  public record Stay(
      long id,
      long guestId,
      long roomId,
      long priceCategoryId,
      Long surchargeCategoryId,
      BedType bedType,
      LocalDate dateFrom,
      LocalDate dateTo) {}

  /** Balík karty ({@code guestId == null} = celá karta) na obdobie. */
  public record PackageAssignment(
      Long guestId, long packageId, LocalDate dateFrom, LocalDate dateTo) {}

  /** Potvrdenie poisťovne hosťa: noci v {@code [dateFrom, dateTo)} hradí platiteľ. */
  public record GuestCoverage(long guestId, long payerId, LocalDate dateFrom, LocalDate dateTo) {}

  public PriceRequest {
    guests = guests == null ? List.of() : List.copyOf(guests);
    stays = stays == null ? List.of() : List.copyOf(stays);
    packages = packages == null ? List.of() : List.copyOf(packages);
    coverages = coverages == null ? List.of() : List.copyOf(coverages);
  }
}
