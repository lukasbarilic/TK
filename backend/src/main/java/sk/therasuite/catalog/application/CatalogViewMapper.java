package sk.therasuite.catalog.application;

import sk.therasuite.catalog.application.CatalogViews.RoomCategoryView;
import sk.therasuite.catalog.infrastructure.RoomCategory;

final class CatalogViewMapper {

  private CatalogViewMapper() {}

  static RoomCategoryView view(RoomCategory c) {
    return new RoomCategoryView(
        c.getId(),
        c.getCentreId(),
        c.getBaseCategoryId(),
        c.getCode(),
        c.getName(),
        c.getBedCount(),
        c.isActive(),
        c.getVersion());
  }
}
