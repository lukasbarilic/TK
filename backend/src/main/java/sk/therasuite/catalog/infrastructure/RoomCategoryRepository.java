package sk.therasuite.catalog.infrastructure;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomCategoryRepository extends JpaRepository<RoomCategory, Long> {

  Optional<RoomCategory> findByCentreIdAndCodeIgnoreCase(Long centreId, String code);
}
