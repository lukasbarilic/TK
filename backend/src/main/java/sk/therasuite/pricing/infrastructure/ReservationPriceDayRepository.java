package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationPriceDayRepository extends JpaRepository<ReservationPriceDay, Long> {

  List<ReservationPriceDay> findByReservationPriceIdOrderById(Long reservationPriceId);
}
