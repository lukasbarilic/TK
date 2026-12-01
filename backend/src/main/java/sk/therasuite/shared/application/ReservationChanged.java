package sk.therasuite.shared.application;

/**
 * Zmenila sa karta alebo jej pobyty, takže sa má prepočítať cena (docs/HLD-cenotvorba.md kap. 7).
 * Publikuje sa v transakcii zmeny; prepočet beží tesne pred COMMIT, jeden na kartu.
 */
public record ReservationChanged(long reservationId) {}
