-- Double authentification liée à la session (PANEL_V3 §6.3) : date du code donné à la connexion.
-- Null pour les sessions existantes : leur titulaire se reconnecte au panel avec son code pour envoyer une commande.
ALTER TABLE "Session" ADD COLUMN "doubleAuthLe" TIMESTAMP(3);
