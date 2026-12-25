-- Grades de l'équipe (PANEL_V3 §5) : huit valeurs de plus, aucune ligne modifiée.
-- Migration seule, comme 20260828120000 : une valeur d'enum ne peut pas servir dans
-- la transaction qui l'ajoute. IF NOT EXISTS : rejouable après un arrêt en cours de route.

ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'TESTEUR';
ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'BUILDER';
ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'GRAPHISTE';
ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'SCENARISTE';
ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'COMMUNITY_MANAGER';
ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'ANIMATEUR';
ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'GAME_DESIGNER';
ALTER TYPE "Role" ADD VALUE IF NOT EXISTS 'RESPONSABLE';
