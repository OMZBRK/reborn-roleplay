'use client';

import { useState } from 'react';
import { Badge } from '@/components/ui/Badge';
import { Button, Mot } from '@/components/ui/Button';
import { Card, SectionTitre } from '@/components/ui/Card';
import { DataTable } from '@/components/ui/DataTable';
import { Field } from '@/components/ui/Field';
import { Callout } from '@/components/ui/States';
import { dateHeure, ilYa, nombre } from '@/lib/format';
import { useRaccourcis } from '@/lib/raccourcis';
import { GROUPES_BIOMES } from './biomes';
import styles from './creatures.module.css';
import { FenetreZone } from './FenetreZone';
import { LigneSuivi } from '@/components/pont/Ordres';
import { Pas } from './Pas';
import { BORNES, JOUEUR_CONSEILLE, cleZone, groupeChange, resumerGroupe, type Saisie } from './reglages';
import { TiroirGroupe } from './TiroirGroupe';
import type { Catalogue, Regles, ZoneInterdite } from './types';
import type { Reglages } from './useReglages';

/** Groupes dans l'ordre de la page, puis ceux que le serveur connaît en plus. */
const groupesAffiches = (catalogue: Catalogue) => [
  ...GROUPES_BIOMES.map((g) => ({ id: g.id, nom: catalogue.groupes.find((c) => c.id === g.id)?.nom ?? g.nom })),
  ...catalogue.groupes.filter((c) => !GROUPES_BIOMES.some((g) => g.id === c.id)),
];
type Groupe = { id: string; nom: string };

