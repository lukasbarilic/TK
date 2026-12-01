import type { ReactNode } from 'react';
import { Group, Stack, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { PriceView } from '../api/pricing';
import { fmtDay } from './format';
import { coverageOf } from './priceModel';

/** Pri hosťovi: „Poisťovňa · 20. 12. – 27. 12.“ alebo „Samoplatca“, prípadne „od 27. 12. platí klient“. */
export function GuestCoverageLabel({ price, guestId, muted, action }: { price: PriceView | undefined; guestId: number | undefined; muted: string; action?: ReactNode }) {
  const { t } = useTranslation();
  if (!price) return null;
  const cov = coverageOf(price, guestId);
  return (
    <Stack gap={0} data-testid="guest-coverage">
      <Group gap={6} wrap="nowrap">
        <Text size="xs" c={muted} data-testid="guest-coverage-text">
          {cov ? t('price.coverage.insurer', { from: fmtDay(cov.from), to: fmtDay(cov.to) }) : t('price.coverage.self')}
        </Text>
        {action}
      </Group>
      {cov?.clientFrom && (
        <Text size="xs" c="orange.8" data-testid="guest-coverage-extra">
          {t('price.coverage.clientFrom', { date: fmtDay(cov.clientFrom) })}
        </Text>
      )}
    </Stack>
  );
}
