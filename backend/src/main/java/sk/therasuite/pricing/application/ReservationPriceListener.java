package sk.therasuite.pricing.application;

import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import sk.therasuite.shared.application.ReservationChanged;

/**
 * Prepočet ceny tesne pred COMMIT transakcie zmeny karty. Na kartu beží najviac jeden prepočet v
 * transakcii (hromadné ubytovanie), lebo všetky zápisy pobytov sú v tom čase už hotové. Zmena na
 * inej karte prepočet nespustí: reaguje sa len na udalosť vlastnej karty.
 */
@Component
public class ReservationPriceListener {

  private static final Object KEY = new Object();

  private final ReservationPriceService service;

  public ReservationPriceListener(ReservationPriceService service) {
    this.service = service;
  }

  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void onReservationChanged(ReservationChanged event) {
    if (!processed().add(event.reservationId())) {
      return;
    }
    service.recalculate(event.reservationId());
  }

  @SuppressWarnings("unchecked")
  private static Set<Long> processed() {
    Set<Long> done = (Set<Long>) TransactionSynchronizationManager.getResource(KEY);
    if (done == null) {
      done = new HashSet<>();
      TransactionSynchronizationManager.bindResource(KEY, done);
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
              TransactionSynchronizationManager.unbindResourceIfPossible(KEY);
            }
          });
    }
    return done;
  }
}
