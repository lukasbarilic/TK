package sk.therasuite.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import sk.therasuite.catalog.application.CatalogViews.RoomCategoryView;
import sk.therasuite.catalog.application.RoomCategoryAdminService;
import sk.therasuite.catalog.application.RoomCategoryAdminService.CreateRoomCategoryCommand;
import sk.therasuite.catalog.application.RoomCategoryAdminService.PatchRoomCategoryCommand;
import sk.therasuite.catalog.infrastructure.BaseCategory;
import sk.therasuite.catalog.infrastructure.BaseCategoryRepository;
import sk.therasuite.catalog.infrastructure.CentreRepository;
import sk.therasuite.catalog.infrastructure.RoomCategory;
import sk.therasuite.catalog.infrastructure.RoomCategoryRepository;
import sk.therasuite.catalog.infrastructure.RoomRepository;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.shared.application.ApiException;

class RoomCategoryAdminServiceTest {

  private final RoomCategoryRepository categories = mock(RoomCategoryRepository.class);
  private final BaseCategoryRepository bases = mock(BaseCategoryRepository.class);
  private final CentreRepository centres = mock(CentreRepository.class);
  private final RoomRepository rooms = mock(RoomRepository.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private RoomCategoryAdminService service;

  @BeforeEach
  void setUp() {
    service = new RoomCategoryAdminService(categories, bases, centres, rooms, permissions);
    when(permissions.hasAny(Permissions.ROOM_CATEGORY_EDIT)).thenReturn(true);
    when(centres.existsById(1L)).thenReturn(true);
    BaseCategory base = mock(BaseCategory.class);
    when(base.isActive()).thenReturn(true);
    when(bases.findById(2L)).thenReturn(Optional.of(base));
    when(categories.saveAndFlush(any(RoomCategory.class))).thenAnswer(i -> i.getArgument(0));
  }

  private static CreateRoomCategoryCommand create(String code) {
    return new CreateRoomCategoryCommand(1L, 2L, code, " Ukážková ", 2);
  }

  private static ApiException thrown(Runnable r) {
    return (ApiException) assertThatThrownBy(r::run).isInstanceOf(ApiException.class).actual();
  }

  @Test
  void createsCategoryAndStripsName() {
    when(categories.findByCentreIdAndCodeIgnoreCase(1L, "UKAZ")).thenReturn(Optional.empty());
    RoomCategoryView view = service.create(create("UKAZ"));
    assertThat(view.code()).isEqualTo("UKAZ");
    assertThat(view.name()).isEqualTo("Ukážková");
    assertThat(view.active()).isTrue();
  }

  @Test
  void duplicateCodeIsConflict() {
    RoomCategory existing = mock(RoomCategory.class);
    when(existing.getId()).thenReturn(7L);
    when(categories.findByCentreIdAndCodeIgnoreCase(1L, "UKAZ")).thenReturn(Optional.of(existing));
    ApiException e = thrown(() -> service.create(create("UKAZ")));
    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    verify(categories, never()).saveAndFlush(any());
  }

  @Test
  void withoutPermissionIsForbidden() {
    when(permissions.hasAny(Permissions.ROOM_CATEGORY_EDIT)).thenReturn(false);
    assertThatThrownBy(() -> service.create(create("UKAZ")))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void catalogEditAloneIsEnough() {
    when(permissions.hasAny(Permissions.ROOM_CATEGORY_EDIT)).thenReturn(false);
    when(permissions.hasAny(Permissions.CATALOG_EDIT)).thenReturn(true);
    when(categories.findByCentreIdAndCodeIgnoreCase(1L, "UKAZ")).thenReturn(Optional.empty());
    assertThat(service.create(create("UKAZ")).code()).isEqualTo("UKAZ");
  }

  @Test
  void bedCountChangeOfUsedCategoryIsConflict() {
    RoomCategory c = new RoomCategory(1L, 2L, "UKAZ", "X", 2);
    when(categories.findById(5L)).thenReturn(Optional.of(c));
    when(rooms.existsByCategoryIdOrSecondaryCategoryId(any(), any())).thenReturn(true);
    ApiException e =
        thrown(() -> service.update(5L, new PatchRoomCategoryCommand(null, null, 3, null, null)));
    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(c.getBedCount()).isEqualTo(2);
  }

  @Test
  void deactivatesUsedCategoryAndKeepsSameBedCount() {
    RoomCategory c = new RoomCategory(1L, 2L, "UKAZ", "X", 2);
    when(categories.findById(5L)).thenReturn(Optional.of(c));
    when(rooms.existsByCategoryIdOrSecondaryCategoryId(any(), any())).thenReturn(true);
    RoomCategoryView view =
        service.update(5L, new PatchRoomCategoryCommand(null, null, 2, false, null));
    assertThat(view.active()).isFalse();
    assertThat(view.bedCount()).isEqualTo(2);
  }

  @Test
  void renameToOwnCodeInOtherCaseIsAllowed() {
    RoomCategory c = new RoomCategory(1L, 2L, "UKAZ", "X", 2);
    when(categories.findById(5L)).thenReturn(Optional.of(c));
    assertThat(service.update(5L, new PatchRoomCategoryCommand("UKAZ", "Nový", null, null, null)).name())
        .isEqualTo("Nový");
  }

  @Test
  void staleVersionIsConflictAndMissingIsNotFound() {
    RoomCategory c = new RoomCategory(1L, 2L, "UKAZ", "X", 2);
    when(categories.findById(5L)).thenReturn(Optional.of(c));
    assertThat(
            thrown(() -> service.update(5L, new PatchRoomCategoryCommand(null, "Y", null, null, 9L)))
                .getStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(
            thrown(() -> service.update(6L, new PatchRoomCategoryCommand(null, "Y", null, null, null)))
                .getStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }
}
