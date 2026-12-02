import { Alert, Button, Group, Loader, Paper, Stack, Text } from '@mantine/core';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { errorText } from '../api/errorText';
import { recalculatePrice, type PriceLine } from '../api/pricing';
import { queryKeys } from '../api/queryKeys';
import { WriteAction } from '../offline';
import { CardPackages } from './CardPackages';
import { fmtEuro, periodOf } from './format';
import { linesByGuest } from './priceModel';
import { useCatalogPackages } from './useCatalogPackages';
import { usePrice } from './usePrice';

export interface PriceGuest {
  id: number;
  name: string;
}


/**
 * Sekcia Cena na detaile karty: riadky po hosťoch, súčty „Platí klient“ a „Platí poisťovňa“, upozornenie
 * „Cena nie je aktuálna“ a potvrdenie/odobratie navrhnutých balíkov (len s `PRICE_EDIT`, offline vypnuté).
 */
export function PriceSection({
  reservationId,
  guests,
  canView,
  canEdit,
  dateFrom,
  dateTo,
}: {
  reservationId: number;
  guests: PriceGuest[];
  canView: boolean;
  canEdit: boolean;
  /** Termín karty: hranice obdobia balíka a jeho predvolená hodnota. */
  dateFrom?: string;
  dateTo?: string;
}) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const price = usePrice(reservationId, canView);
  const catalog = useCatalogPackages(canView);
  const refresh = () => client.invalidateQueries({ queryKey: queryKeys.prices });
  const recalc = useMutation({ mutationFn: () => recalculatePrice(reservationId), onSuccess: refresh });
  if (!canView) return null;

  const nameOf = (id: number | undefined) => (id === undefined ? t('price.cardLines') : (guests.find((g) => g.id === id)?.name ?? t('price.guestUnknown')));
  const lineLabel = (l: PriceLine) =>
    [t(`price.kind.${l.kind ?? 'ACCOMMODATION'}`, l.kind ?? ''), l.note, l.packageId !== undefined && l.kind !== 'ACCOMMODATION' ? catalog.nameOf(l.packageId) : undefined]
      .filter(Boolean)
      .join(' · ');

  return (
    <Paper withBorder p="sm" radius="md" data-testid="price-section" component="section" aria-label={t('price.title')}>
      <Stack gap="xs">
        <Group justify="space-between">
          <Text fw={600}>{t('price.title')}</Text>
          {canEdit && (
            <WriteAction>
              <Button size="compact-sm" variant="light" loading={recalc.isPending} onClick={() => recalc.mutate()}>{t('price.recalculate')}</Button>
            </WriteAction>
          )}
        </Group>
        {price.isPending && <Loader size="xs" />}
        {price.isError && <Text size="sm" c="dimmed" data-testid="price-unavailable">{t('offline.onlineOnly')}</Text>}
        {recalc.isError && <Alert color="red">{errorText(t, recalc.error)}</Alert>}
        {price.data && (
          <>
            {price.data.stale && (
              <Alert color="orange" p="xs" data-testid="price-stale">{t('price.stale')}</Alert>
            )}
            {(price.data.lines ?? []).length === 0 && <Text size="sm" c="dimmed">{t('price.noLines')}</Text>}
            {linesByGuest(price.data.lines ?? []).map((g) => (
              <Stack key={g.guestId ?? 'card'} gap={2} data-testid="price-guest">
                <Text size="sm" fw={600}>{nameOf(g.guestId)}</Text>
                {g.lines.map((l, i) => (
                  <Group key={l.id ?? i} justify="space-between" wrap="nowrap" data-testid="price-line">
                    <Text size="xs">
                      {lineLabel(l)}
                      {l.dateFrom && l.dateTo && l.kind !== 'SURCHARGE' ? ` · ${periodOf(l)}` : ''}
                      {(l.nights ?? 0) > 0 ? ` · ${t('stays.nights', { count: l.nights })}` : ''}
                      {l.kind === 'COVERAGE' ? ` · ${t('price.paysInsurer')}` : ''}
                      {l.provisional ? ` · ${t('price.provisional')}` : ''}
                    </Text>
                    <Text size="xs">{fmtEuro(l.amount)}</Text>
                  </Group>
                ))}
              </Stack>
            ))}
            <Group justify="space-between" data-testid="price-total-client">
              <Text size="sm" fw={700}>{t('price.payClient')}</Text>
              <Text size="sm" fw={700}>{fmtEuro(price.data.totalClient)}</Text>
            </Group>
            <Group justify="space-between" data-testid="price-total-payer">
              <Text size="sm" fw={700}>{t('price.payInsurer')}</Text>
              <Text size="sm" fw={700}>{fmtEuro(price.data.totalPayer)}</Text>
            </Group>
          </>
        )}
        {canEdit && <CardPackages reservationId={reservationId} guests={guests} dateFrom={dateFrom} dateTo={dateTo} catalog={catalog} />}
      </Stack>
    </Paper>
  );
}
