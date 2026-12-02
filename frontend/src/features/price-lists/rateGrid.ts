import type { Rate, RateCmd } from '../../shared/api/priceLists';

export interface Cell {
  id?: number;
  amount: number | '';
  extraBedAmount: number | '';
}

/** Riadok mriežky: kategória × balík × obsadenosť; bunky podľa sezóny. */
export interface GridRow {
  key: string;
  roomCategoryId: number | null;
  packageId: number | null;
  occupancy: number | null;
  unit: 'PER_NIGHT' | 'PER_STAY';
  nights: number | null;
  vatRate: number;
  cells: Record<number, Cell>;
}

const keyOf = (r: Rate) =>
  [r.roomCategoryId, r.packageId ?? '', r.occupancy ?? '', r.unit, r.nights ?? '', r.vatRate].join('|');

/** Zoskupí sadzby cenníka do riadkov mriežky (nič sa nestratí: riadok = rovnaké parametre, bunka = sezóna). */
export function toGrid(rates: Rate[]): GridRow[] {
  const rows = new Map<string, GridRow>();
  for (const r of rates) {
    const key = keyOf(r);
    let row = rows.get(key);
    if (!row) {
      row = {
        key,
        roomCategoryId: r.roomCategoryId,
        packageId: r.packageId ?? null,
        occupancy: r.occupancy ?? null,
        unit: r.unit,
        nights: r.nights ?? null,
        vatRate: r.vatRate,
        cells: {},
      };
      rows.set(key, row);
    }
    row.cells[r.seasonId] = { id: r.id, amount: r.amount, extraBedAmount: r.extraBedAmount ?? '' };
  }
  return [...rows.values()];
}

/** Vyplnené bunky mriežky ako sadzby na uloženie; prázdna bunka sadzbu neurčuje (vymaže sa). */
export function fromGrid(rows: GridRow[]): RateCmd[] {
  return rows.flatMap((row) =>
    Object.entries(row.cells).flatMap(([seasonId, cell]): RateCmd[] =>
      row.roomCategoryId === null || cell.amount === ''
        ? []
        : [
            {
              id: cell.id ?? null,
              seasonId: Number(seasonId),
              roomCategoryId: row.roomCategoryId,
              packageId: row.packageId,
              occupancy: row.occupancy,
              amount: cell.amount,
              extraBedAmount: cell.extraBedAmount === '' ? null : cell.extraBedAmount,
              unit: row.unit,
              nights: row.unit === 'PER_STAY' ? row.nights : null,
              vatRate: row.vatRate,
            },
          ],
    ),
  );
}

/** Riadok je úplný, ak má kategóriu a vyplnenú cenu aspoň v jednej sezóne; inak by sa pri uložení potichu zahodil. */
export function isRowComplete(row: GridRow): boolean {
  return row.roomCategoryId !== null && Object.values(row.cells).some((cell) => cell.amount !== '');
}
