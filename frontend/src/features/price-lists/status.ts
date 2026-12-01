import type { PriceList } from '../../shared/api/priceLists';

export const STATUS_COLOR: Record<PriceList['status'], string> = { DRAFT: 'gray', ACTIVE: 'teal', ARCHIVED: 'dark' };
