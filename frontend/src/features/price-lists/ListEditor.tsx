import { Alert, Button, Checkbox, Group, Loader, NativeSelect, NumberInput, Paper, Table, Text, TextInput } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { WriteAction } from '../../shared/offline';
import { ProblemAlert } from './ProblemAlert';

export interface Option {
  value: string;
  label: string;
  /** Zobrazí sa (napr. neaktívna kategória v existujúcej sadzbe), ale nedá sa vybrať. */
  disabled?: boolean;
}

export interface Field {
  key: string;
  label: string;
  kind: 'text' | 'number' | 'date' | 'select' | 'bool' | 'multi';
  options?: Option[];
  /** Pri `select`: ponúknuť prázdnu voľbu (hodnota `null`). */
  optional?: boolean;
  /** Pri `text`: pole sa po založení riadku už nemení (napr. kód). */
  lockedWhen?: (row: Record<string, unknown>) => boolean;
}

interface Props<C extends object> {
  testId: string;
  fields: Field[];
  rows: C[];
  onChange: (rows: C[]) => void;
  newRow: () => C;
  readOnly: boolean;
  loading?: boolean;
  loadError?: unknown;
  dirty: boolean;
  saving: boolean;
  saved: boolean;
  saveError?: unknown;
  onSave: () => void;
  onDiscard: () => void;
  /** Popis riadku pre čítačky obrazovky a tlačidlo Odstrániť. */
  rowLabel: (row: C, index: number) => string;
}

const asRecord = (row: object) => row as Record<string, unknown>;

/** Tabuľka s editovateľnými riadkami jedného zoznamu; v režime len na čítanie sú polia neaktívne a chýbajú tlačidlá zápisu. */
export function ListEditor<C extends object>(p: Props<C>) {
  const { t } = useTranslation();
  const set = (i: number, key: string, value: unknown) =>
    p.onChange(p.rows.map((r, idx) => (idx === i ? ({ ...r, [key]: value } as C) : r)));

  const cell = (f: Field, row: C, i: number) => {
    const rec = asRecord(row);
    const label = `${f.label} – ${p.rowLabel(row, i)}`;
    const value = rec[f.key];
    switch (f.kind) {
      case 'number':
        return (
          <NumberInput
            aria-label={label}
            hideControls
            disabled={p.readOnly}
            value={typeof value === 'number' ? value : ''}
            onChange={(v) => set(i, f.key, v === '' ? null : Number(v))}
            w={110}
          />
        );
      case 'date':
        return (
          <TextInput
            aria-label={label}
            type="date"
            disabled={p.readOnly}
            value={typeof value === 'string' ? value : ''}
            onChange={(e) => set(i, f.key, e.currentTarget.value === '' ? null : e.currentTarget.value)}
          />
        );
      case 'select':
        return (
          <NativeSelect
            aria-label={label}
            disabled={p.readOnly}
            value={value === null || value === undefined ? '' : String(value)}
            onChange={(e) => {
              const v = e.currentTarget.value;
              const numeric = f.options?.every((o) => o.value !== '' && !Number.isNaN(Number(o.value)));
              set(i, f.key, v === '' ? null : numeric ? Number(v) : v);
            }}
            data={[...(f.optional ? [{ value: '', label: '–' }] : []), ...(f.options ?? [])]}
          />
        );
      case 'bool':
        return (
          <Checkbox
            aria-label={label}
            disabled={p.readOnly}
            checked={value === true}
            onChange={(e) => set(i, f.key, e.currentTarget.checked)}
          />
        );
      case 'multi': {
        const selected = Array.isArray(value) ? (value as number[]).map(String) : [];
        return (
          <Checkbox.Group
            value={selected}
            onChange={(v) => set(i, f.key, v.map(Number))}
            aria-label={label}
          >
            <Group gap="xs">
              {(f.options ?? []).map((o) => (
                <Checkbox key={o.value} value={o.value} label={o.label} disabled={p.readOnly} size="xs" aria-label={`${o.label} – ${p.rowLabel(row, i)}`} />
              ))}
            </Group>
          </Checkbox.Group>
        );
      }
      default:
        return (
          <TextInput
            aria-label={label}
            disabled={p.readOnly || (f.lockedWhen?.(rec) ?? false)}
            value={typeof value === 'string' ? value : ''}
            onChange={(e) => set(i, f.key, e.currentTarget.value)}
          />
        );
    }
  };

  if (p.loading) return <Loader size="sm" />;
  if (p.loadError) return <ProblemAlert error={p.loadError} />;

  return (
    <div data-testid={p.testId}>
      <Paper withBorder radius="lg" bg="white" style={{ overflowX: 'auto' }}>
        <Table>
          <Table.Thead>
            <Table.Tr>
              {p.fields.map((f) => (
                <Table.Th key={f.key}>{f.label}</Table.Th>
              ))}
              {!p.readOnly && <Table.Th />}
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {p.rows.map((row, i) => (
              <Table.Tr key={i} data-testid={`${p.testId}-row`}>
                {p.fields.map((f) => (
                  <Table.Td key={f.key}>{cell(f, row, i)}</Table.Td>
                ))}
                {!p.readOnly && (
                  <Table.Td>
                    <WriteAction>
                      <Button
                        size="xs"
                        variant="default"
                        color="red"
                        aria-label={`${t('priceAdmin.remove')} ${p.rowLabel(row, i)}`}
                        onClick={() => p.onChange(p.rows.filter((_, idx) => idx !== i))}
                      >
                        {t('priceAdmin.remove')}
                      </Button>
                    </WriteAction>
                  </Table.Td>
                )}
              </Table.Tr>
            ))}
            {p.rows.length === 0 && (
              <Table.Tr>
                <Table.Td colSpan={p.fields.length + 1}>
                  <Text c="dimmed">{t('priceAdmin.empty')}</Text>
                </Table.Td>
              </Table.Tr>
            )}
          </Table.Tbody>
        </Table>
      </Paper>
      {!p.readOnly && (
        <Group mt="sm">
          <WriteAction>
            <Button variant="default" onClick={() => p.onChange([...p.rows, p.newRow()])}>
              + {t('priceAdmin.addRow')}
            </Button>
          </WriteAction>
          <WriteAction>
            <Button onClick={p.onSave} loading={p.saving} disabled={!p.dirty}>
              {t('priceAdmin.save')}
            </Button>
          </WriteAction>
          {p.dirty && (
            <Button variant="subtle" onClick={p.onDiscard}>
              {t('priceAdmin.discard')}
            </Button>
          )}
          {p.saved && !p.dirty && <Alert color="teal" py={4} data-testid={`${p.testId}-saved`}>{t('priceAdmin.saved')}</Alert>}
        </Group>
      )}
      {p.saveError ? <div style={{ marginTop: 8 }}><ProblemAlert error={p.saveError} testId={`${p.testId}-error`} /></div> : null}
    </div>
  );
}
