package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationGuestCoverageRepository
    extends JpaRepository<ReservationGuestCoverage, Long> {

  List<ReservationGuestCoverage> findByReservationGuestIdOrderById(Long reservationGuestId);
}
