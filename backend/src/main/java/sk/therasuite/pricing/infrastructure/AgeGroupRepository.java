package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgeGroupRepository extends JpaRepository<AgeGroup, Long> {

  List<AgeGroup> findAllByOrderByAgeFromAscIdAsc();
}
