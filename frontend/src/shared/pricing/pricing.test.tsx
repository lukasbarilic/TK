import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import type { PriceView } from '../api/pricing';
import { renderWithProviders } from '../test/render';
import { server } from '../test/server';
import { ClientTotal } from './ClientTotal';
import { CoverageEditModal } from './CoverageEditModal';
import { GuestCoverageLabel } from './GuestCoverageLabel';
import { PriceSection } from './PriceSection';
import { withPriceDiff } from './priceDiff';
import { coverageOf } from './priceModel';

// Fiktívna karta: pacient (hosť 1) hradený poisťovňou 20.–27. 12., sprievod (hosť 2) samoplatca.
const price: PriceView = {
  reservationId: 912, stale: false, locked: false, total: 773.75, totalClient: 437.75, totalPayer: 336,
  lines: [
    { id: 1, kind: 'COVERAGE', guestId: 1, dateFrom: '2026-12-20', dateTo: '2026-12-27', nights: 7, amount: 336, payerId: 5 },
    { id: 2, kind: 'ACCOMMODATION', guestId: 2, dateFrom: '2026-12-20', dateTo: '2026-12-24', nights: 4, amount: 220 },
    { id: 3, kind: 'SURCHARGE', amount: 15, nights: 0 },
  ],
  warnings: [],
};
const guests = [{ id: 1, name: 'Ukážková Anna' }, { id: 2, name: 'Ukážkový Boris' }];
const mockPrice = (p: PriceView) => server.use(http.get('/api/reservations/912/price', () => HttpResponse.json(p)));

describe('coverageOf', () => {
  it('odvodí obdobie krytia z riadkov COVERAGE a deň, od ktorého platí klient', () => {
    const p = { ...price, warnings: [{ code: 'COVERAGE_ENDED', guestId: 1, date: '2026-12-27' }] };
    expect(coverageOf(p, 1)).toEqual({ from: '2026-12-20', to: '2026-12-27', clientFrom: '2026-12-27' });
    expect(coverageOf(p, 2)).toBeUndefined();
  });
});

describe('GuestCoverageLabel', () => {
  it('ukáže poisťovňu s obdobím, samoplatcu a dni mimo obdobia', () => {
    const p = { ...price, warnings: [{ code: 'COVERAGE_ENDED', guestId: 1, date: '2026-12-27' }] };
    renderWithProviders(
      <>
        <GuestCoverageLabel price={p} guestId={1} muted="gray" />
        <GuestCoverageLabel price={p} guestId={2} muted="gray" />
      </>,
    );
    const texts = screen.getAllByTestId('guest-coverage-text').map((e) => e.textContent);
    expect(texts).toEqual(['Poisťovňa · 20. 12. – 27. 12.', 'Samoplatca']);
    expect(screen.getByTestId('guest-coverage-extra')).toHaveTextContent('Od 27. 12. platí klient');
  });
});

describe('ClientTotal', () => {
  it('pri plne hradenom pacientovi ukáže 0,00 €', async () => {
    mockPrice({ ...price, totalClient: 0 });
    renderWithProviders(<ClientTotal reservationId={912} canView />);
    expect(await screen.findByTestId('client-total')).toHaveTextContent(/Platí klient:\s*0,00\s*€/);
  });

  it('bez oprávnenia nič nezobrazí ani nevolá server', () => {
    renderWithProviders(<ClientTotal reservationId={912} canView={false} />);
    expect(screen.queryByTestId('client-total')).toBeNull();
  });
});

