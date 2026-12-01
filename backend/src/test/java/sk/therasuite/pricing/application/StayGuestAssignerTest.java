package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import sk.therasuite.pricing.domain.PriceRequest;
import sk.therasuite.pricing.domain.PriceRequest.BedType;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.StayRow;

class StayGuestAssignerTest {

  private static final LocalDate D1 = LocalDate.of(2031, 3, 1);

  private static StayRow stay(long id, long bed, int from, int to) {
    return new StayRow(id, bed, 7, BedType.REGULAR, 3, null, D1.plusDays(from), D1.plusDays(to));
  }

  private static final List<PriceRequest.Guest> GUESTS =
      List.of(new PriceRequest.Guest(10, null), new PriceRequest.Guest(11, null));

  @Test
  void assignsStaysToGuestsByBedOrderAndMergesConsecutiveNights() {
    List<PriceRequest.Stay> stays =
        StayGuestAssigner.assign(
            GUESTS, List.of(stay(2, 200, 0, 3), stay(1, 100, 0, 3)), D1, D1.plusDays(3));

    assertThat(stays).hasSize(2);
    assertThat(stays)
        .anySatisfy(s -> {
          assertThat(s.guestId()).isEqualTo(10);
          assertThat(s.id()).isEqualTo(1);
          assertThat(s.dateFrom()).isEqualTo(D1);
          assertThat(s.dateTo()).isEqualTo(D1.plusDays(3));
        })
        .anySatisfy(s -> {
          assertThat(s.guestId()).isEqualTo(11);
          assertThat(s.id()).isEqualTo(2);
        });
  }

  @Test
  void guestWithoutStayStaysUnassigned() {
    List<PriceRequest.Stay> stays =
        StayGuestAssigner.assign(GUESTS, List.of(stay(1, 100, 1, 2)), D1, D1.plusDays(3));

    assertThat(stays).singleElement().satisfies(s -> {
      assertThat(s.guestId()).isEqualTo(10);
      assertThat(s.dateFrom()).isEqualTo(D1.plusDays(1));
      assertThat(s.dateTo()).isEqualTo(D1.plusDays(2));
    });
  }
}
