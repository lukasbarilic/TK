package sk.therasuite.pricing.application;

import static sk.therasuite.pricing.application.AdminSupport.blankToNull;
import static sk.therasuite.pricing.application.AdminSupport.invalid;
import static sk.therasuite.pricing.application.AdminSupport.notFound;
import static sk.therasuite.pricing.application.AdminSupport.requireUnique;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.AgeGroup;
import sk.therasuite.pricing.infrastructure.AgeGroupRepository;
import sk.therasuite.pricing.infrastructure.DiscountRepository;
import sk.therasuite.pricing.infrastructure.DiscountTargetRepository;
import sk.therasuite.pricing.infrastructure.ModifierRepository;
import sk.therasuite.pricing.infrastructure.OccupancyModifier;
import sk.therasuite.pricing.infrastructure.PackageRepository;
import sk.therasuite.pricing.infrastructure.PriceDiscount;
import sk.therasuite.pricing.infrastructure.PriceDiscountTarget;
import sk.therasuite.pricing.infrastructure.PriceList;
import sk.therasuite.pricing.infrastructure.PriceListRepository;
import sk.therasuite.pricing.infrastructure.PriceRate;
import sk.therasuite.pricing.infrastructure.PriceSeason;
import sk.therasuite.pricing.infrastructure.PriceSurcharge;
import sk.therasuite.pricing.infrastructure.PricingAdminQueries;
import sk.therasuite.pricing.infrastructure.RateRepository;
import sk.therasuite.pricing.infrastructure.SeasonRepository;
import sk.therasuite.pricing.infrastructure.SurchargeRepository;
import sk.therasuite.shared.AuditedOperation;

/**
 * Obsah cenníka: sezóny, sadzby, úpravy osôb, príplatky a zľavy (docs/HLD-cenotvorba.md kap. 4 a
 * 8). {@code PUT} nahradí celý zoznam (položka s {@code id} sa upraví, bez {@code id} sa založí,
 * neuvedené sa zmažú); povolený je len pri koncepte cenníka.
 */
@Service
public class PriceListContentService {

  private static final String DECIMAL_MAX = "9999999999.99";

  public record SeasonView(
      long id, String code, String name, LocalDate dateFrom, LocalDate dateTo, int priority) {}

  public record SeasonCommand(
      Long id,
      @NotBlank @Size(max = 30) String code,
      @NotBlank @Size(max = 200) String name,
      @NotNull LocalDate dateFrom,
      @NotNull LocalDate dateTo,
      Integer priority) {}

  public record RateView(
      long id,
      long seasonId,
      long roomCategoryId,
      Long packageId,
      Integer occupancy,
      BigDecimal amount,
      BigDecimal extraBedAmount,
      String unit,
      Integer nights,
      BigDecimal vatRate) {}

  public record RateCommand(
      Long id,
      @NotNull Long seasonId,
      @NotNull Long roomCategoryId,
      Long packageId,
      @Min(1) Integer occupancy,
      @NotNull @DecimalMin("0") @DecimalMax(DECIMAL_MAX) BigDecimal amount,
      @DecimalMin("0") @DecimalMax(DECIMAL_MAX) BigDecimal extraBedAmount,
      @NotNull @Pattern(regexp = "PER_NIGHT|PER_STAY") String unit,
      @Min(1) Integer nights,
      @NotNull @DecimalMin("0") @DecimalMax("999.99") BigDecimal vatRate) {}

  public record ModifierView(
      long id,
      Long roomCategoryId,
      Integer personOrder,
      String ageGroupCode,
      String bedType,
      String kind,
      BigDecimal value,
      int priority) {}

  public record ModifierCommand(
      Long id,
      Long roomCategoryId,
      @Min(1) Integer personOrder,
      @Size(max = 30) String ageGroupCode,
      @Pattern(regexp = "REGULAR|EXTRA") String bedType,
      @NotNull @Pattern(regexp = "FIXED_PRICE|PERCENT|AMOUNT") String kind,
      @NotNull @DecimalMin("-9999999999.99") @DecimalMax(DECIMAL_MAX) BigDecimal value,
      Integer priority) {}

  public record SurchargeView(
      long id,
      String code,
      String type,
      BigDecimal amount,
      String amountKind,
      BigDecimal vatRate) {}

