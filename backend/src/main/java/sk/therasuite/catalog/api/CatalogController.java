package sk.therasuite.catalog.api;

import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sk.therasuite.catalog.application.CatalogService;
import sk.therasuite.catalog.application.CatalogViews.BaseCategoryView;
import sk.therasuite.catalog.application.CatalogViews.BuildingView;
import sk.therasuite.catalog.application.CatalogViews.CentreView;
import sk.therasuite.catalog.application.CatalogViews.PayerView;
import sk.therasuite.catalog.application.CatalogViews.ReceptionView;
import sk.therasuite.catalog.application.CatalogViews.RoomCategoryView;
import sk.therasuite.catalog.application.CatalogViews.RoomView;
import sk.therasuite.catalog.application.RoomCategoryAdminService;
import sk.therasuite.catalog.application.RoomCategoryAdminService.CreateRoomCategoryCommand;
import sk.therasuite.catalog.application.RoomCategoryAdminService.PatchRoomCategoryCommand;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.shared.api.ConditionalGet;

/** Čítacie endpointy katalógu (vyžadujú PLAN_VIEW; kategórie izieb a platitelia aj PRICE_VIEW/PRICE_LIST_EDIT). */
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

  private final CatalogService service;
  private final PermissionChecker permissions;
  private final RoomCategoryAdminService admin;

  public CatalogController(
      CatalogService service, PermissionChecker permissions, RoomCategoryAdminService admin) {
    this.admin = admin;
    this.service = service;
    this.permissions = permissions;
  }

  @GetMapping("/centres")
  public ResponseEntity<List<CentreView>> centres(
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    permissions.require(Permissions.PLAN_VIEW);
    return conditional(ifNoneMatch, service.centres());
  }

  @GetMapping("/receptions")
  public ResponseEntity<List<ReceptionView>> receptions(
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    permissions.require(Permissions.PLAN_VIEW);
    return conditional(ifNoneMatch, service.receptions());
  }

  @GetMapping("/buildings")
  public ResponseEntity<List<BuildingView>> buildings(
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    permissions.require(Permissions.PLAN_VIEW);
    return conditional(ifNoneMatch, service.buildings());
  }

  @GetMapping("/rooms")
  public ResponseEntity<List<RoomView>> rooms(
      @RequestParam(required = false) Long buildingId,
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    permissions.require(Permissions.PLAN_VIEW);
    return conditional(ifNoneMatch, service.rooms(buildingId));
  }

  @GetMapping("/rooms/{id}")
  public ResponseEntity<RoomView> room(
      @PathVariable Long id,
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    permissions.require(Permissions.PLAN_VIEW);
    return service
        .room(id)
        .map(room -> conditional(ifNoneMatch, room))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @GetMapping("/room-categories")
  public ResponseEntity<List<RoomCategoryView>> roomCategories(
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    if (!permissions.hasAny(Permissions.ROOM_CATEGORY_EDIT)) {
      requirePlanOrPriceView();
    }
    return conditional(ifNoneMatch, service.roomCategories());
  }

  @PostMapping("/room-categories")
  @ResponseStatus(HttpStatus.CREATED)
  public RoomCategoryView createRoomCategory(@Valid @RequestBody CreateRoomCategoryCommand body) {
    return admin.create(body);
  }

  @PatchMapping("/room-categories/{id}")
  public RoomCategoryView updateRoomCategory(
      @PathVariable long id, @Valid @RequestBody PatchRoomCategoryCommand body) {
    return admin.update(id, body);
  }

  /** Aktívne základné kategórie pre výber pri zakladaní kategórie izieb. */
  @GetMapping("/base-categories")
  public ResponseEntity<List<BaseCategoryView>> baseCategories(
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    admin.requireEdit();
    return conditional(ifNoneMatch, service.baseCategories());
  }

  @GetMapping("/payers")
  public ResponseEntity<List<PayerView>> payers(
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
    requirePlanOrPriceView();
    return conditional(ifNoneMatch, service.payers());
  }

  /** Číselníky potrebné aj pri cenotvorbe: stačí PLAN_VIEW, PRICE_VIEW alebo PRICE_LIST_EDIT. */
  private void requirePlanOrPriceView() {
    if (!permissions.hasAny(Permissions.PLAN_VIEW)
        && !permissions.hasAny(Permissions.PRICE_VIEW)
        && !permissions.hasAny(Permissions.PRICE_LIST_EDIT)) {
      throw new AccessDeniedException("Chýba oprávnenie PLAN_VIEW, PRICE_VIEW ani PRICE_LIST_EDIT");
    }
  }

  /** ETag je odtlačok obsahu (záznamy majú deterministický toString); číselníky sú v cache. */
  private static <T> ResponseEntity<T> conditional(String ifNoneMatch, T value) {
    return ConditionalGet.respond(ifNoneMatch, ConditionalGet.etag(value), () -> value);
  }
}
