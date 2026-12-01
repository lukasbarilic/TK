import { Alert, Button, Checkbox, Group, Loader, NativeSelect, NumberInput, Paper, SimpleGrid, Stack, Table, Text, TextInput, Title } from '@mantine/core';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import {
  createPackage,
  listPackageItems,
  listPackages,
  patchPackage,
  putPackageItems,
  type PackageItem,
  type PackageItemCmd,
  type PricePackage,
} from '../../shared/api/priceLists';
import { WriteAction } from '../../shared/offline';
import { ListEditor, type Field } from './ListEditor';
import { enumOptions } from './options';
import { ProblemAlert } from './ProblemAlert';
import { useDraftList } from './useDraftList';

type Selection = 'new' | number | null;

/** Balíky: zoznam, základné údaje a služby balíka s DPH. Balíky sú spoločné pre všetky cenníky. */
export function PackagesTab() {
  const { t } = useTranslation();
  const packages = useQuery({ queryKey: queryKeys.pricingPackages, queryFn: listPackages });
  const [selected, setSelected] = useState<Selection>(null);
  const current = typeof selected === 'number' ? packages.data?.find((p) => p.id === selected) : undefined;

  return (
    <Stack>
      <Group justify="space-between">
        <Text c="dimmed" size="sm">{t('priceAdmin.packages.hint')}</Text>
        <WriteAction>
          <Button onClick={() => setSelected('new')}>+ {t('priceAdmin.packages.new')}</Button>
        </WriteAction>
      </Group>
      {packages.isPending && <Loader size="sm" />}
      {packages.error ? <ProblemAlert error={packages.error} /> : null}
      {packages.data && (
        <Paper withBorder radius="lg" bg="white" style={{ overflow: 'hidden' }}>
          <Table>
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t('priceAdmin.packages.code')}</Table.Th>
                <Table.Th>{t('priceAdmin.name')}</Table.Th>
                <Table.Th>{t('priceAdmin.packages.kind')}</Table.Th>
                <Table.Th>{t('priceAdmin.packages.board')}</Table.Th>
                <Table.Th>{t('priceAdmin.packages.active')}</Table.Th>
                <Table.Th />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {packages.data.map((p) => (
                <Table.Tr key={p.id} data-testid="package-row">
                  <Table.Td>{p.code}</Table.Td>
                  <Table.Td><Text fw={600}>{p.name}</Text></Table.Td>
                  <Table.Td>{p.kind ? t(`priceAdmin.enum.packageKind.${p.kind}`) : ''}</Table.Td>
                  <Table.Td>{p.boardType ? t(`priceAdmin.enum.board.${p.boardType}`) : ''}</Table.Td>
                  <Table.Td>{p.active === false ? t('priceAdmin.no') : t('priceAdmin.yes')}</Table.Td>
                  <Table.Td>
                    <Button size="xs" variant="default" aria-label={`${t('priceAdmin.packages.edit')} ${p.name}`} onClick={() => setSelected(p.id)}>
                      {t('priceAdmin.packages.edit')}
                    </Button>
                  </Table.Td>
                </Table.Tr>
              ))}
              {packages.data.length === 0 && (
                <Table.Tr><Table.Td colSpan={6}><Text c="dimmed">{t('priceAdmin.empty')}</Text></Table.Td></Table.Tr>
              )}
            </Table.Tbody>
          </Table>
        </Paper>
      )}
      {selected === 'new' && <PackageForm key="new" pkg={null} onSaved={(p) => setSelected(p.id)} />}
      {current && (
        <Stack key={current.id}>
          <PackageForm pkg={current} onSaved={() => undefined} />
          <PackageItems packageId={current.id} />
        </Stack>
      )}
    </Stack>
  );
}

