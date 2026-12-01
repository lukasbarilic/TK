package sk.therasuite.pricing.application;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import sk.therasuite.pricing.domain.PriceRequest;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.StayRow;

/**
 * Pobyt (pásik lôžka) nemá v údajoch priradeného hosťa. Pre výpočet ceny sa v každú noc zoradia
 * pobyty karty podľa lôžka a hostia podľa ID a i-ty pobyt dostane i-teho hosťa; hostia bez pobytu
 * sa v danú noc oceňujú z rezervovanej kategórie. Súvislé noci toho istého pobytu a hosťa sa
 * spoja.
 */
final class StayGuestAssigner {

  private StayGuestAssigner() {}

  static List<PriceRequest.Stay> assign(
      List<PriceRequest.Guest> guests, List<StayRow> stays, LocalDate from, LocalDate to) {
    List<PriceRequest.Stay> result = new ArrayList<>();
    PriceRequest.Stay open = null;
    for (int guestIndex = 0; guestIndex < guests.size(); guestIndex++) {
      open = null;
      long guestId = guests.get(guestIndex).id();
      for (LocalDate night = from; night.isBefore(to); night = night.plusDays(1)) {
        StayRow stay = stayOf(stays, night, guestIndex);
        if (stay == null) {
          open = null;
          continue;
        }
        if (open != null && open.id() == stay.id() && open.dateTo().equals(night)) {
          PriceRequest.Stay extended = withEnd(open, night.plusDays(1));
          result.set(result.size() - 1, extended);
          open = extended;
        } else {
          open =
              new PriceRequest.Stay(
                  stay.id(),
                  guestId,
                  stay.roomId(),
                  stay.priceCategoryId(),
                  stay.surchargeCategoryId(),
                  stay.bedType(),
                  night,
                  night.plusDays(1));
          result.add(open);
        }
      }
    }
    return result;
  }

  private static StayRow stayOf(List<StayRow> stays, LocalDate night, int index) {
    List<StayRow> active =
        stays.stream()
            .filter(s -> !night.isBefore(s.dateFrom()) && night.isBefore(s.dateTo()))
            .sorted(Comparator.comparingLong(StayRow::bedId).thenComparingLong(StayRow::id))
            .toList();
    return index < active.size() ? active.get(index) : null;
  }

  private static PriceRequest.Stay withEnd(PriceRequest.Stay s, LocalDate end) {
    return new PriceRequest.Stay(
        s.id(),
        s.guestId(),
        s.roomId(),
        s.priceCategoryId(),
        s.surchargeCategoryId(),
        s.bedType(),
        s.dateFrom(),
        end);
  }
}
