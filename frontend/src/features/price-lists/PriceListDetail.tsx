import { Alert, Badge, Button, Group, Stack, Tabs, TextInput, Title } from '@mantine/core';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import { patchPriceList, type PriceList } from '../../shared/api/priceLists';
import { WriteAction } from '../../shared/offline';
import { DiscountsEditor, ModifiersEditor, SeasonsEditor, SurchargesEditor } from './ContentSections';
import { ProblemAlert } from './ProblemAlert';
import { RatesGrid } from './RatesGrid';
import { STATUS_COLOR } from './status';

/**
 * Detail cenníka. Upraviť sa dá len koncept; aktívny a archivovaný cenník je len na čítanie,
 * zmena ide cez jeho kópiu (HLD-cenotvorba kap. 4).
 */
export function PriceListDetail({ list }: { list: PriceList }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const readOnly = list.status !== 'DRAFT';
  const [name, setName] = useState(list.name);
  const [validFrom, setValidFrom] = useState(list.validFrom);
  const [validTo, setValidTo] = useState(list.validTo ?? '');
  const changed = name !== list.name || validFrom !== list.validFrom || validTo !== (list.validTo ?? '');
  const save = useMutation({
    mutationFn: () => patchPriceList(list.id, { name, validFrom, validTo: validTo === '' ? null : validTo }),
    onSuccess: () => qc.invalidateQueries({ queryKey: queryKeys.priceLists }),
  });

  return (
    <Stack data-testid="price-list-detail" gap="md">
      <Group>
        <Title order={3}>{list.name}</Title>
        <Badge color={STATUS_COLOR[list.status]}>{t(`priceAdmin.status.${list.status}`)}</Badge>
      </Group>
      {readOnly && (
        <Alert color="blue" data-testid="read-only-notice">
          {t(list.status === 'ACTIVE' ? 'priceAdmin.readOnlyActive' : 'priceAdmin.readOnlyArchived')}
        </Alert>
      )}
      <Group align="flex-end">
        <TextInput label={t('priceAdmin.name')} value={name} disabled={readOnly} onChange={(e) => setName(e.currentTarget.value)} />
        <TextInput label={t('priceAdmin.validFrom')} type="date" value={validFrom} disabled={readOnly} onChange={(e) => setValidFrom(e.currentTarget.value)} />
        <TextInput label={t('priceAdmin.validTo')} type="date" value={validTo} disabled={readOnly} onChange={(e) => setValidTo(e.currentTarget.value)} />
        {!readOnly && (
          <WriteAction>
            <Button onClick={() => save.mutate()} loading={save.isPending} disabled={!changed}>
              {t('priceAdmin.save')}
            </Button>
          </WriteAction>
        )}
      </Group>
      {save.error ? <ProblemAlert error={save.error} testId="detail-error" /> : null}

      <Tabs defaultValue="rates" keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="rates">{t('priceAdmin.tabs.rates')}</Tabs.Tab>
          <Tabs.Tab value="modifiers">{t('priceAdmin.tabs.modifiers')}</Tabs.Tab>
          <Tabs.Tab value="surcharges">{t('priceAdmin.tabs.surcharges')}</Tabs.Tab>
          <Tabs.Tab value="discounts">{t('priceAdmin.tabs.discounts')}</Tabs.Tab>
        </Tabs.List>
        <Tabs.Panel value="rates" pt="md">
          <Stack>
            <Title order={4}>{t('priceAdmin.seasons')}</Title>
            <SeasonsEditor priceListId={list.id} readOnly={readOnly} />
            <Title order={4}>{t('priceAdmin.rates.title')}</Title>
            <RatesGrid priceListId={list.id} readOnly={readOnly} />
          </Stack>
        </Tabs.Panel>
        <Tabs.Panel value="modifiers" pt="md">
          <ModifiersEditor priceListId={list.id} readOnly={readOnly} />
        </Tabs.Panel>
        <Tabs.Panel value="surcharges" pt="md">
          <SurchargesEditor priceListId={list.id} readOnly={readOnly} />
        </Tabs.Panel>
        <Tabs.Panel value="discounts" pt="md">
          <DiscountsEditor priceListId={list.id} readOnly={readOnly} />
        </Tabs.Panel>
      </Tabs>
    </Stack>
  );
}
