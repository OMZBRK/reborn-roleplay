import { Message, PageTravail } from "../components/affiches";

/** Boutique : rien n'est en vente pour l'instant. */
export function Shop() {
  return (
    <PageTravail titre="Boutique" pied="arene">
      <Message pose="boutique" titre="Rien à acheter pour l'instant">
        Garde ta bourse au chaud.
      </Message>
    </PageTravail>
  );
}
