// Kľúče TanStack Query; dopĺňajú sa s jednotlivými funkciami.
export const queryKeys = {
  me: ['me'] as const,
  receptions: ['receptions'] as const,
  businessDay: (receptionId: number) => ['business-day', receptionId] as const,
  clientConfig: ['client-config'] as const,
  adminUsers: ['admin', 'users'] as const,
  auditEvents: (filter: object, page: number) => ['audit', 'events', filter, page] as const,
  auditEvent: (id: number) => ['audit', 'event', id] as const,
  auditAccess: (clientId: number, page: number) => ['audit', 'access', clientId, page] as const,
  plan: ['plan'] as const,
  prices: ['price'] as const,
  price: (reservationId: number) => ['price', reservationId] as const,
  coverage: (reservationId: number, guestId: number) => ['price', reservationId, 'coverage', guestId] as const,
  reservationPackages: (reservationId: number) => ['price', reservationId, 'packages'] as const,
  preference: (key: string) => ['preference', key] as const,
};
