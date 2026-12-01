package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationPackageRepository extends JpaRepository<ReservationPackage, Long> {

  List<ReservationPackage> findByReservationIdOrderById(Long reservationId);
}
