import { Bouton, Message, PageTravail } from "../components/affiches";

/** Documentation : les guides ne sont pas encore en ligne. */
export function Docs() {
  return (
    <PageTravail titre="Documentation" pied="tour">
      <Message
        pose="documentation"
        titre="Les guides ne sont pas encore en ligne"
        actions={
          <>
            <Bouton to="/rules">Lire le règlement</Bouton>
            <Bouton to="/tickets" variante="lien">
              Ouvrir un ticket
            </Bouton>
          </>
        }
      >
        En attendant, le règlement et le lore répondent déjà à beaucoup de questions.
      </Message>
    </PageTravail>
  );
}
