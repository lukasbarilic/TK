package sk.therasuite.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Cenníkové dáta vstupujúce do výpočtu. Cenníky v {@code priceLists} musia byť už vyfiltrované
 * (aktívne); výpočet z nich pre každú noc vyberie ten, ktorého platnosť noc obsahuje.
 *
 * @param maxDiscountPercent nastavenie {@code pricing.maxDiscountPercent} (null = 100)
 */
public record PriceData(
    List<PriceList> priceLists,
    List<PackageDef> packages,
    List<AgeGroup> ageGroups,
    List<PayerCoverage> payerCoverages,
    BigDecimal maxDiscountPercent) {

  public enum RateUnit {
    PER_NIGHT,
    PER_STAY
  }

  public enum PackageKind {
    STANDARD,
    COVERED,
    ADDON
  }

  public enum ModifierKind {
    /** Pevná cena osoby za noc. */
    FIXED_PRICE,
    /** Zmena základu v percentách (−30 = o 30 % lacnejšie). */
    PERCENT,
    /** Zmena základu o sumu (záporná = zľava). */
    AMOUNT
  }

  public enum SurchargeType {
    EXTRA_BED,
    EARLY_CHECK_IN,
    LATE_CHECK_OUT
  }

  public enum AmountKind {
    PER_NIGHT,
    PER_STAY,
    PERCENT
  }

  public enum ServicePart {
    ACCOMMODATION,
    FOOD,
    SERVICES
  }

  public enum Frequency {
    PER_NIGHT,
    PER_STAY,
    PER_WEEK
  }

  public record PriceList(
      long id,
      LocalDate validFrom,
      LocalDate validTo,
      List<Season> seasons,
      List<Rate> rates,
      List<Modifier> modifiers,
      List<Surcharge> surcharges,
      List<Discount> discounts) {

    public PriceList {
      seasons = seasons == null ? List.of() : List.copyOf(seasons);
      rates = rates == null ? List.of() : List.copyOf(rates);
      modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
      surcharges = surcharges == null ? List.of() : List.copyOf(surcharges);
      discounts = discounts == null ? List.of() : List.copyOf(discounts);
    }

    boolean covers(LocalDate date) {
      return !date.isBefore(validFrom) && (validTo == null || date.isBefore(validTo));
    }
  }

  public record Season(long id, String code, LocalDate dateFrom, LocalDate dateTo, int priority) {}

  /**
   * Sadzba brutto za lôžko a noc (alebo za pobyt pri {@code PER_STAY}). {@code occupancy == null}
   * platí pre každú obsadenosť, inak pre danú a vyššiu, kým nie je presnejšia sadzba.
   */
  public record Rate(
      long id,
      long seasonId,
      long roomCategoryId,
      Long packageId,
      Integer occupancy,
      BigDecimal amount,
      BigDecimal extraBedAmount,
      RateUnit unit,
      Integer nights,
      BigDecimal vatRate) {}

  public record Modifier(
      long id,
      Long roomCategoryId,
      Integer personOrder,
      String ageGroupCode,
      PriceRequest.BedType bedType,
      ModifierKind kind,
      BigDecimal value,
      int priority) {}

  public record Surcharge(
      long id,
      String code,
      SurchargeType type,
      BigDecimal amount,
      AmountKind amountKind,
      BigDecimal vatRate) {}

  /**
   * Zľava: nezávislá, vzťahuje sa len na balíky z {@code packageIds} (a na bežné ubytovanie, ak je
   * {@code plainAccommodation}). Na cenu za pobyt sa uplatní len pri {@code appliesToFixedStay}.
   */
  public record Discount(
      long id,
      String code,
      BigDecimal percent,
      BigDecimal amount,
      Integer minNights,
      Integer minDaysBefore,
      String ageGroupCode,
      String promoCode,
      LocalDate validFrom,
      LocalDate validTo,
      int priority,
      Set<Long> packageIds,
      boolean plainAccommodation,
      boolean appliesToFixedStay) {

    public Discount {
      packageIds = packageIds == null ? Set.of() : Set.copyOf(packageIds);
    }
  }

  public record PackageDef(
      long id,
      String code,
      PackageKind kind,
      Integer minNights,
      BigDecimal accommodationVatRate,
      List<PackageItem> items) {

    public PackageDef {
      items = items == null ? List.of() : List.copyOf(items);
    }
  }

  /** Služba balíka: čiastka brutto z ceny balíka na osobu, množstvo a frekvenciu. */
  public record PackageItem(
      String serviceCode,
      ServicePart part,
      BigDecimal allocatedAmount,
      BigDecimal vatRate,
      Frequency frequency,
      int quantity) {}

  /** Veková skupina v dokončených rokoch k dátumu príchodu (vrátane oboch hraníc). */
  public record AgeGroup(String code, int ageFrom, Integer ageTo) {}

  /** Zmluvná úhrada platiteľa za noc hradeného balíka. */
  public record PayerCoverage(
      long payerId,
      long packageId,
      long roomCategoryId,
      LocalDate validFrom,
      LocalDate validTo,
      BigDecimal amountPerNight) {}

  public PriceData {
    priceLists = priceLists == null ? List.of() : List.copyOf(priceLists);
    packages = packages == null ? List.of() : List.copyOf(packages);
    ageGroups = ageGroups == null ? List.of() : List.copyOf(ageGroups);
    payerCoverages = payerCoverages == null ? List.of() : List.copyOf(payerCoverages);
  }
}