describe('PriceSection', () => {
  it('ukáže riadky po hosťoch, súčty klienta a poisťovne', async () => {
    mockPrice(price);
    renderWithProviders(<PriceSection reservationId={912} guests={guests} canView canEdit={false} />);
    const groups = await screen.findAllByTestId('price-guest');
    expect(groups).toHaveLength(3);
    expect(within(groups[0]).getByText('Ukážková Anna')).toBeInTheDocument();
    expect(within(groups[0]).getByTestId('price-line')).toHaveTextContent(/Hradený balík.*platí poisťovňa/);
    expect(screen.getByTestId('price-total-client')).toHaveTextContent(/437,75\s*€/);
    expect(screen.getByTestId('price-total-payer')).toHaveTextContent(/336,00\s*€/);
    expect(screen.queryByTestId('price-stale')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Prepočítať' })).toBeNull();
  });

  it('upozorní „Cena nie je aktuálna“ a prepočet obnoví cenu', async () => {
    let stale = true;
    server.use(
      http.get('/api/reservations/912/price', () => HttpResponse.json({ ...price, stale })),
      http.post('/api/reservations/912/price/recalculate', () => {
        stale = false;
        return HttpResponse.json({ ...price, stale });
      }),
    );
    renderWithProviders(<PriceSection reservationId={912} guests={guests} canView canEdit />);
    expect(await screen.findByTestId('price-stale')).toHaveTextContent('Cena nie je aktuálna');
    await userEvent.click(screen.getByRole('button', { name: 'Prepočítať' }));
    await waitFor(() => expect(screen.queryByTestId('price-stale')).toBeNull());
  });

  it('potvrdí navrhnuté balíky a odoberie navrhnutý balík', async () => {
    mockPrice(price);
    const packages = [
      { id: 10, guestId: 1, packageId: 7, dateFrom: '2026-12-20', dateTo: '2026-12-27', source: 'AUTO' },
      { id: 11, guestId: 2, packageId: 8, dateFrom: '2026-12-20', dateTo: '2026-12-27', source: 'MANUAL' },
    ];
    const bodies: unknown[] = [];
    server.use(
      http.get('/api/reservations/912/packages', () => HttpResponse.json(packages)),
      http.put('/api/reservations/912/packages', async ({ request }) => {
        bodies.push(await request.json());
        return HttpResponse.json(packages.map((p) => ({ ...p, source: 'MANUAL' })));
      }),
    );
    renderWithProviders(<PriceSection reservationId={912} guests={guests} canView canEdit />);
    expect(await screen.findAllByTestId('suggested-package')).toHaveLength(1);

    await userEvent.click(screen.getByTestId('confirm-packages'));
    await waitFor(() => expect(bodies).toHaveLength(1));
    expect((bodies[0] as { packages: unknown[] }).packages).toHaveLength(2);

    await userEvent.click(screen.getByRole('button', { name: 'Odobrať' }));
    await waitFor(() => expect(bodies).toHaveLength(2));
    expect((bodies[1] as { packages: { packageId: number }[] }).packages.map((p) => p.packageId)).toEqual([8]);
  });
});

const catalog = [
  { id: 7, code: 'BAL-ZAK', name: 'Základný pobyt', kind: 'STANDARD', minNights: 3, maxNights: 21 },
  { id: 8, code: 'BAL-HRA', name: 'Hradený pobyt Ukážka', kind: 'COVERED', minNights: 7 },
  { id: 9, code: 'BAL-DOP', name: 'Výhradné užívanie izby', kind: 'ADDON', addonType: 'EXCLUSIVE_USE' },
];

describe('PriceSection – balíky karty', () => {
  const stored = [
    { id: 10, guestId: 1, packageId: 7, dateFrom: '2026-12-20', dateTo: '2026-12-27', source: 'MANUAL' },
    { id: 11, packageId: 99, dateFrom: '2026-12-21', dateTo: '2026-12-23', source: 'AUTO' },
  ];
  let puts: { packages: { guestId?: number; packageId: number; dateFrom: string; dateTo: string }[] }[];
  let current: typeof stored;

  const setup = () => {
    puts = [];
    current = [...stored];
    mockPrice(price);
    server.use(
      http.get('/api/catalog/packages', () => HttpResponse.json(catalog)),
      http.get('/api/reservations/912/packages', () => HttpResponse.json(current)),
      http.put('/api/reservations/912/packages', async ({ request }) => {
        const body = (await request.json()) as (typeof puts)[number];
        puts.push(body);
        current = body.packages.map((p, i) => ({ id: 20 + i, ...p, source: 'MANUAL' }) as (typeof stored)[number]);
        return HttpResponse.json(current);
      }),
    );
    renderWithProviders(<PriceSection reservationId={912} guests={guests} canView canEdit dateFrom="2026-12-20" dateTo="2026-12-27" />);
  };

  it('ukáže názov z katalógu, hosťa alebo celú kartu, obdobie a zdroj; neaktívny balík ako „balík č. {id}“', async () => {
    setup();
    const manual = await screen.findByTestId('card-package');
    await waitFor(() => expect(manual).toHaveTextContent('Základný pobyt'));
    expect(manual).toHaveTextContent('Ukážková Anna');
    expect(manual).toHaveTextContent('20. 12. – 27. 12.');
    expect(manual).toHaveTextContent('ručný');
    const auto = screen.getByTestId('suggested-package');
    expect(auto).toHaveTextContent('balík č. 99');
    expect(auto).toHaveTextContent('Celá karta');
    expect(auto).toHaveTextContent('navrhnutý');
  });

  it('pridá balík z katalógu hosťovi s obdobím a pošle aj nezmenené balíky', async () => {
    setup();
    await userEvent.click(await screen.findByTestId('add-package'));
    const select = await screen.findByLabelText('Balík');
    expect(within(select).getAllByRole('option').map((o) => o.textContent)).toEqual(['Vyberte balík…', 'Základný pobyt', 'Hradený pobyt Ukážka', 'Výhradné užívanie izby']);
    await userEvent.selectOptions(select, '8');
    expect(screen.getByTestId('package-length')).toHaveTextContent('najmenej 7, najviac – nocí');
    await userEvent.selectOptions(screen.getByLabelText('Hosť'), '2');
    expect(screen.getByLabelText('Od')).toHaveValue('2026-12-20');
    expect(screen.getByLabelText('Do')).toHaveValue('2026-12-27');
    await userEvent.click(screen.getByRole('button', { name: 'Uložiť balík' }));
    await waitFor(() => expect(puts).toHaveLength(1));
    expect(puts[0].packages).toEqual([
      { guestId: 1, packageId: 7, dateFrom: '2026-12-20', dateTo: '2026-12-27' },
      { packageId: 99, dateFrom: '2026-12-21', dateTo: '2026-12-23' },
      { guestId: 2, packageId: 8, dateFrom: '2026-12-20', dateTo: '2026-12-27' },
    ]);
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('nedovolí obdobie mimo termínu karty', async () => {
    setup();
    await userEvent.click(await screen.findByTestId('add-package'));
    await userEvent.selectOptions(await screen.findByLabelText('Balík'), '7');
    fireEvent.change(screen.getByLabelText('Do'), { target: { value: '2026-12-30' } });
    expect(screen.getByRole('button', { name: 'Uložiť balík' })).toBeDisabled();
    expect(screen.getByText(/Obdobie musí byť v termíne karty/)).toBeInTheDocument();
  });

  it('zmení ručný balík a nahradí ho v zozname', async () => {
    setup();
    await userEvent.click(await screen.findByRole('button', { name: 'Upraviť: Základný pobyt' }));
    await userEvent.selectOptions(await screen.findByLabelText('Balík'), '9');
    fireEvent.change(screen.getByLabelText('Do'), { target: { value: '2026-12-25' } });
    await userEvent.click(screen.getByRole('button', { name: 'Uložiť balík' }));
    await waitFor(() => expect(puts).toHaveLength(1));
    expect(puts[0].packages).toEqual([
      { guestId: 1, packageId: 9, dateFrom: '2026-12-20', dateTo: '2026-12-25' },
      { packageId: 99, dateFrom: '2026-12-21', dateTo: '2026-12-23' },
    ]);
  });

  it('odobratie ručného balíka z dialógu pošle zoznam bez neho', async () => {
    setup();
    await userEvent.click(await screen.findByRole('button', { name: 'Upraviť: Základný pobyt' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Odobrať balík' }));
    await waitFor(() => expect(puts).toHaveLength(1));
    expect(puts[0].packages.map((p) => p.packageId)).toEqual([99]);
  });

  it('chyby API ukáže po slovensky (obdobie mimo karty, krátky pobyt, konflikt verzií)', async () => {
    setup();
    const failures = [
      { status: 400, body: { status: 400, code: 'VALIDATION_FAILED', detail: 'Obdobie balíka musí byť v termíne karty a jeho začiatok pred koncom.' }, text: /Obdobie balíka musí byť v termíne karty/ },
      { status: 422, body: { status: 422, code: 'PACKAGE_TOO_SHORT', detail: 'x' }, text: 'Pobyt je kratší, než vyžaduje vybraný balík.' },
      { status: 409, body: { status: 409, code: 'CONFLICT', detail: 'x' }, text: /medzitým zmenil iný používateľ/ },
    ];
    await userEvent.click(await screen.findByTestId('add-package'));
    await userEvent.selectOptions(await screen.findByLabelText('Balík'), '7');
    for (const f of failures) {
      server.use(http.put('/api/reservations/912/packages', () => HttpResponse.json(f.body, { status: f.status })));
      await userEvent.click(screen.getByRole('button', { name: 'Uložiť balík' }));
      expect(await screen.findByText(f.text)).toBeInTheDocument();
      await waitFor(() => expect(screen.getByRole('button', { name: 'Uložiť balík' })).not.toHaveAttribute('data-loading'));
    }
  });
});

describe('CoverageEditModal', () => {
  const payers = [
    { id: 5, code: 'POI', name: 'Poisťovňa Ukážková', type: 'INSURER', active: true },
    { id: 1, code: 'SELF', name: 'Samoplatca Demo', type: 'SELF', active: true },
  ];

  it('uloží krytie s vybranou poisťovňou a obdobím', async () => {
    const bodies: unknown[] = [];
    server.use(
      http.get('/api/reservations/912/guests/1/coverage', () => HttpResponse.json({ status: 404, code: 'NOT_FOUND' }, { status: 404 })),
      http.get('/api/catalog/payers', () => HttpResponse.json(payers)),
      http.put('/api/reservations/912/guests/1/coverage', async ({ request }) => {
        bodies.push(await request.json());
        return HttpResponse.json({ guestId: 1, payerId: 5, dateFrom: '2026-12-20', dateTo: '2026-12-27' });
      }),
    );
    const onClose = vi.fn();
    renderWithProviders(<CoverageEditModal reservationId={912} guestId={1} guestName="Ukážková Anna" defaultFrom="2026-12-20" defaultTo="2026-12-27" onClose={onClose} />);
    expect(await screen.findByRole('option', { name: 'Poisťovňa Ukážková' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'Samoplatca Demo' })).toBeNull();
    await userEvent.type(screen.getByLabelText('Číslo potvrdenia'), 'XX-000');
    await userEvent.click(screen.getByRole('button', { name: 'Uložiť krytie' }));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(bodies).toEqual([{ payerId: 5, approvalNo: 'XX-000', dateFrom: '2026-12-20', dateTo: '2026-12-27' }]);
  });

  it('odobratie krytia urobí z hosťa samoplatcu', async () => {
    let deleted = false;
    server.use(
      http.get('/api/reservations/912/guests/1/coverage', () => HttpResponse.json({ guestId: 1, payerId: 5, dateFrom: '2026-12-20', dateTo: '2026-12-27' })),
      http.get('/api/catalog/payers', () => HttpResponse.json(payers)),
      http.delete('/api/reservations/912/guests/1/coverage', () => {
        deleted = true;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const onClose = vi.fn();
    renderWithProviders(<CoverageEditModal reservationId={912} guestId={1} guestName="Ukážková Anna" onClose={onClose} />);
    await userEvent.click(await screen.findByRole('button', { name: 'Odobrať krytie' }));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(deleted).toBe(true);
  });
});

describe('withPriceDiff', () => {
  it('ohlási zmenu ceny po zmene ubytovania', async () => {
    const totals = [400, 450];
    server.use(http.get('/api/reservations/912/price', () => HttpResponse.json({ ...price, total: totals.shift() })));
    const onDiff = vi.fn();
    const result = await withPriceDiff(912, true, async () => 'ok', onDiff);
    expect(result).toBe('ok');
    expect(onDiff).toHaveBeenCalledWith({ before: 400, after: 450 });
  });

  it('chyba čítania ceny zmenu neovplyvní a bez oprávnenia sa cena nečíta', async () => {
    server.use(http.get('/api/reservations/912/price', () => HttpResponse.json({ status: 500 }, { status: 500 })));
    const onDiff = vi.fn();
    await expect(withPriceDiff(912, true, async () => 1, onDiff)).resolves.toBe(1);
    await expect(withPriceDiff(912, false, async () => 2, onDiff)).resolves.toBe(2);
    expect(onDiff).not.toHaveBeenCalled();
  });
});
