-- Transferts de fichiers entre membres du staff (page « Transferts » du panel) : envois, fichiers, destinataires.
-- Généré hors ligne : prisma migrate diff depuis le schéma du 25/12 (après 20261225130000_session_double_auth).
-- Aucune donnée existante n'est touchée.

-- CreateEnum
CREATE TYPE "TransfertEtat" AS ENUM ('PREPARATION', 'DISPONIBLE', 'EFFACE');

-- CreateEnum
CREATE TYPE "TransfertFin" AS ENUM ('RECUPERE', 'EXPIRE', 'RETIRE', 'ABANDONNE');

-- CreateTable
CREATE TABLE "Transfert" (
    "id" TEXT NOT NULL,
    "expediteurId" TEXT NOT NULL,
    "message" TEXT,
    "equipe" BOOLEAN NOT NULL DEFAULT false,
    "etat" "TransfertEtat" NOT NULL DEFAULT 'PREPARATION',
    "fin" "TransfertFin",
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "envoyeLe" TIMESTAMP(3),
    "expireLe" TIMESTAMP(3),
    "effaceLe" TIMESTAMP(3),

    CONSTRAINT "Transfert_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "TransfertFichier" (
    "id" TEXT NOT NULL,
    "transfertId" TEXT NOT NULL,
    "ordre" INTEGER NOT NULL,
    "nom" TEXT NOT NULL,
    "taille" INTEGER NOT NULL,
    "sha256" TEXT,
    "recuLe" TIMESTAMP(3),

    CONSTRAINT "TransfertFichier_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "TransfertDestinataire" (
    "transfertId" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "telecharges" TEXT[] DEFAULT ARRAY[]::TEXT[],
    "telechargeLe" TIMESTAMP(3),
    "confirmeLe" TIMESTAMP(3),

    CONSTRAINT "TransfertDestinataire_pkey" PRIMARY KEY ("transfertId","userId")
);

-- CreateIndex
CREATE INDEX "Transfert_etat_expireLe_idx" ON "Transfert"("etat", "expireLe");

-- CreateIndex
CREATE INDEX "Transfert_expediteurId_createdAt_idx" ON "Transfert"("expediteurId", "createdAt");

-- CreateIndex
CREATE INDEX "TransfertFichier_transfertId_idx" ON "TransfertFichier"("transfertId");

-- CreateIndex
CREATE INDEX "TransfertDestinataire_userId_confirmeLe_idx" ON "TransfertDestinataire"("userId", "confirmeLe");

-- AddForeignKey
ALTER TABLE "Transfert" ADD CONSTRAINT "Transfert_expediteurId_fkey" FOREIGN KEY ("expediteurId") REFERENCES "User"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "TransfertFichier" ADD CONSTRAINT "TransfertFichier_transfertId_fkey" FOREIGN KEY ("transfertId") REFERENCES "Transfert"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "TransfertDestinataire" ADD CONSTRAINT "TransfertDestinataire_transfertId_fkey" FOREIGN KEY ("transfertId") REFERENCES "Transfert"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "TransfertDestinataire" ADD CONSTRAINT "TransfertDestinataire_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