/** Onglet « Apparitions » : ce qui naît tout seul, où, et jusqu'à combien. */
export function Apparitions({
  regles,
  catalogue,
  reglages: r,
  peutRegler,
  ferme,
}: {
  /** Réglages en place sur le serveur. */
  regles: Regles;
  catalogue: Catalogue;
  reglages: Reglages;
  peutRegler: boolean;
  /** Serveur hors ligne ou panel coupé. */
  ferme: boolean;
}) {
  const [ouvert, setOuvert] = useState<string | null>(null);
  /** Zone interdite ouverte, ou une nouvelle. Pas son rang : un collègue peut enregistrer une autre liste entre-temps. */
  const [zone, setZone] = useState<ZoneInterdite | 'nouvelle' | null>(null);
  const saisie = r.affichee;
  const enPlace = r.enPlace;
  const modifiable = peutRegler && !ferme && !r.etape;
  const sale = r.modifs.length > 0;
  useRaccourcis([
    { touche: 's', ctrl: true, action: () => void (sale && modifiable && !ouvert && zone === null && r.enregistrer()) },
  ]);
  if (!saisie || !enPlace) return null;

  const groupes = groupesAffiches(catalogue);
  const tiroir = groupes.find((g) => g.id === ouvert);
  const mondes = [...new Set([...catalogue.mondes, ...saisie.mondes])];
  const changerZones = (f: (l: ZoneInterdite[]) => ZoneInterdite[]) =>
    r.changer((s) => ({ ...s, zonesInterdites: f(s.zonesInterdites) }));
  const changerPlafond = (champ: keyof Saisie['plafonds']) => (v: number) =>
    r.changer((s) => ({ ...s, plafonds: { ...s.plafonds, [champ]: v } }));

  return (
    <div className="stack">
      {r.misDeCote && (
        <Callout ton="attention">
          <p>
            {regles.modifiePar || 'Quelqu’un'} a changé les réglages entre-temps. Voici les siens. Ta saisie est gardée de côté :{' '}
            {r.misDeCote.join(', ')}.
          </p>
          <div className="mt-2.5 flex flex-wrap gap-2">
            <Button taille="sm" onClick={r.reprendre} disabled={!modifiable}>
              Reprendre ma saisie
            </Button>
            <Button taille="sm" variante="ghost" onClick={r.oublier}>
              Garder les siens
            </Button>
          </div>
        </Callout>
      )}

      <section aria-label="Créatures par groupe de biomes">
        <SectionTitre
          droite={
            regles.modifieA > 0 && (
              <span title={dateHeure(new Date(regles.modifieA).toISOString())}>
                Réglé par {regles.modifiePar} {ilYa(new Date(regles.modifieA).toISOString())}
              </span>
            )
          }
        >
          Par groupe de biomes
        </SectionTitre>
        <DataTable<Groupe>
          label="Créatures par groupe de biomes"
          lignes={groupes}
          cle={(g) => g.id}
          onOuvrir={(g) => setOuvert(g.id)}
          colonnes={[
            {
              cle: 'nom',
              titre: 'Biomes',
              principal: true,
              largeur: '260px',
              rendu: (g) => (
                <span className="inline-flex flex-wrap items-center gap-x-3">
                  {g.nom}
                  {groupeChange(enPlace, saisie, g.id) && <Badge ton="attention">Modifié</Badge>}
                </span>
              ),
            },
            {
              cle: 'creatures',
              titre: 'Créatures',
              rendu: (g) => {
                const l = resumerGroupe(saisie.groupes[g.id] ?? [], catalogue.especes);
                if (l.length === 0) return <span className="text-fg-3">Aucune</span>;
                return (
                  <span className={styles.resume}>
                    {l.map((a) => (
                      <span key={a.cle}>
                        {a.nom} <span className="text-fg-3">{a.quantite.toLowerCase()}</span>
                      </span>
                    ))}
                  </span>
                );
              },
            },
          ]}
        />
      </section>

      <div className={styles.deux}>
        <Card titre="Plafonds">
          <div className="flex flex-col gap-5">
            <Field
              label="Autour d’un joueur"
              aide={
                saisie.plafonds.joueur > JOUEUR_CONSEILLE ? (
                  <span className="text-warning">Au-delà de {JOUEUR_CONSEILLE}, les petits PC souffrent.</span>
                ) : (
                  'Créatures à moins de 64 blocs.'
                )
              }
            >
              {(id) => (
                <Pas
                  id={id}
                  label="Plafond autour d’un joueur"
                  valeur={saisie.plafonds.joueur}
                  min={BORNES.joueur[0]}
                  max={BORNES.joueur[1]}
                  disabled={!modifiable}
                  onChange={changerPlafond('joueur')}
                />
              )}
            </Field>
            <Field
              label="Sur tout le serveur"
              aide={saisie.plafonds.serveur === 0 ? 'À 0, plus aucune n’apparaît seule.' : `${BORNES.serveur[1]} au plus.`}
            >
              {(id) => (
                <Pas
                  id={id}
                  label="Plafond du serveur"
                  pas={5}
                  valeur={saisie.plafonds.serveur}
                  min={BORNES.serveur[0]}
                  max={BORNES.serveur[1]}
                  disabled={!modifiable}
                  onChange={changerPlafond('serveur')}
                />
              )}
            </Field>
          </div>
        </Card>

        <Card titre="Mondes" id="mondes">
          <div className="flex flex-col gap-5">
            <div className="field" role="group" aria-label="Mondes où elles apparaissent">
              <span className="label">Elles apparaissent dans</span>
              <div className={styles.mondes}>
                {mondes.map((m) => {
                  const coche = saisie.mondes.includes(m);
                  return (
                    <label key={m}>
                      <input
                        type="checkbox"
                        className="check"
                        checked={coche}
                        disabled={!modifiable || (!coche && saisie.mondes.length >= BORNES.mondes)}
                        onChange={() =>
                          r.changer((s) => ({
                            ...s,
                            mondes: coche ? s.mondes.filter((x) => x !== m) : [...s.mondes, m],
                          }))
                        }
                      />
                      {m}
                      {!catalogue.mondes.includes(m) && <span className="text-fg-3">(pas chargé)</span>}
                    </label>
                  );
                })}
              </div>
              {saisie.mondes.length === 0 && (
                <p className="help">Aucun monde coché : rien n’apparaît tout seul.</p>
              )}
            </div>
            <div className="field">
              <span className="label">Sauf dans ces zones</span>
              {saisie.zonesInterdites.length === 0 ? (
                <p className="help">Aucune zone interdite. Un village en est une bonne candidate.</p>
              ) : (
                <ul className={styles.zones}>
                  {saisie.zonesInterdites.map((z, i) => (
                    <li key={`${z.nom}-${i}`}>
                      <div className="min-w-0 flex-1">
                        <div className="truncate font-medium text-fg">{z.nom}</div>
                        <div className="text-[13px] text-fg-3">
                          {z.monde}, {nombre(Math.abs(z.x2 - z.x1) + 1)} × {nombre(Math.abs(z.z2 - z.z1) + 1)} blocs
                        </div>
                      </div>
                      {peutRegler && (
                        <>
                          <Mot disabled={!modifiable} onClick={() => setZone(z)} aria-label={`Modifier ${z.nom}`}>
                            Modifier
                          </Mot>
                          <Mot
                            ton="danger"
                            disabled={!modifiable}
                            onClick={() => changerZones((l) => l.filter((_, j) => j !== i))}
                            aria-label={`Enlever ${z.nom}`}
                          >
                            Enlever
                          </Mot>
                        </>
                      )}
                    </li>
                  ))}
                </ul>
              )}
              {peutRegler && (
                <Button
                  icone="plus"
                  className="mt-1 self-start"
                  disabled={!modifiable || mondes.length === 0 || saisie.zonesInterdites.length >= BORNES.zones}
                  onClick={() => setZone('nouvelle')}
                >
                  Ajouter une zone
                </Button>
              )}
            </div>
          </div>
        </Card>
      </div>

      {sale && (
        <div
          className="pop barre-collee sticky bottom-4 z-10 flex flex-wrap items-center gap-x-3 gap-y-2 p-3 pl-4 max-md:bottom-[calc(72px+env(safe-area-inset-bottom))] max-md:p-2.5"
          role="region"
          aria-label="Changements à enregistrer"
        >
          <div className="min-w-0 flex-1 max-md:basis-full max-md:px-1">
            {r.echec ? (
              <LigneSuivi suivi={r.echec} />
            ) : (
              <p className={styles.modifs} title={r.modifs.join(', ')}>
                <span className="text-fg-3">À enregistrer :</span> {r.modifs.join(', ')}
              </p>
            )}
          </div>
          <Button variante="ghost" disabled={!!r.etape} onClick={r.abandonner} className="max-md:flex-1">
            Annuler
          </Button>
          <Button
            variante="primary"
            enCours={!!r.etape}
            disabled={!modifiable}
            onClick={() => void r.enregistrer()}
            className="max-md:flex-1"
          >
            {r.etape ? (r.etape.total > 1 ? `Envoi ${r.etape.n} sur ${r.etape.total}` : 'Envoi') : 'Enregistrer'}
          </Button>
        </div>
      )}

      {tiroir && (
        <TiroirGroupe
          id={tiroir.id}
          nom={tiroir.nom}
          apparitions={saisie.groupes[tiroir.id] ?? []}
          especes={catalogue.especes}
          onFermer={() => setOuvert(null)}
          onChange={
            modifiable
              ? (l) => r.changer((s) => ({ ...s, groupes: { ...s.groupes, [tiroir.id]: l } }))
              : undefined
          }
        />
      )}
      {zone !== null && (
        <FenetreZone
          zone={zone === 'nouvelle' ? null : zone}
          mondes={mondes}
          onFermer={() => setZone(null)}
          onValider={(z) => {
            changerZones((l) => {
              const i = zone === 'nouvelle' ? -1 : l.findIndex((x) => cleZone(x) === cleZone(zone));
              return i < 0 ? [...l, z] : l.map((x, j) => (j === i ? z : x));
            });
            setZone(null);
          }}
        />
      )}
    </div>
  );
}
