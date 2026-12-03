import { Loader, NativeSelect, Stack, Text } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import { listPayerCoverage, listPayers, putPayerCoverage, type PayerCoverage, type PayerCoverageCmd } from '../../shared/api/priceLists';
import { ListEditor, type Field } from './ListEditor';
import { useReferenceData } from './options';
import { ReferenceDataAlert } from './ReferenceDataAlert';
import { ProblemAlert } from './ProblemAlert';
import { useDraftList } from './useDraftList';

/** Úhrady platiteľa: koľko platiteľ hradí za noc podľa balíka, kategórie a obdobia platnosti. */
export function CoverageTab() {
  const { t } = useTranslation();
  const payers = useQuery({ queryKey: queryKeys.pricingPayers, queryFn: listPayers });
  const [payerId, setPayerId] = useState<number | null>(null);
  const insurers = (payers.data ?? []).filter((p) => p.type !== 'SELF');
  const chosen = payerId ?? insurers[0]?.id ?? null;
  return (
    <Stack>
      <Text c="dimmed" size="sm">{t('priceAdmin.coverage.hint')}</Text>
      {payers.isPending && <Loader size="sm" />}
      {payers.error ? <ProblemAlert error={payers.error} /> : null}
      {payers.data && (
        <NativeSelect
          label={t('priceAdmin.coverage.payer')}
          value={chosen === null ? '' : String(chosen)}
          onChange={(e) => setPayerId(Number(e.currentTarget.value))}
          data={insurers.map((p) => ({ value: String(p.id), label: p.name ?? p.code ?? String(p.id) }))}
          w={320}
        />
      )}
      {chosen !== null && <CoverageEditor key={chosen} payerId={chosen} />}
    </Stack>
  );
}

function CoverageEditor({ payerId }: { payerId: number }) {
  const { t } = useTranslation();
  const ref = useReferenceData();
  const d = useDraftList<PayerCoverageCmd, PayerCoverage>({
    queryKey: queryKeys.pricingCoverage(payerId),
    load: () => listPayerCoverage(payerId),
    save: (items) => putPayerCoverage(payerId, items),
  });
  const fields: Field[] = [
    { key: 'packageId', label: t('priceAdmin.rates.package'), kind: 'select', options: ref.packageOptions },
    { key: 'roomCategoryId', label: t('priceAdmin.rates.category'), kind: 'select', options: ref.categoryOptions },
    { key: 'validFrom', label: t('priceAdmin.validFrom'), kind: 'date' },
    { key: 'validTo', label: t('priceAdmin.validTo'), kind: 'date' },
    { key: 'amountPerNight', label: t('priceAdmin.coverage.amount'), kind: 'number' },
  ];
  return (
    <>
      <ReferenceDataAlert reference={ref} />
      <ListEditor<PayerCoverageCmd>
        testId="coverage"
        fields={fields}
        rows={d.rows}
        onChange={d.setRows}
        newRow={() => ({
          packageId: Number(ref.packageOptions[0]?.value),
          roomCategoryId: Number(ref.activeCategoryOptions[0]?.value),
          validFrom: '',
          amountPerNight: 0,
        })}
        readOnly={false}
        loading={d.loading}
        loadError={d.loadError}
        dirty={d.dirty}
        saving={d.saving}
        saved={d.saved}
        saveError={d.saveError}
        onSave={d.submit}
        onDiscard={d.discard}
        rowLabel={(_, i) => String(i + 1)}
      />
    </>
  );
}
