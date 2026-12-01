package sk.therasuite.pricing.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import sk.therasuite.pricing.infrastructure.PackageItem;
import sk.therasuite.pricing.infrastructure.PriceList;
import sk.therasuite.pricing.infrastructure.PriceRate;
import sk.therasuite.pricing.infrastructure.PriceSeason;

/**
 * Kontroly pred aktiváciou cenníka (docs/HLD-cenotvorba.md kap. 4 a 8): úplnosť sadzieb, prekrytie
 * s aktívnym cenníkom a nezáporný zvyšok ceny balíka po rozpise na služby. Každá kontrola vráti
 * zrozumiteľné vety pre recepciu a obchodné oddelenie; prázdny zoznam znamená v poriadku.
 */
final class PriceListActivationCheck {

  private PriceListActivationCheck() {}

  /** Sezóny pokrývajú obdobie platnosti a každá sezóna má pre každú kategóriu a balík sadzbu. */
  static List<String> completeness(
      PriceList list, List<PriceSeason> seasons, List<PriceRate> rates) {
    List<String> problems = new ArrayList<>();
    if (seasons.isEmpty()) {
      problems.add("Cenník nemá žiadnu sezónu.");
      return problems;
    }
    if (rates.isEmpty()) {
      problems.add("Cenník nemá žiadnu sadzbu.");
    }
    problems.addAll(seasonGaps(list, seasons));

    Set<List<Long>> groups = new LinkedHashSet<>();
    for (PriceRate r : rates) {
      groups.add(java.util.Arrays.asList(r.getRoomCategoryId(), r.getPackageId()));
    }
    for (List<Long> group : groups) {
      for (PriceSeason season : seasons) {
        boolean found =
            rates.stream()
                .anyMatch(r ->
                    r.getPriceSeasonId().equals(season.getId())
                        && r.getRoomCategoryId().equals(group.get(0))
                        && java.util.Objects.equals(r.getPackageId(), group.get(1))
                        && "PER_NIGHT".equals(r.getUnit())
                        && (r.getOccupancy() == null || r.getOccupancy() == 1));
        if (!found) {
          problems.add(
              "Chýba nočná sadzba pre kategóriu "
                  + group.get(0)
                  + (group.get(1) == null ? "" : " a balík " + group.get(1))
                  + " v sezóne "
                  + season.getCode()
                  + " (obsadenosť 1 alebo bez obsadenosti).");
        }
      }
    }
    return problems;
  }

  private static List<String> seasonGaps(PriceList list, List<PriceSeason> seasons) {
    List<String> problems = new ArrayList<>();
    List<PriceSeason> sorted =
        seasons.stream().sorted(Comparator.comparing(PriceSeason::getDateFrom)).toList();
    LocalDate cursor = list.getValidFrom();
    for (PriceSeason s : sorted) {
      if (s.getDateFrom().isAfter(cursor)) {
        problems.add(
            "Sezóny nepokrývajú obdobie od " + cursor + " do " + s.getDateFrom() + " (bez konca).");
      }
      if (s.getDateTo().isAfter(cursor)) {
        cursor = s.getDateTo();
      }
    }
    if (list.getValidTo() != null && cursor.isBefore(list.getValidTo())) {
      problems.add(
          "Sezóny nepokrývajú obdobie od "
              + cursor
              + " do konca platnosti "
              + list.getValidTo()
              + ".");
    }
    return problems;
  }

  /**
   * Cenník sa nesmie prekrývať s iným aktívnym cenníkom (polootvorený interval, prázdny koniec =
   * bez konca).
   */
  static List<String> overlaps(PriceList list, List<PriceList> activeLists) {
    List<String> problems = new ArrayList<>();
    for (PriceList other : activeLists) {
      if (other.getId().equals(list.getId())) {
        continue;
      }
      boolean thisStartsBeforeOtherEnds =
          other.getValidTo() == null || list.getValidFrom().isBefore(other.getValidTo());
      boolean otherStartsBeforeThisEnds =
          list.getValidTo() == null || other.getValidFrom().isBefore(list.getValidTo());
      if (thisStartsBeforeOtherEnds && otherStartsBeforeThisEnds) {
        problems.add(
            "Cenník sa prekrýva s aktívnym cenníkom „"
                + other.getName()
                + "“ (od "
                + other.getValidFrom()
                + (other.getValidTo() == null ? "" : " do " + other.getValidTo())
                + "). Ukončite alebo archivujte ho, alebo upravte platnosť tohto cenníka.");
      }
    }
    return problems;
  }

  /**
   * Služby balíka nesmú presiahnuť cenu balíka: zvyšok sa dorovnáva do ubytovania a nesmie byť
   * záporný. Nočná sadzba sa porovná pri jednej noci, sadzba za pobyt pri dĺžke pobytu z cenníka.
   */
  static List<String> packageBreakdown(
      List<PriceRate> rates, Map<Long, List<PackageItem>> itemsByPackage, Map<Long, String> codes) {
    List<String> problems = new ArrayList<>();
    for (PriceRate r : rates) {
      if (r.getPackageId() == null) {
        continue;
      }
      List<PackageItem> items = itemsByPackage.getOrDefault(r.getPackageId(), List.of());
      int nights = "PER_STAY".equals(r.getUnit()) && r.getNights() != null ? r.getNights() : 1;
      BigDecimal price =
          "PER_STAY".equals(r.getUnit())
              ? r.getAmount()
              : r.getAmount().multiply(BigDecimal.valueOf(nights));
      BigDecimal sum = BigDecimal.ZERO;
      for (PackageItem item : items) {
        long multiplier =
            switch (item.getFrequency()) {
              case "PER_NIGHT" -> nights;
              case "PER_WEEK" -> (nights + 6) / 7;
              default -> 1;
            };
        sum =
            sum.add(
                item.getAllocatedAmount()
                    .multiply(BigDecimal.valueOf(item.getQuantity() * multiplier)));
      }
      if (sum.compareTo(price) > 0) {
        String problem =
            "Služby balíka "
                + codes.getOrDefault(r.getPackageId(), String.valueOf(r.getPackageId()))
                + " ("
                + sum.setScale(2, java.math.RoundingMode.HALF_UP)
                + " €) presahujú jeho cenu "
                + price.setScale(2, java.math.RoundingMode.HALF_UP)
                + " € (zvyšok pre ubytovanie by bol záporný).";
        if (!problems.contains(problem)) {
          problems.add(problem);
        }
      }
    }
    return problems;
  }
}
