-- Správa kategórií izieb (TK-71): nové oprávnenie pre ADMIN a SALES (Obchodné oddelenie).
INSERT INTO permission (code, module, description, has_limit) VALUES
 ('ROOM_CATEGORY_EDIT', 'catalog', 'Spravovať kategórie izieb (zakladať, upravovať, deaktivovať)', FALSE);

INSERT INTO role_permission (role_id, permission_code)
SELECT r.id, 'ROOM_CATEGORY_EDIT' FROM role r WHERE r.code IN ('ADMIN', 'SALES');
