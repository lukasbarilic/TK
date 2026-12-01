package sk.therasuite.pricing.application;

import static sk.therasuite.pricing.application.AdminSupport.invalid;
import static sk.therasuite.pricing.application.AdminSupport.notFound;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.DiscountRepository;
import sk.therasuite.pricing.infrastructure.DiscountTargetRepository;
import sk.therasuite.pricing.infrastructure.ModifierRepository;
import sk.therasuite.pricing.infrastructure.OccupancyModifier;
import sk.therasuite.pricing.infrastructure.PackageItem;
import sk.therasuite.pricing.infrastructure.PackageItemRepository;
import sk.therasuite.pricing.infrastructure.PackageRepository;
import sk.therasuite.pricing.infrastructure.PriceDiscount;
import sk.therasuite.pricing.infrastructure.PriceDiscountTarget;
import sk.therasuite.pricing.infrastructure.PriceList;
import sk.therasuite.pricing.infrastructure.PriceListRepository;
import sk.therasuite.pricing.infrastructure.PricePackage;
import sk.therasuite.pricing.infrastructure.PriceRate;
import sk.therasuite.pricing.infrastructure.PriceSeason;
import sk.therasuite.pricing.infrastructure.PriceSurcharge;
import sk.therasuite.pricing.infrastructure.RateRepository;
import sk.therasuite.pricing.infrastructure.SeasonRepository;
import sk.therasuite.pricing.infrastructure.SurchargeRepository;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.application.ApiException;

/**
 * Správa cenníkov (docs/HLD-cenotvorba.md kap. 4 a 8): koncept sa upravuje, aktívny cenník sa
 * nemení (zmena = kópia). Zmeny idú cez entity, takže audit zapíše hodnoty pred a po.
 */
@Service
public class PriceListService {

  public record PriceListView(
      long id, String name, LocalDate validFrom, LocalDate validTo, String status, long version) {}

  public record CreateCommand(
      @NotBlank @Size(max = 200) String name, @NotNull LocalDate validFrom, LocalDate validTo) {}

  /** Čiastočná zmena; neuvedené pole ostáva nezmenené. */
  public record PatchCommand(
      @Size(min = 1, max = 200) String name, LocalDate validFrom, LocalDate validTo) {}

  private final PriceListRepository lists;
  private final SeasonRepository seasons;
  private final RateRepository rates;
  private final ModifierRepository modifiers;
  private final SurchargeRepository surcharges;
  private final DiscountRepository discounts;
  private final DiscountTargetRepository targets;
  private final PackageItemRepository items;
  private final PackageRepository packages;
  private final PermissionChecker permissions;

  public PriceListService(
      PriceListRepository lists,
      SeasonRepository seasons,
      RateRepository rates,
      ModifierRepository modifiers,
      SurchargeRepository surcharges,
      DiscountRepository discounts,
      DiscountTargetRepository targets,
      PackageItemRepository items,
      PackageRepository packages,
      PermissionChecker permissions) {
    this.lists = lists;
    this.seasons = seasons;
    this.rates = rates;
    this.modifiers = modifiers;
    this.surcharges = surcharges;
    this.discounts = discounts;
    this.targets = targets;
    this.items = items;
    this.packages = packages;
    this.permissions = permissions;
  }

  @Transactional(readOnly = true)
  public List<PriceListView> list() {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    return lists.findAllByOrderByValidFromDescIdDesc().stream()
        .map(PriceListService::view)
        .toList();
  }

