package sk.therasuite.pricing.infrastructure;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationPriceRepository extends JpaRepository<ReservationPrice, Long> {

  Optional<ReservationPrice> findByReservationId(Long reservationId);
}
