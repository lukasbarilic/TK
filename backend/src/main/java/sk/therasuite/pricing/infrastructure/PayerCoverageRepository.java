package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayerCoverageRepository extends JpaRepository<PayerCoverage, Long> {

  List<PayerCoverage> findByPayerIdOrderById(Long payerId);
}
