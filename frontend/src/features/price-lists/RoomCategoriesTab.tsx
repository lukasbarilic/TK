import { Button, Group, Loader, NativeSelect, NumberInput, Paper, Stack, Table, Text, TextInput } from '@mantine/core';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import {
  createRoomCategory,
  listBaseCategories,
  listRoomCategories,
  patchRoomCategory,
  type RoomCategory,
} from '../../shared/api/priceLists';
import { WriteAction } from '../../shared/offline';
import { ProblemAlert } from './ProblemAlert';

const CODE_FORMAT = /^[A-Z0-9_]{1,30}$/;

interface FormState {
  centreId: string;
  baseCategoryId: string;
  code: string;
  name: string;
  bedCount: number | '';
}

/** Kategórie izieb: zoznam (aj neaktívne), založenie, úprava a (de)aktivácia; mazanie neexistuje. */
export function RoomCategoriesTab() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const categories = useQuery({ queryKey: queryKeys.pricingCategories, queryFn: listRoomCategories });
  const bases = useQuery({ queryKey: queryKeys.pricingBaseCategories, queryFn: listBaseCategories });
  const [editing, setEditing] = useState<RoomCategory | 'new' | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  // Kategórie sa po zmene načítajú znova, takže ich ihneď ponúka aj mriežka sadzieb (rovnaký kľúč).
  const afterChange = (text: string) => {
    void qc.invalidateQueries({ queryKey: queryKeys.pricingCategories });
    setMessage(text);
    setEditing(null);
  };
  const toggle = useMutation({
    mutationFn: (c: RoomCategory) => patchRoomCategory(c.id as number, { active: c.active === false, version: c.version }),
    onSuccess: () => afterChange(t('priceAdmin.categories.updated')),
  });

  const centreIds = [...new Set((categories.data ?? []).map((c) => c.centreId as number))];

  return (
    <Stack data-testid="room-categories-tab">
      <Group justify="space-between">
        <Text c="dimmed" size="sm">{t('priceAdmin.categories.hint')}</Text>
        <WriteAction>
          <Button onClick={() => { setMessage(null); toggle.reset(); setEditing('new'); }}>+ {t('priceAdmin.categories.new')}</Button>
        </WriteAction>
      </Group>
      {categories.isPending && <Loader size="sm" />}
      {categories.error ? <ProblemAlert error={categories.error} /> : null}
      {toggle.error ? <ProblemAlert error={toggle.error} testId="toggle-error" /> : null}
      {message && <Text c="green" role="status" data-testid="category-message">{message}</Text>}
      {categories.data && (
        <Paper withBorder radius="lg" bg="white" style={{ overflow: 'hidden' }}>
          <Table>
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t('priceAdmin.categories.code')}</Table.Th>
                <Table.Th>{t('priceAdmin.name')}</Table.Th>
                <Table.Th>{t('priceAdmin.categories.beds')}</Table.Th>
                <Table.Th>{t('priceAdmin.categories.status')}</Table.Th>
                <Table.Th />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {categories.data.length === 0 && (
                <Table.Tr><Table.Td colSpan={5}>{t('priceAdmin.categories.empty')}</Table.Td></Table.Tr>
              )}
              {categories.data.map((c) => (
                <Table.Tr key={c.id} data-testid="category-row">
                  <Table.Td>{c.code}</Table.Td>
                  <Table.Td><Text fw={600}>{c.name}</Text></Table.Td>
                  <Table.Td>{c.bedCount}</Table.Td>
                  <Table.Td>{c.active === false ? t('priceAdmin.categories.inactive') : t('priceAdmin.categories.active')}</Table.Td>
                  <Table.Td>
                    <Group gap="xs" justify="flex-end">
                      <WriteAction>
                        <Button size="xs" variant="default" aria-label={`${t('priceAdmin.categories.edit')} ${c.name}`} onClick={() => { setMessage(null); toggle.reset(); setEditing(c); }}>
                          {t('priceAdmin.categories.edit')}
                        </Button>
                      </WriteAction>
                      <WriteAction>
                        <Button
                          size="xs"
                          variant="default"
                          loading={toggle.isPending && toggle.variables?.id === c.id}
                          aria-label={`${c.active === false ? t('priceAdmin.categories.activate') : t('priceAdmin.categories.deactivate')} ${c.name}`}
                          onClick={() => { setMessage(null); toggle.mutate(c); }}
                        >
                          {c.active === false ? t('priceAdmin.categories.activate') : t('priceAdmin.categories.deactivate')}
                        </Button>
                      </WriteAction>
                    </Group>
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Paper>
      )}
      {editing && (
        <CategoryForm
          key={editing === 'new' ? 'new' : editing.id}
          category={editing === 'new' ? null : editing}
          centreIds={centreIds}
          bases={bases.data ?? []}
          basesError={bases.error}
          onDone={afterChange}
          onCancel={() => setEditing(null)}
        />
      )}
    </Stack>
  );
}

interface FormProps {
  category: RoomCategory | null;
  centreIds: number[];
  bases: { id?: number; name?: string }[];
  basesError: unknown;
  onDone: (message: string) => void;
  onCancel: () => void;
}

function CategoryForm({ category, centreIds, bases, basesError, onDone, onCancel }: FormProps) {
  const { t } = useTranslation();
  const [form, setForm] = useState<FormState>({
    centreId: String(category?.centreId ?? centreIds[0] ?? ''),
    baseCategoryId: String(category?.baseCategoryId ?? ''),
    code: category?.code ?? '',
    name: category?.name ?? '',
    bedCount: category?.bedCount ?? 1,
  });
  const [showErrors, setShowErrors] = useState(false);
  const save = useMutation({
    mutationFn: () =>
      category
        ? patchRoomCategory(category.id as number, {
            code: form.code,
            name: form.name.trim(),
            bedCount: Number(form.bedCount),
            version: category.version,
          })
        : createRoomCategory({
            centreId: Number(form.centreId),
            baseCategoryId: Number(form.baseCategoryId),
            code: form.code,
            name: form.name.trim(),
            bedCount: Number(form.bedCount),
          }),
    onSuccess: () => onDone(category ? t('priceAdmin.categories.updated') : t('priceAdmin.categories.created')),
  });

  const codeValid = CODE_FORMAT.test(form.code);
  const bedsValid = form.bedCount !== '' && Number.isInteger(form.bedCount) && form.bedCount > 0;
  const valid =
    codeValid && bedsValid && form.name.trim() !== '' && (category !== null || (form.centreId !== '' && form.baseCategoryId !== ''));
  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
    save.reset();
  };

  return (
    <Paper withBorder radius="lg" p="md" bg="white" data-testid="category-form">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          if (!valid) return setShowErrors(true);
          save.mutate();
        }}
      >
        <Stack gap="sm">
          {category === null && (
            <>
              {centreIds.length > 0 ? (
                <NativeSelect
                  label={t('priceAdmin.categories.centre')}
                  value={form.centreId}
                  onChange={(e) => set('centreId', e.currentTarget.value)}
                  data={centreIds.map((id) => ({ value: String(id), label: t('priceAdmin.categories.centreN', { id }) }))}
                />
              ) : (
                <NumberInput
                  label={t('priceAdmin.categories.centre')}
                  hideControls
                  allowDecimal={false}
                  value={form.centreId === '' ? '' : Number(form.centreId)}
                  onChange={(v) => set('centreId', v === '' ? '' : String(v))}
                />
              )}
              <NativeSelect
                label={t('priceAdmin.categories.base')}
                value={form.baseCategoryId}
                error={showErrors && form.baseCategoryId === '' ? t('priceAdmin.categories.required') : undefined}
                onChange={(e) => set('baseCategoryId', e.currentTarget.value)}
                data={[{ value: '', label: '–' }, ...bases.map((b) => ({ value: String(b.id), label: b.name ?? String(b.id) }))]}
              />
              {basesError ? <ProblemAlert error={basesError} testId="base-categories-error" /> : null}
            </>
          )}
          <TextInput
            label={t('priceAdmin.categories.code')}
            description={t('priceAdmin.categories.codeHelp')}
            value={form.code}
            error={showErrors && !codeValid ? t('priceAdmin.categories.codeHelp') : undefined}
            onChange={(e) => set('code', e.currentTarget.value)}
          />
          <TextInput
            label={t('priceAdmin.name')}
            value={form.name}
            maxLength={200}
            error={showErrors && form.name.trim() === '' ? t('priceAdmin.categories.required') : undefined}
            onChange={(e) => set('name', e.currentTarget.value)}
          />
          <NumberInput
            label={t('priceAdmin.categories.beds')}
            min={1}
            allowDecimal={false}
            value={form.bedCount}
            error={showErrors && !bedsValid ? t('priceAdmin.categories.bedsHelp') : undefined}
            onChange={(v) => set('bedCount', v === '' ? '' : Number(v))}
          />
          {save.error ? <ProblemAlert error={save.error} testId="category-error" /> : null}
          <Group>
            <WriteAction>
              <Button type="submit" loading={save.isPending}>{category ? t('priceAdmin.save') : t('priceAdmin.create')}</Button>
            </WriteAction>
            <Button variant="default" onClick={onCancel}>{t('priceAdmin.cancel')}</Button>
          </Group>
        </Stack>
      </form>
    </Paper>
  );
}
