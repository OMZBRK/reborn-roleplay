-- Avancées de l'équipe (page « Avancées » du panel) : texte en cours et réalisations de chaque membre du staff.
-- Généré hors ligne : prisma migrate diff depuis le schéma du 27/12 (après 20261227180000_transferts).
-- Aucune donnée existante n'est touchée.

-- CreateTable
CREATE TABLE "Avancee" (
    "userId" TEXT NOT NULL,
    "texte" TEXT NOT NULL,
    "depuis" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "Avancee_pkey" PRIMARY KEY ("userId")
);

-- CreateTable
CREATE TABLE "Realisation" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "titre" TEXT NOT NULL,
    "miniature" TEXT,
    "transfertId" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "Realisation_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE UNIQUE INDEX "Realisation_transfertId_key" ON "Realisation"("transfertId");

-- CreateIndex
CREATE INDEX "Realisation_userId_createdAt_idx" ON "Realisation"("userId", "createdAt");

-- AddForeignKey
ALTER TABLE "Avancee" ADD CONSTRAINT "Avancee_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "Realisation" ADD CONSTRAINT "Realisation_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "Realisation" ADD CONSTRAINT "Realisation_transfertId_fkey" FOREIGN KEY ("transfertId") REFERENCES "Transfert"("id") ON DELETE SET NULL ON UPDATE CASCADE;
