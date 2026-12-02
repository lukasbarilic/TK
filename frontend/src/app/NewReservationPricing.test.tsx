import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { NewReservationPage } from '../features/reservations';
import { samplePlan } from '../features/plan/testData';
import type { PriceView } from '../shared/api/pricing';
import { connection } from '../shared/offline';
import { originState } from '../shared/navigation/origin';
import { platform } from '../shared/platform';
import { mockApi, receptionist } from '../shared/test/handlers';
import { renderWithProviders } from '../shared/test/render';
import { server } from '../shared/test/server';

const clerk = {
  ...receptionist,
  permissions: [...(receptionist.permissions ?? []), { code: 'RESERVATION_EDIT' }, { code: 'PRICE_VIEW' }, { code: 'PRICE_EDIT' }],
};

type Json = Record<string, unknown>;
interface QuoteGuest { birthDate?: string; coverage?: { payerId: number; dateFrom: string; dateTo: string } }
interface QuotePkg { guestIndex?: number; packageId: number; dateFrom?: string; dateTo?: string }
interface QuoteReq { categoryId: number; dateFrom: string; dateTo: string; payerId?: number; guests: QuoteGuest[]; packages?: QuotePkg[] }

let quotes: QuoteReq[] = [];
let cardPosts: Json[] = [];
let coveragePuts: { guestId: string; body: Json }[] = [];
let packagePuts: Json[] = [];
let savedCoverage: { guestId: number; payerId: number; dateFrom: string; dateTo: string } | undefined;

const nightsOf = (from: string, to: string) => Math.round((Date.parse(to) - Date.parse(from)) / 86_400_000);

/**
 * Fiktívny výpočet ceny, spoločný pre ponuku aj uloženú kartu (na serveri ich počíta ten istý kalkulátor):
 * noc 60 € (kategória 2) alebo 90 € (kategória 3); pacient s krytím má noci v schválenom období za 0 € pre klienta
 * (hradí poisťovňa 48 €) a výhradné užívanie izby je doplnkový balík 30 € za noc.
 */
function calc(a: { categoryId: number; from: string; to: string; guests: { id: number; coverage?: { dateFrom: string; dateTo: string } }[] }): PriceView {
  const nights = nightsOf(a.from, a.to);
  const rate = a.categoryId === 3 ? 90 : 60;
  const lines: NonNullable<PriceView['lines']> = [];
  let client = 0;
  let payer = 0;
  for (const g of a.guests) {
    const covered = g.coverage ? Math.max(0, nightsOf(g.coverage.dateFrom, g.coverage.dateTo)) : 0;
    if (covered > 0) {
      lines.push({ id: g.id * 10, kind: 'COVERAGE', guestId: g.id, dateFrom: g.coverage?.dateFrom, dateTo: g.coverage?.dateTo, nights: covered, amount: covered * 48 });
      lines.push({ id: g.id * 10 + 1, kind: 'ADDON', guestId: g.id, dateFrom: a.from, dateTo: a.to, nights, amount: nights * 30, note: 'Výhradné užívanie izby' });
      payer += covered * 48;
      client += nights * 30 + (nights - covered) * rate;
      if (nights > covered) lines.push({ id: g.id * 10 + 2, kind: 'ACCOMMODATION', guestId: g.id, nights: nights - covered, amount: (nights - covered) * rate });
    } else {
      lines.push({ id: g.id * 10, kind: 'ACCOMMODATION', guestId: g.id, dateFrom: a.from, dateTo: a.to, nights, amount: nights * rate });
      client += nights * rate;
    }
  }
  return { total: client + payer, totalClient: client, totalPayer: payer, lines, warnings: [] };
}

