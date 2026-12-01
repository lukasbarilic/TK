package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.application.PriceListService.PatchCommand;
import sk.therasuite.pricing.infrastructure.DiscountRepository;
import sk.therasuite.pricing.infrastructure.DiscountTargetRepository;
import sk.therasuite.pricing.infrastructure.ModifierRepository;
import sk.therasuite.pricing.infrastructure.PackageItemRepository;
import sk.therasuite.pricing.infrastructure.PackageRepository;
import sk.therasuite.pricing.infrastructure.PriceList;
import sk.therasuite.pricing.infrastructure.PriceListRepository;
import sk.therasuite.pricing.infrastructure.RateRepository;
import sk.therasuite.pricing.infrastructure.SeasonRepository;
import sk.therasuite.pricing.infrastructure.SurchargeRepository;
import sk.therasuite.shared.application.ApiException;

class PriceListServiceTest {

  private final PriceListRepository lists = mock(PriceListRepository.class);
  private final SeasonRepository seasons = mock(SeasonRepository.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private PriceListService service;

  @BeforeEach
  void setUp() {
    service =
        new PriceListService(
            lists,
            seasons,
            mock(RateRepository.class),
            mock(ModifierRepository.class),
            mock(SurchargeRepository.class),
            mock(DiscountRepository.class),
            mock(DiscountTargetRepository.class),
            mock(PackageItemRepository.class),
            mock(PackageRepository.class),
            permissions);
  }

  private static PriceList active() {
    PriceList list = new PriceList("Aktívny", LocalDate.of(2040, 1, 1), null);
    ReflectionTestUtils.setField(list, "id", 1L);
    list.activate();
    return list;
  }

  private static ApiException thrown(Runnable r) {
    return (ApiException) assertThatThrownBy(r::run).isInstanceOf(ApiException.class).actual();
  }

  @Test
  void missingPermissionStopsBeforeAnyWork() {
    doThrow(new AccessDeniedException("x")).when(permissions).require(Permissions.PRICE_LIST_EDIT);

    assertThatThrownBy(() -> service.update(1, new PatchCommand("Nový", null, null)))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.activate(1)).isInstanceOf(AccessDeniedException.class);
    verify(lists, never()).findById(any());
  }

  @Test
  void activeListCannotBeUpdatedOrActivated() {
    when(lists.findById(1L)).thenReturn(Optional.of(active()));

    ApiException update = thrown(() -> service.update(1, new PatchCommand("Nový", null, null)));
    assertThat(update.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(update.getCode()).isEqualTo("PRICE_LIST_NOT_EDITABLE");
    assertThat(thrown(() -> service.activate(1)).getCode()).isEqualTo("PRICE_LIST_NOT_EDITABLE");
    verify(lists, never()).saveAndFlush(any());
  }

  @Test
  void updateRejectsEndBeforeStart() {
    PriceList draft = new PriceList("Koncept", LocalDate.of(2040, 1, 1), null);
    when(lists.findById(2L)).thenReturn(Optional.of(draft));

    ApiException e =
        thrown(() -> service.update(2, new PatchCommand(null, null, LocalDate.of(2039, 1, 1))));

    assertThat(e.getCode()).isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void activationWithoutSeasonsFailsWithProblemList() {
    PriceList draft = new PriceList("Koncept", LocalDate.of(2040, 1, 1), null);
    ReflectionTestUtils.setField(draft, "id", 3L);
    when(lists.findById(3L)).thenReturn(Optional.of(draft));
    when(seasons.findByPriceListIdOrderByDateFromAscIdAsc(3L)).thenReturn(List.of());

    ApiException e = thrown(() -> service.activate(3));

    assertThat(e.getCode()).isEqualTo("PRICE_LIST_INCOMPLETE");
    assertThat(e.getExtensions()).containsKey("problems");
    assertThat(draft.getStatus()).isEqualTo("DRAFT");
  }
}
