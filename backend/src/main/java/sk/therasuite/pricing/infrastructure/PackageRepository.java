package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PackageRepository extends JpaRepository<PricePackage, Long> {

  List<PricePackage> findAllByOrderByCodeAsc();

  List<PricePackage> findAllByActiveTrueOrderByKindAscNameAsc();
}