function PackageForm({ pkg, onSaved }: { pkg: PricePackage | null; onSaved: (p: PricePackage) => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [code, setCode] = useState(pkg?.code ?? '');
  const [name, setName] = useState(pkg?.name ?? '');
  const [boardType, setBoardType] = useState<string>(pkg?.boardType ?? 'NONE');
  const [procedures, setProcedures] = useState<number | ''>(pkg?.proceduresPerDay ?? 0);
  const [minNights, setMinNights] = useState<number | ''>(pkg?.minNights ?? '');
  const [maxNights, setMaxNights] = useState<number | ''>(pkg?.maxNights ?? '');
  const [kind, setKind] = useState<string>(pkg?.kind ?? 'STANDARD');
  const [addonType, setAddonType] = useState<string>(pkg?.addonType ?? '');
  const [active, setActive] = useState(pkg?.active !== false);
  const [saved, setSaved] = useState(false);
  const save = useMutation({
    mutationFn: () => {
      const body = {
        name,
        boardType: boardType as PricePackage['boardType'],
        proceduresPerDay: procedures === '' ? 0 : procedures,
        minNights: minNights === '' ? null : minNights,
        maxNights: maxNights === '' ? null : maxNights,
        kind: kind as PricePackage['kind'],
        addonType: kind === 'ADDON' && addonType !== '' ? (addonType as PricePackage['addonType']) : null,
        active,
      };
      return pkg ? patchPackage(pkg.id, body) : createPackage({ code, ...body });
    },
    onSuccess: async (p) => {
      await qc.invalidateQueries({ queryKey: queryKeys.pricingPackages });
      setSaved(true);
      onSaved(p);
    },
  });
  return (
    <Paper withBorder radius="lg" p="md" bg="white" data-testid="package-form">
      <Stack>
        <Title order={4}>{pkg ? pkg.name : t('priceAdmin.packages.new')}</Title>
        <SimpleGrid cols={{ base: 1, sm: 3 }}>
          <TextInput label={t('priceAdmin.packages.code')} value={code} disabled={pkg !== null} onChange={(e) => setCode(e.currentTarget.value)} />
          <TextInput label={t('priceAdmin.name')} value={name} onChange={(e) => setName(e.currentTarget.value)} />
          <NativeSelect label={t('priceAdmin.packages.kind')} value={kind} onChange={(e) => setKind(e.currentTarget.value)} data={enumOptions(t, 'packageKind', ['STANDARD', 'COVERED', 'ADDON'])} />
          <NativeSelect label={t('priceAdmin.packages.board')} value={boardType} onChange={(e) => setBoardType(e.currentTarget.value)} data={enumOptions(t, 'board', ['NONE', 'BB', 'HB', 'FB'])} />
          <NumberInput label={t('priceAdmin.packages.procedures')} min={0} value={procedures} onChange={(v) => setProcedures(v === '' ? '' : Number(v))} />
          {kind === 'ADDON' && (
            <NativeSelect label={t('priceAdmin.packages.addonType')} value={addonType} onChange={(e) => setAddonType(e.currentTarget.value)} data={[{ value: '', label: '–' }, ...enumOptions(t, 'addonType', ['UPGRADE', 'EXCLUSIVE_USE', 'OTHER'])]} />
          )}
          <NumberInput label={t('priceAdmin.packages.minNights')} min={1} value={minNights} onChange={(v) => setMinNights(v === '' ? '' : Number(v))} />
          <NumberInput label={t('priceAdmin.packages.maxNights')} min={1} value={maxNights} onChange={(v) => setMaxNights(v === '' ? '' : Number(v))} />
          <Checkbox mt="lg" label={t('priceAdmin.packages.active')} checked={active} onChange={(e) => setActive(e.currentTarget.checked)} />
        </SimpleGrid>
        <Group>
          <WriteAction>
            <Button onClick={() => { setSaved(false); save.mutate(); }} loading={save.isPending} disabled={name.trim() === '' || (!pkg && code.trim() === '')}>
              {pkg ? t('priceAdmin.save') : t('priceAdmin.create')}
            </Button>
          </WriteAction>
          {saved && <Alert color="teal" py={4} data-testid="package-saved">{t('priceAdmin.saved')}</Alert>}
        </Group>
        {save.error ? <ProblemAlert error={save.error} testId="package-error" /> : null}
      </Stack>
    </Paper>
  );
}

function PackageItems({ packageId }: { packageId: number }) {
  const { t } = useTranslation();
  const d = useDraftList<PackageItemCmd, PackageItem>({
    queryKey: queryKeys.pricingPackageItems(packageId),
    load: () => listPackageItems(packageId),
    save: (items) => putPackageItems(packageId, items),
  });
  const fields: Field[] = [
    { key: 'serviceCode', label: t('priceAdmin.items.code'), kind: 'text' },
    { key: 'name', label: t('priceAdmin.items.name'), kind: 'text' },
    { key: 'part', label: t('priceAdmin.items.part'), kind: 'select', options: enumOptions(t, 'part', ['ACCOMMODATION', 'FOOD', 'SERVICES']) },
    { key: 'allocatedAmount', label: t('priceAdmin.items.amount'), kind: 'number' },
    { key: 'vatRate', label: t('priceAdmin.vat'), kind: 'number' },
    { key: 'unit', label: t('priceAdmin.items.unit'), kind: 'select', options: enumOptions(t, 'itemUnit', ['PER_PERSON', 'PER_ROOM']) },
    { key: 'frequency', label: t('priceAdmin.items.frequency'), kind: 'select', options: enumOptions(t, 'frequency', ['PER_NIGHT', 'PER_STAY', 'PER_WEEK']) },
    { key: 'quantity', label: t('priceAdmin.items.quantity'), kind: 'number' },
  ];
  return (
    <Stack gap="xs">
      <Title order={4}>{t('priceAdmin.items.title')}</Title>
      <ListEditor<PackageItemCmd>
        testId="package-items"
        fields={fields}
        rows={d.rows}
        onChange={d.setRows}
        newRow={() => ({ serviceCode: '', name: '', part: 'SERVICES', allocatedAmount: 0, vatRate: 0, unit: 'PER_PERSON', frequency: 'PER_NIGHT', quantity: 1 })}
        readOnly={false}
        loading={d.loading}
        loadError={d.loadError}
        dirty={d.dirty}
        saving={d.saving}
        saved={d.saved}
        saveError={d.saveError}
        onSave={d.submit}
        onDiscard={d.discard}
        rowLabel={(r, i) => r.serviceCode || String(i + 1)}
      />
    </Stack>
  );
}
