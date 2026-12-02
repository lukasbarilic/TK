import type { Rate } from '../../shared/api/priceLists';
import { fromGrid, isRowComplete, toGrid } from './rateGrid';

const rate = (over: Partial<Rate>): Rate => ({
  id: 1, seasonId: 10, roomCategoryId: 5, packageId: null, occupancy: null, amount: 50, extraBedAmount: null,
  unit: 'PER_NIGHT', nights: null, vatRate: 5, ...over,
});

describe('mriežka sadzieb', () => {
  it('zoskupí sadzby kategórie do jedného riadku so stĺpcom na sezónu', () => {
    const rows = toGrid([rate({ id: 1, seasonId: 10, amount: 50 }), rate({ id: 2, seasonId: 11, amount: 70, extraBedAmount: 20 }), rate({ id: 3, roomCategoryId: 6 })]);
    expect(rows).toHaveLength(2);
    expect(rows[0].cells[10]).toEqual({ id: 1, amount: 50, extraBedAmount: '' });
    expect(rows[0].cells[11]).toEqual({ id: 2, amount: 70, extraBedAmount: 20 });
  });

  it('sadzby s inou obsadenosťou alebo DPH sa nezlúčia (nič sa nestratí)', () => {
    const rows = toGrid([rate({ id: 1 }), rate({ id: 2, occupancy: 2 }), rate({ id: 3, vatRate: 23 })]);
    expect(rows).toHaveLength(3);
  });

  it('spätná premena zachová id a vynechá prázdne bunky aj riadky bez kategórie', () => {
    const rows = toGrid([rate({ id: 1, seasonId: 10 }), rate({ id: 2, seasonId: 11 })]);
    rows[0].cells[11] = { id: 2, amount: '', extraBedAmount: '' };
    rows.push({ key: 'n', roomCategoryId: null, packageId: null, occupancy: null, unit: 'PER_NIGHT', nights: null, vatRate: 0, cells: { 10: { amount: 9, extraBedAmount: '' } } });
    const cmds = fromGrid(rows);
    expect(cmds).toEqual([
      { id: 1, seasonId: 10, roomCategoryId: 5, packageId: null, occupancy: null, amount: 50, extraBedAmount: null, unit: 'PER_NIGHT', nights: null, vatRate: 5 },
    ]);
  });

  it('počet nocí sa posiela len pri sadzbe za pobyt', () => {
    const [row] = toGrid([rate({ unit: 'PER_STAY', nights: 7 })]);
    expect(fromGrid([row])[0].nights).toBe(7);
    expect(fromGrid([{ ...row, unit: 'PER_NIGHT' }])[0].nights).toBeNull();
  });

  it('riadok je úplný len s kategóriou a aspoň jednou cenou', () => {
    const base = { key: 'n', packageId: null, occupancy: null, unit: 'PER_NIGHT' as const, nights: null, vatRate: 0 };
    expect(isRowComplete({ ...base, roomCategoryId: 5, cells: {} })).toBe(false);
    expect(isRowComplete({ ...base, roomCategoryId: 5, cells: { 10: { amount: '', extraBedAmount: 3 } } })).toBe(false);
    expect(isRowComplete({ ...base, roomCategoryId: null, cells: { 10: { amount: 9, extraBedAmount: '' } } })).toBe(false);
    expect(isRowComplete({ ...base, roomCategoryId: 5, cells: { 10: { amount: 0, extraBedAmount: '' } } })).toBe(true);
  });
});