function mockServer() {
  quotes = [];
  cardPosts = [];
  coveragePuts = [];
  packagePuts = [];
  savedCoverage = undefined;
  mockApi(clerk);
  server.use(
    http.get('/api/client-config', () => HttpResponse.json({ offline: { planDaysBack: 1, planDaysAhead: 14 } })),
    http.get('/api/me/preferences/:key', () => HttpResponse.json({}, { status: 404 })),
    http.get('/api/accommodation-plan', () => HttpResponse.json(samplePlan())),
    http.get('/api/catalog/room-categories', () => HttpResponse.json([{ id: 2, code: 'K2', name: 'dvojlôžková' }, { id: 3, code: 'K1', name: 'jednolôžková' }])),
    http.get('/api/catalog/payers', () =>
      HttpResponse.json([
        { id: 7, code: 'SELF', name: 'Samoplatca Demo', type: 'SELF', active: true },
        { id: 8, code: 'POIST', name: 'Poisťovňa Ukážková', type: 'INSURER', active: true },
      ]),
    ),
    http.get('/api/rooms/available', () => HttpResponse.json([])),
    http.get('/api/catalog/packages', () =>
      HttpResponse.json([
        { id: 7, code: 'BAL-ZAK', name: 'Základný pobyt', kind: 'STANDARD', minNights: 3 },
        { id: 9, code: 'BAL-DOP', name: 'Výhradné užívanie izby', kind: 'ADDON', addonType: 'EXCLUSIVE_USE' },
      ]),
    ),
    http.get('/api/reservations/502/packages', () => HttpResponse.json([])),
    http.put('/api/reservations/502/packages', async ({ request }) => {
      packagePuts.push((await request.json()) as Json);
      return HttpResponse.json([]);
    }),
    http.post('/api/pricing/quote', async ({ request }) => {
      const body = (await request.json()) as QuoteReq;
      quotes.push(body);
      return HttpResponse.json(
        calc({ categoryId: body.categoryId, from: body.dateFrom, to: body.dateTo, guests: body.guests.map((g, i) => ({ id: i + 1, coverage: g.coverage })) }),
      );
    }),
    http.post('/api/reservations', async ({ request }) => {
      cardPosts.push((await request.json()) as Json);
      return HttpResponse.json(
        { id: 502, reservationNumber: 'R-2026-0502', status: 'RESERVED', version: 0, guests: [{ id: 101 }, { id: 102 }] },
        { status: 201 },
      );
    }),
    http.put('/api/reservations/502/guests/:guestId/coverage', async ({ request, params }) => {
      const body = (await request.json()) as { payerId: number; dateFrom: string; dateTo: string };
      coveragePuts.push({ guestId: String(params.guestId), body });
      savedCoverage = { guestId: Number(params.guestId) - 100, ...body };
      return HttpResponse.json({ guestId: Number(params.guestId), ...body });
    }),
    // Uložená cena karty = ten istý výpočet nad údajmi karty a uloženým krytím.
    http.get('/api/reservations/502/price', () => {
      const post = cardPosts[0] as { arrivalDate: string; departureDate: string; bookedCategoryId: number; guests: Json[] };
      return HttpResponse.json(
        calc({ categoryId: post.bookedCategoryId, from: post.arrivalDate, to: post.departureDate, guests: post.guests.map((_, i) => ({ id: i + 1, coverage: savedCoverage?.guestId === i + 1 ? savedCoverage : undefined })) }),
      );
    }),
    http.get('/api/reservations/502', () => HttpResponse.json({ id: 502 })),
  );
}

const renderForm = () =>
  renderWithProviders(
    <MemoryRouter initialEntries={[{ pathname: '/reservations/new', state: originState('Rezervačné karty', '/reservations') }]}>
      <Routes>
        <Route path="/reservations/new" element={<NewReservationPage me={clerk} />} />
        <Route path="/reservations/:id" element={<div data-testid="detail-stub" />} />
      </Routes>
    </MemoryRouter>,
  );

