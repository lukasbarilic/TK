import { useQuery } from '@tanstack/react-query';
import { loadPrice } from '../api/pricing';
import { queryKeys } from '../api/queryKeys';

/** Kalkulácia karty; vypnutá bez oprávnenia `PRICE_VIEW`. Offline sa cena nezobrazuje (nie je v trezore). */
export function usePrice(reservationId: number | undefined, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.price(reservationId ?? -1),
    queryFn: () => loadPrice(reservationId as number),
    enabled: enabled && reservationId !== undefined,
    retry: false,
  });
}
