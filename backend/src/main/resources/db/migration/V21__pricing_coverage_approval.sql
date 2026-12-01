-- Číslo potvrdenia poisťovne na krytí hosťa (docs/HLD-cenotvorba.md kap. 4, reservation_guest_coverage).
ALTER TABLE reservation_guest_coverage ADD COLUMN approval_no VARCHAR(50) NULL;