  public record SurchargeCommand(
      Long id,
      @NotBlank @Size(max = 30) String code,
      @NotNull @Pattern(regexp = "EXTRA_BED|EARLY_CHECK_IN|LATE_CHECK_OUT") String type,
      @NotNull @DecimalMin("0") @DecimalMax(DECIMAL_MAX) BigDecimal amount,
      @NotNull @Pattern(regexp = "PER_NIGHT|PER_STAY|PERCENT") String amountKind,
      @NotNull @DecimalMin("0") @DecimalMax("999.99") BigDecimal vatRate) {}

  public record DiscountView(
      long id,
      String code,
      String type,
      BigDecimal percent,
      BigDecimal amount,
      Integer minNights,
      Integer minDaysBefore,
      String ageGroupCode,
      String promoCode,
      boolean appliesToFixedStay,
      int priority,
      LocalDate validFrom,
      LocalDate validTo,
      List<Long> packageIds,
      boolean plainAccommodation) {}

  /**
   * Zľava s cieľmi: {@code packageIds} a {@code plainAccommodation} (bežné ubytovanie bez balíka).
   */
  public record DiscountCommand(
      Long id,
      @NotBlank @Size(max = 30) String code,
      @NotNull @Pattern(regexp = "LENGTH|EARLY_BOOKING|SENIOR|PROMO") String type,
      @DecimalMin("0") @DecimalMax("100") BigDecimal percent,
      @DecimalMin("0") @DecimalMax(DECIMAL_MAX) BigDecimal amount,
      @Min(1) Integer minNights,
      @Min(0) Integer minDaysBefore,
      @Size(max = 30) String ageGroupCode,
      @Size(max = 50) String promoCode,
      Boolean appliesToFixedStay,
      Integer priority,
      LocalDate validFrom,
      LocalDate validTo,
      List<@NotNull Long> packageIds,
      Boolean plainAccommodation) {}

  private final PriceListRepository lists;
  private final SeasonRepository seasons;
  private final RateRepository rates;
  private final ModifierRepository modifiers;
  private final SurchargeRepository surcharges;
  private final DiscountRepository discounts;
  private final DiscountTargetRepository targets;
  private final PackageRepository packages;
  private final AgeGroupRepository ageGroups;
  private final PricingAdminQueries queries;
  private final PermissionChecker permissions;

  public PriceListContentService(
      PriceListRepository lists,
      SeasonRepository seasons,
      RateRepository rates,
      ModifierRepository modifiers,
      SurchargeRepository surcharges,
      DiscountRepository discounts,
      DiscountTargetRepository targets,
      PackageRepository packages,
      AgeGroupRepository ageGroups,
      PricingAdminQueries queries,
      PermissionChecker permissions) {
    this.lists = lists;
    this.seasons = seasons;
    this.rates = rates;
    this.modifiers = modifiers;
    this.surcharges = surcharges;
    this.discounts = discounts;
    this.targets = targets;
    this.packages = packages;
    this.ageGroups = ageGroups;
    this.queries = queries;
    this.permissions = permissions;
  }

  // ------------------------------------------------------------------ sezóny

