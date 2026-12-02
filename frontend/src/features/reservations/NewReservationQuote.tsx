import { Alert, Group, Loader, Stack, Text, Title } from '@mantine/core';
import type { UseQueryResult } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import type { PriceLine, PriceView } from '../../shared/api/pricing';
import { fmtEuro } from '../../shared/pricing';
import { packageErrorText } from '../../shared/pricing/packageModel';
import { fmtDay } from '../../shared/pricing/format';
import { linesByGuest } from '../../shared/pricing/priceModel';

/**
 * Ponuka ceny v súhrne novej karty (`POST /api/pricing/quote`): riadky po hosťoch, doplnkové balíky
 * (vyššia kategória, výhradné užívanie izby) zvýraznené, súčty „Platí klient“ a „Platí poisťovňa“.
 * `guestNames[i]` je hosť s ID `i + 1` (tak ich číslujú ponuka aj uložená karta).
 */
export function NewReservationQuote({
  quote,
  ready,
  guestNames,
}: {
  quote: Pick<UseQueryResult<PriceView>, 'data' | 'isFetching' | 'isError' | 'error'>;
  /** Sú vyplnené všetky vstupy ponuky (termín, kategória, hostia, krytie)? */
  ready: boolean;
  guestNames: string[];
}) {
  const { t } = useTranslation();
  const price = ready ? quote.data : undefined;
  const nameOf = (id: number | undefined) => (id === undefined ? t('price.cardLines') : (guestNames[id - 1] || t('price.guestUnknown')));
  const label = (l: PriceLine) =>
    [t(`price.kind.${l.kind ?? 'ACCOMMODATION'}`, l.kind ?? ''), l.note].filter(Boolean).join(' · ');

  return (
    <Stack gap={4} data-testid="new-quote">
      <Group justify="space-between">
        <Title order={5}>{t('newReservation.quote.title')}</Title>
        {ready && quote.isFetching && <Loader size="xs" />}
      </Group>
      {!ready && <Text size="xs" c="dimmed" data-testid="quote-incomplete">{t('newReservation.quote.incomplete')}</Text>}
      {ready && quote.isError && <Alert color="orange" p="xs" data-testid="quote-error">{packageErrorText(t, quote.error)}</Alert>}
      {price && (
        <>
          {linesByGuest(price.lines ?? []).map((g) => (
            <Stack key={g.guestId ?? 'card'} gap={2} data-testid="quote-guest">
              <Text size="xs" fw={600}>{nameOf(g.guestId)}</Text>
              {g.lines.map((l, i) => (
                <Group key={l.id ?? i} justify="space-between" wrap="nowrap" data-testid={l.kind === 'ADDON' ? 'quote-addon' : 'quote-line'}>
                  <Text size="xs" fw={l.kind === 'ADDON' ? 600 : undefined}>
                    {label(l)}
                    {l.dateFrom && l.dateTo && l.kind !== 'SURCHARGE' ? ` · ${fmtDay(l.dateFrom)} – ${fmtDay(l.dateTo)}` : ''}
                    {(l.nights ?? 0) > 0 ? ` · ${t('stays.nights', { count: l.nights })}` : ''}
                    {l.kind === 'COVERAGE' ? ` · ${t('price.paysInsurer')}` : ''}
                  </Text>
                  <Text size="xs">{fmtEuro(l.amount)}</Text>
                </Group>
              ))}
            </Stack>
          ))}
          <Group justify="space-between" data-testid="quote-total-client">
            <Text size="sm" fw={700}>{t('price.payClient')}</Text>
            <Text size="sm" fw={700}>{fmtEuro(price.totalClient)}</Text>
          </Group>
          <Group justify="space-between" data-testid="quote-total-payer">
            <Text size="sm" fw={700}>{t('price.payInsurer')}</Text>
            <Text size="sm" fw={700}>{fmtEuro(price.totalPayer)}</Text>
          </Group>
          <Text size="xs" c="dimmed">{t('newReservation.quote.provisional')}</Text>
        </>
      )}
    </Stack>
  );
}
