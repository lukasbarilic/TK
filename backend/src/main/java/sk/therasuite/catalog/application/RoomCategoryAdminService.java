package sk.therasuite.catalog.application;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.catalog.application.CatalogViews.RoomCategoryView;
import sk.therasuite.catalog.infrastructure.BaseCategory;
import sk.therasuite.catalog.infrastructure.BaseCategoryRepository;
import sk.therasuite.catalog.infrastructure.CentreRepository;
import sk.therasuite.catalog.infrastructure.RoomCategory;
import sk.therasuite.catalog.infrastructure.RoomCategoryRepository;
import sk.therasuite.catalog.infrastructure.RoomRepository;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.application.ApiException;
import sk.therasuite.shared.application.CacheConfig;

/**
 * Správa kategórií izieb (TK-71): zakladanie a úprava; bez mazania, zrušenie = deaktivácia. Zmeny
 * idú cez entity, takže audit zapíše hodnoty pred a po.
 */
@Service
public class RoomCategoryAdminService {

  private static final String CODE_PATTERN = "[A-Z0-9_]{1,30}";
  private static final String CODE_MESSAGE = "Kód môže obsahovať len A-Z, 0-9 a _ (1 až 30 znakov).";

  public record CreateRoomCategoryCommand(
      @NotNull Long centreId,
      @NotNull Long baseCategoryId,
      @NotNull @Pattern(regexp = CODE_PATTERN, message = CODE_MESSAGE) String code,
      @NotBlank @Size(max = 200) String name,
      @NotNull @Min(1) Integer bedCount) {}

  /** Čiastočná zmena; neuvedené pole ostáva. {@code version} (voliteľná) chráni pred súbehom. */
  public record PatchRoomCategoryCommand(
      @Pattern(regexp = CODE_PATTERN, message = CODE_MESSAGE) String code,
      @Size(min = 1, max = 200) String name,
      @Min(1) Integer bedCount,
      Boolean active,
      Long version) {}

  private final RoomCategoryRepository categories;
  private final BaseCategoryRepository baseCategories;
  private final CentreRepository centres;
  private final RoomRepository rooms;
  private final PermissionChecker permissions;

  public RoomCategoryAdminService(
      RoomCategoryRepository categories,
      BaseCategoryRepository baseCategories,
      CentreRepository centres,
      RoomRepository rooms,
      PermissionChecker permissions) {
    this.categories = categories;
    this.baseCategories = baseCategories;
    this.centres = centres;
    this.rooms = rooms;
    this.permissions = permissions;
  }

  /** Stačí ROOM_CATEGORY_EDIT alebo CATALOG_EDIT. */
  public void requireEdit() {
    if (!permissions.hasAny(Permissions.ROOM_CATEGORY_EDIT)
        && !permissions.hasAny(Permissions.CATALOG_EDIT)) {
      throw new AccessDeniedException("Chýba oprávnenie ROOM_CATEGORY_EDIT ani CATALOG_EDIT");
    }
  }

  @AuditedOperation(operation = "ROOM_CATEGORY_CREATE")
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.CATALOG, allEntries = true)
  public RoomCategoryView create(CreateRoomCategoryCommand cmd) {
    requireEdit();
    if (!centres.existsById(cmd.centreId())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Stredisko neexistuje.");
    }
    BaseCategory base = baseCategories.findById(cmd.baseCategoryId()).orElse(null);
    if (base == null || !base.isActive()) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Základná kategória neexistuje.");
    }
    requireFreeCode(cmd.centreId(), cmd.code(), null);
    RoomCategory saved =
        save(
            new RoomCategory(
                cmd.centreId(),
                cmd.baseCategoryId(),
                cmd.code(),
                cmd.name().strip(),
                cmd.bedCount()),
            cmd.code());
    return CatalogViewMapper.view(saved);
  }

  @AuditedOperation(operation = "ROOM_CATEGORY_UPDATE")
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.CATALOG, allEntries = true)
  public RoomCategoryView update(long id, PatchRoomCategoryCommand cmd) {
    requireEdit();
    RoomCategory c =
        categories
            .findById(id)
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND, "NOT_FOUND", "Kategória izieb neexistuje."));
    if (cmd.version() != null && cmd.version() != c.getVersion()) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "CONFLICT",
          "Záznam medzitým zmenil iný používateľ. Načítajte ho znova.");
    }
    String code = cmd.code() == null ? c.getCode() : cmd.code();
    int bedCount = cmd.bedCount() == null ? c.getBedCount() : cmd.bedCount();
    if (!code.equalsIgnoreCase(c.getCode())) {
      requireFreeCode(c.getCentreId(), code, c.getId());
    }
    if (bedCount != c.getBedCount()
        && rooms.existsByCategoryIdOrSecondaryCategoryId(c.getId(), c.getId())) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "ROOM_CATEGORY_IN_USE",
          "Kategóriu používajú izby, počet lôžok sa nedá zmeniť.");
    }
    c.apply(
        code,
        cmd.name() == null ? c.getName() : cmd.name().strip(),
        bedCount,
        cmd.active() == null ? c.isActive() : cmd.active());
    return CatalogViewMapper.view(save(c, code));
  }

  private RoomCategory save(RoomCategory c, String code) {
    try {
      return categories.saveAndFlush(c);
    } catch (DataIntegrityViolationException e) {
      throw duplicate(code);
    }
  }

  private void requireFreeCode(Long centreId, String code, Long selfId) {
    categories
        .findByCentreIdAndCodeIgnoreCase(centreId, code)
        .filter(other -> !other.getId().equals(selfId))
        .ifPresent(
            other -> {
              throw duplicate(code);
            });
  }

  private static ApiException duplicate(String code) {
    return new ApiException(
        HttpStatus.CONFLICT,
        "ROOM_CATEGORY_CODE_DUPLICATE",
        "Kategória s kódom " + code + " v tomto stredisku už existuje.");
  }
}