  @Transactional(readOnly = true)
  public List<SeasonView> seasons(long listId) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    find(listId);
    return seasons.findByPriceListIdOrderByDateFromAscIdAsc(listId).stream()
        .map(PriceListContentService::view)
        .toList();
  }

  @AuditedOperation(operation = "PRICE_SEASONS_EDIT")
  @Transactional
  public List<SeasonView> putSeasons(long listId, List<SeasonCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceListService.requireDraft(find(listId));
    for (SeasonCommand c : cmds) {
      if (!c.dateFrom().isBefore(c.dateTo())) {
        throw invalid("Sezóna " + c.code() + ": začiatok musí byť pred koncom.");
      }
    }
    requireUnique(cmds, c -> c.code().strip(), "Kód sezóny");
    Set<Long> removedIds = new HashSet<>();
    List<PriceSeason> existing = seasons.findByPriceListIdOrderByDateFromAscIdAsc(listId);
    Set<Long> keptIds = cmds.stream().map(SeasonCommand::id).collect(Collectors.toSet());
    existing.stream()
        .filter(s -> !keptIds.contains(s.getId()))
        .forEach(s -> removedIds.add(s.getId()));
    if (!removedIds.isEmpty() && !rates.findByPriceSeasonIdInOrderById(removedIds).isEmpty()) {
      rates.deleteAll(rates.findByPriceSeasonIdInOrderById(removedIds));
      rates.flush();
    }
    return AdminSupport.sync(
            existing,
            cmds,
            SeasonCommand::id,
            c ->
                new PriceSeason(
                    listId,
                    c.code().strip(),
                    c.name().strip(),
                    c.dateFrom(),
                    c.dateTo(),
                    priority(c.priority())),
            (e, c) ->
                e.apply(
                    listId,
                    c.code().strip(),
                    c.name().strip(),
                    c.dateFrom(),
                    c.dateTo(),
                    priority(c.priority())),
            seasons)
        .stream()
        .map(PriceListContentService::view)
        .toList();
  }

  // ------------------------------------------------------------------ sadzby

  @Transactional(readOnly = true)
  public List<RateView> rates(long listId) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    find(listId);
    return listRates(listId).stream().map(PriceListContentService::view).toList();
  }

  @AuditedOperation(operation = "PRICE_RATES_EDIT")
  @Transactional
  public List<RateView> putRates(long listId, List<RateCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceListService.requireDraft(find(listId));
    Set<Long> seasonIds =
        seasons.findByPriceListIdOrderByDateFromAscIdAsc(listId).stream()
            .map(PriceSeason::getId)
            .collect(Collectors.toSet());
    Set<Long> knownPackages = new HashSet<>();
    for (RateCommand c : cmds) {
      if (!seasonIds.contains(c.seasonId())) {
        throw invalid("Sezóna " + c.seasonId() + " nepatrí do tohto cenníka.");
      }
      if (!queries.roomCategoryExists(c.roomCategoryId())) {
        throw invalid("Kategória izby " + c.roomCategoryId() + " neexistuje.");
      }
      if (c.packageId() != null
          && knownPackages.add(c.packageId())
          && !packages.existsById(c.packageId())) {
        throw invalid("Balík " + c.packageId() + " neexistuje.");
      }
      if ("PER_STAY".equals(c.unit()) && c.nights() == null) {
        throw invalid("Sadzba za pobyt musí mať počet nocí.");
      }
    }
    requireUnique(
        cmds,
        c ->
            List.of(
                c.seasonId(),
                c.roomCategoryId(),
                String.valueOf(c.packageId()),
                String.valueOf(c.occupancy()),
                c.unit()),
        "Sadzba (sezóna, kategória, balík, obsadenosť, jednotka)");
    return AdminSupport.sync(
            listRates(listId),
            cmds,
            RateCommand::id,
            c ->
                new PriceRate(
                    c.seasonId(),
                    c.roomCategoryId(),
                    c.packageId(),
                    c.occupancy(),
                    c.amount(),
                    c.extraBedAmount(),
                    c.unit(),
                    c.nights(),
                    c.vatRate()),
            (e, c) ->
                e.apply(
                    c.seasonId(),
                    c.roomCategoryId(),
                    c.packageId(),
                    c.occupancy(),
                    c.amount(),
                    c.extraBedAmount(),
                    c.unit(),
                    c.nights(),
                    c.vatRate()),
            rates)
        .stream()
        .map(PriceListContentService::view)
        .toList();
  }

  private List<PriceRate> listRates(long listId) {
    List<Long> ids =
        seasons.findByPriceListIdOrderByDateFromAscIdAsc(listId).stream()
            .map(PriceSeason::getId)
            .toList();
    return ids.isEmpty() ? List.of() : rates.findByPriceSeasonIdInOrderById(ids);
  }

  // ------------------------------------------------------------------ úpravy osôb

  @Transactional(readOnly = true)
  public List<ModifierView> modifiers(long listId) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    find(listId);
    return modifiers.findByPriceListIdOrderById(listId).stream()
        .map(PriceListContentService::view)
        .toList();
  }

  @AuditedOperation(operation = "PRICE_MODIFIERS_EDIT")
  @Transactional
  public List<ModifierView> putModifiers(long listId, List<ModifierCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceListService.requireDraft(find(listId));
    Set<String> groups = ageGroupCodes();
    for (ModifierCommand c : cmds) {
      if (c.roomCategoryId() != null && !queries.roomCategoryExists(c.roomCategoryId())) {
        throw invalid("Kategória izby " + c.roomCategoryId() + " neexistuje.");
      }
      requireAgeGroup(groups, blankToNull(c.ageGroupCode()));
      if ("PERCENT".equals(c.kind()) && c.value().compareTo(BigDecimal.valueOf(-100)) < 0) {
        throw invalid("Percentuálna úprava nemôže znížiť cenu o viac než 100 %.");
      }
      if ("FIXED_PRICE".equals(c.kind()) && c.value().signum() < 0) {
        throw invalid("Pevná cena osoby nemôže byť záporná.");
      }
    }
    return AdminSupport.sync(
            modifiers.findByPriceListIdOrderById(listId),
            cmds,
            ModifierCommand::id,
            c ->
                new OccupancyModifier(
                    listId,
                    c.roomCategoryId(),
                    c.personOrder(),
                    blankToNull(c.ageGroupCode()),
                    c.bedType(),
                    c.kind(),
                    c.value(),
                    priority(c.priority())),
            (e, c) ->
                e.apply(
                    listId,
                    c.roomCategoryId(),
                    c.personOrder(),
                    blankToNull(c.ageGroupCode()),
                    c.bedType(),
                    c.kind(),
                    c.value(),
                    priority(c.priority())),
            modifiers)
        .stream()
        .map(PriceListContentService::view)
        .toList();
  }

  // ------------------------------------------------------------------ príplatky

  @Transactional(readOnly = true)
  public List<SurchargeView> surcharges(long listId) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    find(listId);
    return surcharges.findByPriceListIdOrderById(listId).stream()
        .map(PriceListContentService::view)
        .toList();
  }

  @AuditedOperation(operation = "PRICE_SURCHARGES_EDIT")
  @Transactional
  public List<SurchargeView> putSurcharges(long listId, List<SurchargeCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceListService.requireDraft(find(listId));
    requireUnique(cmds, c -> c.code().strip(), "Kód príplatku");
    for (SurchargeCommand c : cmds) {
      if ("PERCENT".equals(c.amountKind()) && c.amount().compareTo(BigDecimal.valueOf(100)) > 0) {
        throw invalid("Príplatok " + c.code() + ": percento nemôže byť vyššie než 100.");
      }
    }
    return AdminSupport.sync(
            surcharges.findByPriceListIdOrderById(listId),
            cmds,
            SurchargeCommand::id,
            c ->
                new PriceSurcharge(
                    listId, c.code().strip(), c.type(), c.amount(), c.amountKind(), c.vatRate()),
            (e, c) ->
                e.apply(
                    listId, c.code().strip(), c.type(), c.amount(), c.amountKind(), c.vatRate()),
            surcharges)
        .stream()
        .map(PriceListContentService::view)
        .toList();
  }

  // ------------------------------------------------------------------ zľavy

  @Transactional(readOnly = true)
  public List<DiscountView> discounts(long listId) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    find(listId);
    return discountViews(discounts.findByPriceListIdOrderById(listId));
  }

  @AuditedOperation(operation = "PRICE_DISCOUNTS_EDIT")
  @Transactional
  public List<DiscountView> putDiscounts(long listId, List<DiscountCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceListService.requireDraft(find(listId));
    requireUnique(cmds, c -> c.code().strip(), "Kód zľavy");
    Set<String> groups = ageGroupCodes();
    for (DiscountCommand c : cmds) {
      if ((c.percent() == null) == (c.amount() == null)) {
        throw invalid("Zľava " + c.code() + ": zadajte buď percento, alebo sumu.");
      }
      if (c.validFrom() != null && c.validTo() != null && c.validTo().isBefore(c.validFrom())) {
        throw invalid("Zľava " + c.code() + ": koniec platnosti je pred začiatkom.");
      }
      requireAgeGroup(groups, blankToNull(c.ageGroupCode()));
      if (c.packageIds() != null) {
        for (Long packageId : c.packageIds()) {
          if (!packages.existsById(packageId)) {
            throw invalid("Balík " + packageId + " neexistuje.");
          }
        }
      }
    }
    List<PriceDiscount> existing = discounts.findByPriceListIdOrderById(listId);
    // ciele odstránených zliav sa zmažú pred zľavou (cudzí kľúč)
    Set<Long> keptIds = cmds.stream().map(DiscountCommand::id).collect(Collectors.toSet());
    List<Long> removed =
        existing.stream().map(PriceDiscount::getId).filter(id -> !keptIds.contains(id)).toList();
    if (!removed.isEmpty()) {
      targets.deleteAll(targets.findByPriceDiscountIdInOrderById(removed));
      targets.flush();
    }
    List<PriceDiscount> saved =
        AdminSupport.sync(
            existing,
            cmds,
            DiscountCommand::id,
            c ->
                new PriceDiscount(
                    listId,
                    c.code().strip(),
                    c.type(),
                    c.percent(),
                    c.amount(),
                    c.minNights(),
                    c.minDaysBefore(),
                    blankToNull(c.ageGroupCode()),
                    blankToNull(c.promoCode()),
                    Boolean.TRUE.equals(c.appliesToFixedStay()),
                    priority(c.priority()),
                    c.validFrom(),
                    c.validTo()),
            (e, c) ->
                e.apply(
                    listId,
                    c.code().strip(),
                    c.type(),
                    c.percent(),
                    c.amount(),
                    c.minNights(),
                    c.minDaysBefore(),
                    blankToNull(c.ageGroupCode()),
                    blankToNull(c.promoCode()),
                    Boolean.TRUE.equals(c.appliesToFixedStay()),
                    priority(c.priority()),
                    c.validFrom(),
                    c.validTo()),
            discounts);
    for (int i = 0; i < cmds.size(); i++) {
      syncTargets(saved.get(i), cmds.get(i));
    }
    targets.flush();
    return discountViews(saved);
  }

  /** Zosúladí ciele zľavy so zoznamom balíkov a príznakom bežného ubytovania. */
  private void syncTargets(PriceDiscount discount, DiscountCommand cmd) {
    Set<Long> wanted = new HashSet<>(cmd.packageIds() == null ? List.of() : cmd.packageIds());
    List<PriceDiscountTarget> existing =
        targets.findByPriceDiscountIdInOrderById(List.of(discount.getId()));
    boolean wantPlain = Boolean.TRUE.equals(cmd.plainAccommodation());
    for (PriceDiscountTarget t : existing) {
      boolean keep = t.getPackageId() == null ? wantPlain : wanted.remove(t.getPackageId());
      if (t.getPackageId() == null) {
        wantPlain = false;
      }
      if (!keep) {
        targets.delete(t);
      }
    }
    if (wantPlain) {
      targets.save(new PriceDiscountTarget(discount.getId(), null));
    }
    wanted.forEach(p -> targets.save(new PriceDiscountTarget(discount.getId(), p)));
  }

  private List<DiscountView> discountViews(List<PriceDiscount> list) {
    Map<Long, List<PriceDiscountTarget>> byDiscount =
        list.isEmpty()
            ? Map.of()
            : targets
                .findByPriceDiscountIdInOrderById(list.stream().map(PriceDiscount::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(PriceDiscountTarget::getPriceDiscountId));
    return list.stream()
        .map(d -> {
          List<PriceDiscountTarget> ts = byDiscount.getOrDefault(d.getId(), List.of());
          return new DiscountView(
              d.getId(),
              d.getCode(),
              d.getType(),
              d.getPercent(),
              d.getAmount(),
              d.getMinNights(),
              d.getMinDaysBefore(),
              d.getAgeGroupCode(),
              d.getPromoCode(),
              d.isAppliesToFixedStay(),
              d.getPriority(),
              d.getValidFrom(),
              d.getValidTo(),
              ts.stream().map(PriceDiscountTarget::getPackageId).filter(p -> p != null).toList(),
              ts.stream().anyMatch(t -> t.getPackageId() == null));
        })
        .toList();
  }

  // ------------------------------------------------------------------ pomocné

  private PriceList find(long id) {
    return lists.findById(id).orElseThrow(() -> notFound("Cenník neexistuje."));
  }

  private Set<String> ageGroupCodes() {
    return ageGroups.findAll().stream().map(AgeGroup::getCode).collect(Collectors.toSet());
  }

  private static int priority(Integer value) {
    return value == null ? 0 : value;
  }

  private static void requireAgeGroup(Set<String> known, String code) {
    if (code != null && !known.contains(code)) {
      throw invalid("Veková skupina " + code + " neexistuje.");
    }
  }

  private static SeasonView view(PriceSeason s) {
    return new SeasonView(
        s.getId(), s.getCode(), s.getName(), s.getDateFrom(), s.getDateTo(), s.getPriority());
  }

  private static RateView view(PriceRate r) {
    return new RateView(
        r.getId(),
        r.getPriceSeasonId(),
        r.getRoomCategoryId(),
        r.getPackageId(),
        r.getOccupancy(),
        r.getAmount(),
        r.getExtraBedAmount(),
        r.getUnit(),
        r.getNights(),
        r.getVatRate());
  }

  private static ModifierView view(OccupancyModifier m) {
    return new ModifierView(
        m.getId(),
        m.getRoomCategoryId(),
        m.getPersonOrder(),
        m.getAgeGroupCode(),
        m.getBedType(),
        m.getKind(),
        m.getValue(),
        m.getPriority());
  }

  private static SurchargeView view(PriceSurcharge s) {
    return new SurchargeView(
        s.getId(), s.getCode(), s.getType(), s.getAmount(), s.getAmountKind(), s.getVatRate());
  }
}