  @Transactional(readOnly = true)
  public PriceListView get(long id) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    return view(find(id));
  }

  @AuditedOperation(operation = "PRICE_LIST_CREATE")
  @Transactional
  public PriceListView create(CreateCommand cmd) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    requireValidity(cmd.validFrom(), cmd.validTo());
    return view(lists.save(new PriceList(cmd.name().strip(), cmd.validFrom(), cmd.validTo())));
  }

  @AuditedOperation(operation = "PRICE_LIST_UPDATE")
  @Transactional
  public PriceListView update(long id, PatchCommand cmd) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceList list = find(id);
    requireDraft(list);
    String name = cmd.name() == null ? list.getName() : cmd.name().strip();
    LocalDate from = cmd.validFrom() == null ? list.getValidFrom() : cmd.validFrom();
    LocalDate to = cmd.validTo() == null ? list.getValidTo() : cmd.validTo();
    requireValidity(from, to);
    list.update(name, from, to);
    return view(lists.saveAndFlush(list));
  }

  /**
   * Hlboká kópia cenníka (sezóny, sadzby, úpravy osôb, príplatky, zľavy a ich ciele) ako koncept.
   */
  @AuditedOperation(operation = "PRICE_LIST_COPY")
  @Transactional
  public PriceListView copy(long id) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceList source = find(id);
    String name = source.getName() + " (kópia)";
    PriceList copy =
        lists.save(
            new PriceList(
                name.length() > 200 ? name.substring(0, 200) : name,
                source.getValidFrom(),
                source.getValidTo()));
    Map<Long, Long> seasonIds = new HashMap<>();
    for (PriceSeason s : seasons.findByPriceListIdOrderByDateFromAscIdAsc(id)) {
      PriceSeason c =
          seasons.save(
              new PriceSeason(
                  copy.getId(),
                  s.getCode(),
                  s.getName(),
                  s.getDateFrom(),
                  s.getDateTo(),
                  s.getPriority()));
      seasonIds.put(s.getId(), c.getId());
    }
    if (!seasonIds.isEmpty()) {
      for (PriceRate r : rates.findByPriceSeasonIdInOrderById(seasonIds.keySet())) {
        rates.save(
            new PriceRate(
                seasonIds.get(r.getPriceSeasonId()),
                r.getRoomCategoryId(),
                r.getPackageId(),
                r.getOccupancy(),
                r.getAmount(),
                r.getExtraBedAmount(),
                r.getUnit(),
                r.getNights(),
                r.getVatRate()));
      }
    }
    for (OccupancyModifier m : modifiers.findByPriceListIdOrderById(id)) {
      modifiers.save(
          new OccupancyModifier(
              copy.getId(),
              m.getRoomCategoryId(),
              m.getPersonOrder(),
              m.getAgeGroupCode(),
              m.getBedType(),
              m.getKind(),
              m.getValue(),
              m.getPriority()));
    }
    for (PriceSurcharge s : surcharges.findByPriceListIdOrderById(id)) {
      surcharges.save(
          new PriceSurcharge(
              copy.getId(),
              s.getCode(),
              s.getType(),
              s.getAmount(),
              s.getAmountKind(),
              s.getVatRate()));
    }
    List<PriceDiscount> sourceDiscounts = discounts.findByPriceListIdOrderById(id);
    Map<Long, Long> discountIds = new HashMap<>();
    for (PriceDiscount d : sourceDiscounts) {
      PriceDiscount c =
          discounts.save(
              new PriceDiscount(
                  copy.getId(),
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
                  d.getValidTo()));
      discountIds.put(d.getId(), c.getId());
    }
    if (!discountIds.isEmpty()) {
      for (PriceDiscountTarget t : targets.findByPriceDiscountIdInOrderById(discountIds.keySet())) {
        targets.save(
            new PriceDiscountTarget(discountIds.get(t.getPriceDiscountId()), t.getPackageId()));
      }
    }
    return view(copy);
  }

  /**
   * Aktivuje koncept po kontrole úplnosti sadzieb, prekrytia s aktívnymi cenníkmi a nezáporného
   * zvyšku ceny balíkov. Pri chybe vráti 409 so zoznamom problémov v poli {@code problems}.
   */
  @AuditedOperation(operation = "PRICE_LIST_ACTIVATE")
  @Transactional
  public PriceListView activate(long id) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceList list = find(id);
    requireDraft(list);
    List<PriceSeason> listSeasons = seasons.findByPriceListIdOrderByDateFromAscIdAsc(id);
    List<PriceRate> listRates =
        listSeasons.isEmpty()
            ? List.of()
            : rates.findByPriceSeasonIdInOrderById(
                listSeasons.stream().map(PriceSeason::getId).toList());

    fail(
        "PRICE_LIST_INCOMPLETE",
        "Cenník nemožno aktivovať, sadzby nie sú úplné.",
        PriceListActivationCheck.completeness(list, listSeasons, listRates));
    fail(
        "PRICE_LIST_OVERLAP",
        "Cenník nemožno aktivovať, prekrýva sa s aktívnym cenníkom.",
        PriceListActivationCheck.overlaps(list, lists.findByStatus(PriceList.ACTIVE)));

    List<Long> packageIds =
        listRates.stream().map(PriceRate::getPackageId).filter(p -> p != null).distinct().toList();
    Map<Long, List<PackageItem>> itemsByPackage = new HashMap<>();
    Map<Long, String> codes = new HashMap<>();
    for (PricePackage p : packages.findAllById(packageIds)) {
      codes.put(p.getId(), p.getCode());
      itemsByPackage.put(p.getId(), items.findByPackageIdOrderById(p.getId()));
    }
    fail(
        "PRICE_LIST_PACKAGE_BREAKDOWN",
        "Cenník nemožno aktivovať, rozpis služieb balíka presahuje jeho cenu.",
        PriceListActivationCheck.packageBreakdown(listRates, itemsByPackage, codes));

    list.activate();
    return view(lists.saveAndFlush(list));
  }

  @AuditedOperation(operation = "PRICE_LIST_ARCHIVE")
  @Transactional
  public PriceListView archive(long id) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PriceList list = find(id);
    if (PriceList.ARCHIVED.equals(list.getStatus())) {
      throw new ApiException(
          HttpStatus.CONFLICT, "PRICE_LIST_ARCHIVED", "Cenník je už archivovaný.");
    }
    list.archive();
    return view(lists.saveAndFlush(list));
  }

  private PriceList find(long id) {
    return lists.findById(id).orElseThrow(() -> notFound("Cenník neexistuje."));
  }

  /** Aktívny a archivovaný cenník sa nemení; zmena = kópia (HLD kap. 4). */
  static void requireDraft(PriceList list) {
    if (!list.isDraft()) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "PRICE_LIST_NOT_EDITABLE",
          "Cenník „"
              + list.getName()
              + "“ nie je koncept a nemožno ho meniť. Vytvorte jeho kópiu.");
    }
  }

  private static void requireValidity(LocalDate from, LocalDate to) {
    if (to != null && !to.isAfter(from)) {
      throw invalid("Koniec platnosti cenníka musí byť po jeho začiatku.");
    }
  }

  private static void fail(String code, String message, List<String> problems) {
    if (!problems.isEmpty()) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          code,
          message + " " + problems.stream().collect(Collectors.joining(" ")),
          Map.of("problems", new ArrayList<>(problems)));
    }
  }

  private static PriceListView view(PriceList l) {
    return new PriceListView(
        l.getId(), l.getName(), l.getValidFrom(), l.getValidTo(), l.getStatus(), l.getVersion());
  }
}
