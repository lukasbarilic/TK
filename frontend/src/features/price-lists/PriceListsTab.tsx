import { Alert, Badge, Button, Group, Loader, Modal, Paper, Stack, Table, Text, TextInput } from '@mantine/core';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import {
  activatePriceList,
  archivePriceList,
  copyPriceList,
  createPriceList,
  listPriceLists,
  type PriceList,
} from '../../shared/api/priceLists';
import { WriteAction } from '../../shared/offline';
import { PriceListDetail } from './PriceListDetail';
import { ProblemAlert } from './ProblemAlert';
import { STATUS_COLOR } from './status';

type Confirm = { kind: 'activate' | 'archive'; list: PriceList };

/** Zoznam cenníkov s akciami kópia, aktivácia a archivácia a detail vybraného cenníka. */
export function PriceListsTab() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const lists = useQuery({ queryKey: queryKeys.priceLists, queryFn: listPriceLists });
  const [selected, setSelected] = useState<number | null>(null);
  const [confirm, setConfirm] = useState<Confirm | null>(null);
  const [creating, setCreating] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  const refresh = () => qc.invalidateQueries({ queryKey: queryKeys.priceLists });
  const action = useMutation({
    mutationFn: async (a: { kind: 'copy' | 'activate' | 'archive'; list: PriceList }) => {
      const fn = { copy: copyPriceList, activate: activatePriceList, archive: archivePriceList }[a.kind];
      return { kind: a.kind, result: await fn(a.list.id) };
    },
    onMutate: () => setNotice(null),
    onSuccess: async ({ kind, result }) => {
      await refresh();
      setNotice(t(`priceAdmin.done.${kind}`, { name: result.name }));
      if (kind === 'copy') setSelected(result.id);
    },
  });
  const run = (kind: 'copy' | 'activate' | 'archive', list: PriceList) => action.mutate({ kind, list });
  const current = lists.data?.find((l) => l.id === selected) ?? null;

  return (
    <Stack>
      <Group justify="space-between">
        <Text c="dimmed" size="sm">{t('priceAdmin.listsHint')}</Text>
        <WriteAction>
          <Button onClick={() => setCreating(true)}>+ {t('priceAdmin.newList')}</Button>
        </WriteAction>
      </Group>
      {notice && <Alert color="teal" data-testid="price-notice">{notice}</Alert>}
      {action.error ? <ProblemAlert error={action.error} testId="action-error" /> : null}
      {lists.isPending && <Loader size="sm" />}
      {lists.error ? <ProblemAlert error={lists.error} /> : null}
      {lists.data && (
        <Paper withBorder radius="lg" bg="white" style={{ overflow: 'hidden' }}>
          <Table>
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t('priceAdmin.name')}</Table.Th>
                <Table.Th>{t('priceAdmin.validity')}</Table.Th>
                <Table.Th>{t('priceAdmin.statusLabel')}</Table.Th>
                <Table.Th />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {lists.data.map((l) => (
                <Table.Tr key={l.id} data-testid="price-list-row" bg={l.id === selected ? 'var(--mantine-color-brand-0)' : undefined}>
                  <Table.Td><Text fw={600}>{l.name}</Text></Table.Td>
                  <Table.Td>{l.validFrom} – {l.validTo ?? t('priceAdmin.openEnded')}</Table.Td>
                  <Table.Td><Badge color={STATUS_COLOR[l.status]}>{t(`priceAdmin.status.${l.status}`)}</Badge></Table.Td>
                  <Table.Td>
                    <Group gap="xs" justify="flex-end" wrap="nowrap">
                      <Button size="xs" variant="default" aria-label={`${t('priceAdmin.openList')} ${l.name}`} onClick={() => setSelected(l.id)}>{t('priceAdmin.openList')}</Button>
                      <WriteAction>
                        <Button size="xs" variant="default" aria-label={`${t('priceAdmin.copy')} ${l.name}`} onClick={() => run('copy', l)}>{t('priceAdmin.copy')}</Button>
                      </WriteAction>
                      {l.status === 'DRAFT' && (
                        <WriteAction>
                          <Button size="xs" aria-label={`${t('priceAdmin.activate')} ${l.name}`} onClick={() => setConfirm({ kind: 'activate', list: l })}>{t('priceAdmin.activate')}</Button>
                        </WriteAction>
                      )}
                      {l.status !== 'ARCHIVED' && (
                        <WriteAction>
                          <Button size="xs" variant="default" color="red" aria-label={`${t('priceAdmin.archive')} ${l.name}`} onClick={() => setConfirm({ kind: 'archive', list: l })}>{t('priceAdmin.archive')}</Button>
                        </WriteAction>
                      )}
                    </Group>
                  </Table.Td>
                </Table.Tr>
              ))}
              {lists.data.length === 0 && (
                <Table.Tr><Table.Td colSpan={4}><Text c="dimmed">{t('priceAdmin.emptyLists')}</Text></Table.Td></Table.Tr>
              )}
            </Table.Tbody>
          </Table>
        </Paper>
      )}

      {current && <PriceListDetail key={`${current.id}-${current.version}`} list={current} />}

      {confirm && (
        <Modal opened onClose={() => setConfirm(null)} title={t(`priceAdmin.confirm.${confirm.kind}.title`)}>
          <Stack>
            <Text>{t(`priceAdmin.confirm.${confirm.kind}.text`, { name: confirm.list.name })}</Text>
            <Group justify="flex-end">
              <Button variant="default" onClick={() => setConfirm(null)}>{t('priceAdmin.cancel')}</Button>
              <Button
                color={confirm.kind === 'archive' ? 'red' : undefined}
                onClick={() => {
                  run(confirm.kind, confirm.list);
                  setConfirm(null);
                }}
              >
                {t(`priceAdmin.confirm.${confirm.kind}.ok`)}
              </Button>
            </Group>
          </Stack>
        </Modal>
      )}
      {creating && (
        <NewListModal
          onClose={() => setCreating(false)}
          onCreated={(l) => {
            setCreating(false);
            void refresh();
            setSelected(l.id);
          }}
        />
      )}
    </Stack>
  );
}

function NewListModal({ onClose, onCreated }: { onClose: () => void; onCreated: (l: PriceList) => void }) {
  const { t } = useTranslation();
  const [name, setName] = useState('');
  const [validFrom, setValidFrom] = useState('');
  const [validTo, setValidTo] = useState('');
  const create = useMutation({
    mutationFn: () => createPriceList({ name, validFrom, validTo: validTo === '' ? null : validTo }),
    onSuccess: onCreated,
  });
  return (
    <Modal opened onClose={onClose} title={t('priceAdmin.newList')}>
      <Stack>
        <TextInput label={t('priceAdmin.name')} value={name} onChange={(e) => setName(e.currentTarget.value)} data-autofocus />
        <TextInput label={t('priceAdmin.validFrom')} type="date" value={validFrom} onChange={(e) => setValidFrom(e.currentTarget.value)} />
        <TextInput label={t('priceAdmin.validTo')} type="date" value={validTo} onChange={(e) => setValidTo(e.currentTarget.value)} />
        {create.error ? <ProblemAlert error={create.error} testId="create-error" /> : null}
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose}>{t('priceAdmin.cancel')}</Button>
          <Button onClick={() => create.mutate()} loading={create.isPending} disabled={name.trim() === '' || validFrom === ''}>
            {t('priceAdmin.create')}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
