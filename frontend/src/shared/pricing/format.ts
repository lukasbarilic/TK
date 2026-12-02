const euro = new Intl.NumberFormat('sk-SK', { style: 'currency', currency: 'EUR' });

/** Suma v eurách („437,75 €“); chýbajúca hodnota sa berie ako 0. */
export const fmtEuro = (n: number | undefined): string => euro.format(n ?? 0);

/** Deň ako „20. 12.“ z `YYYY-MM-DD`. */
export const fmtDay = (iso: string | undefined): string => {
  if (!iso) return '';
  const [, m, d] = iso.split('-');
  return `${Number(d)}. ${Number(m)}.`;
};

/** Obdobie ako „20. 12. – 27. 12.“. */
export const periodOf = (l: { dateFrom?: string; dateTo?: string }): string => `${fmtDay(l.dateFrom)} – ${fmtDay(l.dateTo)}`;
