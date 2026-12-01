-- Správu cenníkov, balíkov, úhrad a vekových skupín má podľa docs/HLD-cenotvorba.md kap. 8
-- výlučne Obchodné oddelenie (a administrátor); vedúca recepcie cenníky len číta (TK-60).
-- V18 sa nemení, oprávnenie sa odoberá novou migráciou.
DELETE FROM role_permission
WHERE permission_code = 'PRICE_LIST_EDIT'
  AND role_id = (SELECT id FROM role WHERE code = 'RECEPTION_MANAGER');