const addNewGuest = async (first: string, last: string, birthDate: string) => {
  await userEvent.click(screen.getByRole('button', { name: '+ Nový klient (nie je v zozname)' }));
  const row = screen.getAllByTestId('guest-form-row').at(-1) as HTMLElement;
  await userEvent.type(within(row).getByLabelText('Meno'), first);
  await userEvent.type(within(row).getByLabelText('Priezvisko'), last);
  fireEvent.change(within(row).getByLabelText('Dátum narodenia'), { target: { value: birthDate } });
  return row;
};
const fillStay = async (from = '2026-12-20', to = '2026-12-27') => {
  fireEvent.change(screen.getByLabelText('Od (príchod)'), { target: { value: from } });
  fireEvent.change(screen.getByLabelText('Do (odchod)'), { target: { value: to } });
  await screen.findByRole('option', { name: /K2/ });
  await userEvent.selectOptions(screen.getByLabelText('Kategória'), '2');
  await screen.findByRole('option', { name: 'Samoplatca Demo' });
  await userEvent.selectOptions(screen.getByLabelText('Platiteľ'), '7');
};

beforeEach(async () => {
  await platform.vault.create('recepcna.demo', 'heslo-demo');
});
afterEach(async () => {
  connection.reset('online');
  await platform.vault.lock();
  await platform.vault.wipe('recepcna.demo');
});

