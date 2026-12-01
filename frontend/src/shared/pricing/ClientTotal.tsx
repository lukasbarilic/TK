import { Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { fmtEuro } from './format';
import { usePrice } from './usePrice';

/** Súčet, ktorý platí klient (pri plne hradenom pacientovi 0,00 €), pre bočné panely karty a plánu. */
export function ClientTotal({ reservationId, canView, muted }: { reservationId: number | undefined; canView: boolean; muted?: string }) {
  const { t } = useTranslation();
  const price = usePrice(reservationId, canView);
  if (!canView || price.isPending || price.isError) return null;
  return (
    <Text size="sm" data-testid="client-total">
      <b>{t('price.payClient')}:</b> {fmtEuro(price.data.totalClient)}
      {price.data.stale && (
        <Text component="span" size="xs" c={muted ?? 'orange.8'} ml={6} data-testid="client-total-stale">
          {t('price.stale')}
        </Text>
      )}
    </Text>
  );
}
