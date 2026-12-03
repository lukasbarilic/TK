package sk.therasuite.catalog.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomRepository extends JpaRepository<Room, Long> {

  boolean existsByCategoryIdOrSecondaryCategoryId(Long categoryId, Long secondaryCategoryId);

  List<Room> findByBuildingIdOrderByNumber(Long buildingId);
}
