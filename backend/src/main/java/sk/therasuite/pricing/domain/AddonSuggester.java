package sk.therasuite.pricing.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Návrh doplnkových balíkov z údajov karty (docs/HLD-cenotvorba.md kap. 6): pobyt hosťa v inej
 * kategórii, než hradí poisťovňa, navrhne {@code UPGRADE}; {@code exclusive_room_use} navrhne
 * {@code EXCLUSIVE_USE}. Návrh má {@code source = AUTO}, recepcia ho potvrdí alebo odoberie.
 */
public final class AddonSuggester {

  public enum AddonType {
    UPGRADE,
    EXCLUSIVE_USE
  }

  /** Navrhnutý balík; {@code guestId == null} = celá karta. */
  public record Suggestion(AddonType type, Long guestId, long packageId, LocalDate dateFrom, LocalDate dateTo) {}

  /**
   * @param addonPackageIds ID doplnkového balíka pre každý druh; chýbajúci druh sa nenavrhuje
   */
  public List<Suggestion> suggest(
      PriceRequest request, Map<AddonType, Long> addonPackageIds, boolean exclusiveRoomUse) {
    List<Suggestion> result = new ArrayList<>();
    Long exclusive = addonPackageIds.get(AddonType.EXCLUSIVE_USE);
    if (exclusiveRoomUse && exclusive != null) {
      result.add(new Suggestion(AddonType.EXCLUSIVE_USE, null, exclusive, request.dateFrom(), request.dateTo()));
    }
    Long upgrade = addonPackageIds.get(AddonType.UPGRADE);
    if (upgrade != null) {
      for (PriceRequest.Stay s : request.stays()) {
        boolean hasCoverage = request.coverages().stream().anyMatch(c -> c.guestId() == s.guestId());
        if (hasCoverage
            && s.surchargeCategoryId() != null
            && s.surchargeCategoryId() != s.priceCategoryId()) {
          result.add(new Suggestion(AddonType.UPGRADE, s.guestId(), upgrade, s.dateFrom(), s.dateTo()));
        }
      }
    }
    return result;
  }
}