describe('Nová rezervácia – ponuka ceny, pacient a poisťovňa', () => {
  it('ponuka sa zobrazí po vyplnení vstupov a prepočíta sa pri zmene kategórie', async () => {
    mockServer();
    renderForm();
    expect(screen.getByTestId('quote-incomplete')).toBeInTheDocument();
    await addNewGuest('Anna', 'Ukážková', '1960-01-01');
    await fillStay();

    await waitFor(() => expect(screen.getByTestId('quote-total-client')).toHaveTextContent('420,00'));
    expect(quotes.at(-1)).toMatchObject({ categoryId: 2, dateFrom: '2026-12-20', dateTo: '2026-12-27', payerId: 7 });

    await userEvent.selectOptions(screen.getByLabelText('Kategória'), '3');
    await waitFor(() => expect(screen.getByTestId('quote-total-client')).toHaveTextContent('630,00'));
    expect(quotes.at(-1)?.categoryId).toBe(3);
  });

  it('pacient s poisťovňou: obdobie je predvolene termín karty, ponuka ukáže doplnkový balík a súčty', async () => {
    mockServer();
    renderForm();
    await addNewGuest('Anna', 'Ukážková', '1960-01-01');
    await fillStay();
    await userEvent.click(within(screen.getAllByTestId('guest-form-row')[0]).getByLabelText('Pacient'));
    await userEvent.selectOptions(await screen.findByLabelText('Poisťovňa'), '8');
    expect(screen.getByLabelText('Obdobie z potvrdenia od')).toHaveValue('2026-12-20');
    expect(screen.getByLabelText('Obdobie z potvrdenia do')).toHaveValue('2026-12-27');

    await waitFor(() => expect(screen.getByTestId('quote-total-payer')).toHaveTextContent('336,00'));
    expect(screen.getByTestId('quote-total-client')).toHaveTextContent('210,00');
    expect(screen.getByTestId('quote-addon')).toHaveTextContent('Výhradné užívanie izby');
    expect(quotes.at(-1)?.guests[0].coverage).toEqual({ payerId: 8, dateFrom: '2026-12-20', dateTo: '2026-12-27' });
  });

  it('cena v ponuke sa rovná cene uloženej po založení karty (aj s krytím a upraveným obdobím)', async () => {
    mockServer();
    renderForm();
    await addNewGuest('Anna', 'Ukážková', '1960-01-01');
    await addNewGuest('Boris', 'Ukážkový', '1962-02-02');
    await fillStay();
    await userEvent.click(within(screen.getAllByTestId('guest-form-row')[1]).getByLabelText('Pacient'));
    await userEvent.selectOptions(await screen.findByLabelText('Poisťovňa'), '8');
    fireEvent.change(screen.getByLabelText('Obdobie z potvrdenia do'), { target: { value: '2026-12-24' } });
    await userEvent.type(screen.getByLabelText('Číslo potvrdenia (voliteľné)'), 'XX000000');
    await waitFor(() => expect(quotes.at(-1)?.guests[1].coverage?.dateTo).toBe('2026-12-24'));
    await waitFor(() => expect(screen.getByTestId('quote-total-payer')).toHaveTextContent('192,00'));
    const quotedClient = screen.getByTestId('quote-total-client').textContent?.replace('Platí klient', '');
    const quotedPayer = screen.getByTestId('quote-total-payer').textContent?.replace('Platí poisťovňa', '');
    const lastQuote = quotes.at(-1);

    await userEvent.click(screen.getByTestId('save-card'));
    await screen.findByTestId('detail-stub');

    // krytie sa uložilo hosťovi, ktorý bol v ponuke pacientom (druhý hosť = ID 102)
    expect(coveragePuts).toEqual([{ guestId: '102', body: { payerId: 8, approvalNo: 'XX000000', dateFrom: '2026-12-20', dateTo: '2026-12-24' } }]);
    expect(lastQuote?.guests[1].coverage).toEqual({ payerId: 8, dateFrom: '2026-12-20', dateTo: '2026-12-24' });
    const saved = await (await fetch('/api/reservations/502/price')).json() as PriceView;
    const fmt = new Intl.NumberFormat('sk-SK', { style: 'currency', currency: 'EUR' });
    expect(fmt.format(saved.totalClient ?? 0)).toBe(quotedClient);
    expect(fmt.format(saved.totalPayer ?? 0)).toBe(quotedPayer);
  });

  it('karta bez dospelého hosťa sa neuloží a ponuka sa nepýta', async () => {
    mockServer();
    renderForm();
    await addNewGuest('Dieťa', 'Ukážkové', '2020-05-05');
    await fillStay();
    await userEvent.click(screen.getByTestId('save-card'));

    expect(await screen.findByTestId('guests-error')).toHaveTextContent('Karta musí mať aspoň jedného dospelého hosťa.');
    expect(cardPosts).toHaveLength(0);
    expect(quotes).toHaveLength(0);
  });

  it('pacient bez poisťovne nepustí uloženie', async () => {
    mockServer();
    renderForm();
    await addNewGuest('Anna', 'Ukážková', '1960-01-01');
    await fillStay();
    await userEvent.click(within(screen.getAllByTestId('guest-form-row')[0]).getByLabelText('Pacient'));
    await userEvent.click(screen.getByTestId('save-card'));

    expect(await screen.findByText('Vyberte poisťovňu.')).toBeInTheDocument();
    expect(cardPosts).toHaveLength(0);
  });

  it('vybraný balík hosťa vstúpi do ponuky a po založení karty sa uloží hosťovi s jeho ID', async () => {
    mockServer();
    renderForm();
    await addNewGuest('Anna', 'Ukážková', '1960-01-01');
    await addNewGuest('Boris', 'Ukážkový', '1962-02-02');
    await fillStay();

    await userEvent.click(screen.getByTestId('new-add-package'));
    await userEvent.selectOptions(await screen.findByLabelText('Balík'), '7');
    await userEvent.selectOptions(screen.getByLabelText('Hosť'), screen.getByRole('option', { name: 'Boris Ukážkový' }));
    expect(screen.getByLabelText('Od')).toHaveValue('2026-12-20');
    expect(screen.getByLabelText('Do')).toHaveValue('2026-12-27');
    await userEvent.click(screen.getByRole('button', { name: 'Uložiť balík' }));

    expect(await screen.findByTestId('new-package')).toHaveTextContent('Základný pobyt · Boris Ukážkový');
    await waitFor(() => expect(quotes.at(-1)?.packages).toEqual([{ guestIndex: 1, packageId: 7, dateFrom: '2026-12-20', dateTo: '2026-12-27' }]));

    await userEvent.click(screen.getByTestId('save-card'));
    await screen.findByTestId('detail-stub');
    expect(packagePuts).toEqual([{ packages: [{ guestId: 102, packageId: 7, dateFrom: '2026-12-20', dateTo: '2026-12-27' }] }]);
  });
});
