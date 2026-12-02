import { Alert, Button, Group, Loader, NativeSelect, NumberInput, Paper, Stack, Table, Text } from '@mantine/core';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import { listRates, listSeasons, putRates } from '../../shared/api/priceLists';
import { WriteAction } from '../../shared/offline';
import { ReferenceDataAlert } from './ReferenceDataAlert';
import { enumOptions, useReferenceData } from './options';
import { ProblemAlert } from './ProblemAlert';
import { fromGrid, isRowComplete, toGrid, type GridRow } from './rateGrid';

const num = (v: number | string): number | '' => (v === '' ? '' : Number(v));

/**
 * Mriežka sadzieb: riadok = kategória izby (a prípadne balík a obsadenosť), stĺpec = sezóna.
 * Bunka má cenu za lôžko a noc (alebo za pobyt) a cenu prístelky. Prázdna bunka = sadzba nie je určená.
 */
export function RatesGrid({ priceListId, readOnly }: { priceListId: number; readOnly: boolean }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const ref = useReferenceData();
  const seasons = useQuery({ queryKey: queryKeys.priceList(priceListId, 'seasons'), queryFn: () => listSeasons(priceListId) });
  const rates = useQuery({ queryKey: queryKeys.priceList(priceListId, 'rates'), queryFn: () => listRates(priceListId) });
  const [draft, setDraft] = useState<GridRow[] | null>(null);
  const [saved, setSaved] = useState(false);
  const [showErrors, setShowErrors] = useState(false);
  const save = useMutation({
    mutationFn: (rows: GridRow[]) => putRates(priceListId, fromGrid(rows)),
    onSuccess: (result) => {
      qc.setQueryData(queryKeys.priceList(priceListId, 'rates'), result);
      setDraft(null);
      setSaved(true);
    },
  });

  if (seasons.isPending || rates.isPending) return <Loader size="sm" />;
  if (seasons.error || rates.error) return <ProblemAlert error={seasons.error ?? rates.error} />;

  const rows = draft ?? toGrid(rates.data);
  const update = (next: GridRow[]) => {
    setDraft(next);
    setSaved(false);
    save.reset();
  };
  const trySave = () => {
    if (rows.every(isRowComplete)) {
      setShowErrors(false);
      save.mutate(rows);
    } else {
      setShowErrors(true);
    }
  };
  const patch = (i: number, change: Partial<GridRow>) => update(rows.map((r, idx) => (idx === i ? { ...r, ...change } : r)));
  const label = (r: GridRow) =>
    [ref.categoryOptions.find((o) => o.value === String(r.roomCategoryId))?.label ?? '?', ref.packageOptions.find((o) => o.value === String(r.packageId))?.label]
      .filter(Boolean)
      .join(' / ') + (r.occupancy ? ` (${r.occupancy})` : '');

  return (
    <Stack data-testid="rates-grid" gap="sm">
      <ReferenceDataAlert reference={ref} />
      {seasons.data.length === 0 && <Alert color="orange">{t('priceAdmin.rates.noSeasons')}</Alert>}
      <Paper withBorder radius="lg" bg="white" style={{ overflowX: 'auto' }}>
        <Table>
          <Table.Thead>
            <Table.Tr>
              <Table.Th>{t('priceAdmin.rates.category')}</Table.Th>
              <Table.Th>{t('priceAdmin.rates.package')}</Table.Th>
              <Table.Th>{t('priceAdmin.rates.occupancy')}</Table.Th>
              <Table.Th>{t('priceAdmin.rates.unit')}</Table.Th>
              <Table.Th>{t('priceAdmin.vat')}</Table.Th>
              {seasons.data.map((s) => (
                <Table.Th key={s.id}>{s.name}</Table.Th>
              ))}
              {!readOnly && <Table.Th />}
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {rows.map((r, i) => (
              <Table.Tr key={r.key} data-testid="rates-row">
                <Table.Td>
                  <NativeSelect
                    aria-label={`${t('priceAdmin.rates.category')} ${i + 1}`}
                    disabled={readOnly}
                    value={r.roomCategoryId === null ? '' : String(r.roomCategoryId)}
                    onChange={(e) => patch(i, { roomCategoryId: e.currentTarget.value === '' ? null : Number(e.currentTarget.value) })}
                    data={[{ value: '', label: '–' }, ...ref.categoryOptions]}
                  />
                  {showErrors && !isRowComplete(r) && (
                    <Text size="xs" c="red" role="alert" data-testid="rates-row-error">
                      {t('priceAdmin.rates.rowIncomplete')}
                    </Text>
                  )}
                </Table.Td>
                <Table.Td>
                  <NativeSelect
                    aria-label={`${t('priceAdmin.rates.package')} ${i + 1}`}
                    disabled={readOnly}
                    value={r.packageId === null ? '' : String(r.packageId)}
                    onChange={(e) => patch(i, { packageId: e.currentTarget.value === '' ? null : Number(e.currentTarget.value) })}
                    data={[{ value: '', label: t('priceAdmin.rates.plain') }, ...ref.packageOptions]}
                  />
                </Table.Td>
                <Table.Td>
                  <NumberInput
                    aria-label={`${t('priceAdmin.rates.occupancy')} ${i + 1}`}
                    hideControls
                    disabled={readOnly}
                    w={70}
                    value={r.occupancy ?? ''}
                    onChange={(v) => patch(i, { occupancy: v === '' ? null : Number(v) })}
                  />
                </Table.Td>
                <Table.Td>
                  <Group gap="xs" wrap="nowrap">
                    <NativeSelect
                      aria-label={`${t('priceAdmin.rates.unit')} ${i + 1}`}
                      disabled={readOnly}
                      value={r.unit}
                      onChange={(e) => patch(i, { unit: e.currentTarget.value as GridRow['unit'] })}
                      data={enumOptions(t, 'rateUnit', ['PER_NIGHT', 'PER_STAY'])}
                    />
                    {r.unit === 'PER_STAY' && (
                      <NumberInput
                        aria-label={`${t('priceAdmin.rates.nights')} ${i + 1}`}
                        hideControls
                        disabled={readOnly}
                        w={70}
                        value={r.nights ?? ''}
                        onChange={(v) => patch(i, { nights: v === '' ? null : Number(v) })}
                      />
                    )}
                  </Group>
                </Table.Td>
                <Table.Td>
                  <NumberInput
                    aria-label={`${t('priceAdmin.vat')} ${i + 1}`}
                    hideControls
                    disabled={readOnly}
                    w={70}
                    value={r.vatRate}
                    onChange={(v) => patch(i, { vatRate: v === '' ? 0 : Number(v) })}
                  />
                </Table.Td>
                {seasons.data.map((s) => {
                  const cell = r.cells[s.id] ?? { amount: '', extraBedAmount: '' };
                  const setCell = (c: Partial<typeof cell>) => patch(i, { cells: { ...r.cells, [s.id]: { ...cell, ...c } } });
                  return (
                    <Table.Td key={s.id}>
                      <Stack gap={4}>
                        <NumberInput
                          aria-label={`${t('priceAdmin.rates.amount')} – ${label(r)} – ${s.name}`}
                          hideControls
                          disabled={readOnly}
                          w={100}
                          decimalScale={2}
                          value={cell.amount}
                          onChange={(v) => setCell({ amount: num(v) })}
                        />
                        <NumberInput
                          aria-label={`${t('priceAdmin.rates.extraBed')} – ${label(r)} – ${s.name}`}
                          placeholder={t('priceAdmin.rates.extraBed')}
                          hideControls
                          disabled={readOnly}
                          w={100}
                          size="xs"
                          decimalScale={2}
                          value={cell.extraBedAmount}
                          onChange={(v) => setCell({ extraBedAmount: num(v) })}
                        />
                      </Stack>
                    </Table.Td>
                  );
                })}
                {!readOnly && (
                  <Table.Td>
                    <WriteAction>
                      <Button size="xs" variant="default" aria-label={`${t('priceAdmin.remove')} ${label(r)}`} onClick={() => update(rows.filter((_, idx) => idx !== i))}>
                        {t('priceAdmin.remove')}
                      </Button>
                    </WriteAction>
                  </Table.Td>
                )}
              </Table.Tr>
            ))}
            {rows.length === 0 && (
              <Table.Tr>
                <Table.Td colSpan={seasons.data.length + 6}>
                  <Text c="dimmed">{t('priceAdmin.empty')}</Text>
                </Table.Td>
              </Table.Tr>
            )}
          </Table.Tbody>
        </Table>
      </Paper>
      <Text size="xs" c="dimmed">{t('priceAdmin.rates.hint')}</Text>
      {!readOnly && (
        <Group>
          <WriteAction>
            <Button
              variant="default"
              disabled={seasons.data.length === 0}
              onClick={() =>
                update([...rows, { key: `new-${rows.length}-${Date.now()}`, roomCategoryId: null, packageId: null, occupancy: null, unit: 'PER_NIGHT', nights: null, vatRate: 0, cells: {} }])
              }
            >
              + {t('priceAdmin.rates.addRow')}
            </Button>
          </WriteAction>
          <WriteAction>
            <Button onClick={trySave} loading={save.isPending} disabled={draft === null}>
              {t('priceAdmin.save')}
            </Button>
          </WriteAction>
          {draft !== null && (
            <Button variant="subtle" onClick={() => { setDraft(null); setShowErrors(false); save.reset(); }}>
              {t('priceAdmin.discard')}
            </Button>
          )}
          {saved && draft === null && <Alert color="teal" py={4} data-testid="rates-saved">{t('priceAdmin.saved')}</Alert>}
        </Group>
      )}
      {save.error ? <ProblemAlert error={save.error} testId="rates-error" /> : null}
    </Stack>
  );
}
