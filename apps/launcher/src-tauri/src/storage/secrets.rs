//! Wrapper autour de `keyring` avec un namespace unique par clé.
//!
//! Les messages d'erreur nomment le jeton concerné (« jeton de session
//! Reborn »…) et la cause système, jamais sa valeur.
//!
//! Windows et Linux : une entrée par jeton. Mac : une seule entrée pour tous
//! (cf groupe.rs), et aucune de ces fonctions ne rend d'erreur.

use keyring::Entry;

use crate::plateforme;

#[cfg(not(target_os = "macos"))]
use self::{delete_slot as supprimer, read_slot as lire, write_slot as ecrire};
#[cfg(target_os = "macos")]
use mac::{ecrire, lire, supprimer};

const SERVICE: &str = "fr.reborn-rp.launcher";

/// Nom du coffre d'identifiants de l'OS, pour les messages.
const VAULT: &str = if cfg!(windows) {
    "Gestionnaire d'identification Windows"
} else if cfg!(target_os = "macos") {
    "Trousseau macOS"
} else {
    "trousseau du système (Secret Service)"
};

/// Clés connues — typées pour éviter les fautes de frappe.
#[derive(Debug, Clone, Copy)]
pub enum SecretKey {
    /// Refresh token Microsoft (long-lived, rotation à chaque usage).
    MicrosoftRefresh,
    /// JWT émis par l'API Reborn (court terme, mais persisté pour le
    /// "remember me").
    RebornAccessToken,
    /// Refresh token de l'API Reborn.
    RebornRefreshToken,
}

impl SecretKey {
    fn name(self) -> &'static str {
        match self {
            Self::MicrosoftRefresh => "ms_refresh_token",
            Self::RebornAccessToken => "reborn_access_token",
            Self::RebornRefreshToken => "reborn_refresh_token",
        }
    }

    fn label(self) -> &'static str {
        match self {
            Self::MicrosoftRefresh => "le jeton Microsoft",
            Self::RebornAccessToken => "le jeton d'accès Reborn",
            Self::RebornRefreshToken => "le jeton de session Reborn",
        }
    }
}

/// Slots per-compte du carousel (cf plus bas).
#[derive(Debug, Clone, Copy)]
enum AccountSlot {
    MicrosoftRefresh,
    RebornRefresh,
}

impl AccountSlot {
    fn prefix(self) -> &'static str {
        match self {
            Self::MicrosoftRefresh => "ms_refresh_token",
            Self::RebornRefresh => "reborn_refresh_token",
        }
    }

    fn label(self) -> &'static str {
        match self {
            Self::MicrosoftRefresh => "le jeton Microsoft de ce compte",
            Self::RebornRefresh => "le jeton de session Reborn de ce compte",
        }
    }
}

#[derive(Debug, thiserror::Error)]
pub enum StorageError {
    #[error("Impossible {action} {label} dans le {VAULT} : {}", describe_keyring(.source))]
    Keyring {
        /// « de lire », « d'enregistrer », « de supprimer », « d'accéder à ».
        action: &'static str,
        label: &'static str,
        #[source]
        source: keyring::Error,
    },
}

impl StorageError {
    fn keyring(action: &'static str, label: &'static str, source: keyring::Error) -> Self {
        Self::Keyring {
            action,
            label,
            source,
        }
    }
}

/// Cause keyring en français + quoi faire. Ne formate jamais le contenu
/// d'un identifiant (`BadEncoding` porte les octets du secret, `Ambiguous`
/// les entrées trouvées).
fn describe_keyring(err: &keyring::Error) -> String {
    match err {
        keyring::Error::PlatformFailure(e) => {
            format!(
                "le coffre a échoué ({e}) — redémarre le launcher, puis {} si ça persiste",
                plateforme::TON_ORDINATEUR
            )
        }
        keyring::Error::NoStorageAccess(e) => {
            format!("accès au coffre refusé ({e}) — vérifie que ta session est déverrouillée")
        }
        keyring::Error::NoEntry => "aucune entrée enregistrée".to_string(),
        keyring::Error::BadEncoding(_) => {
            "donnée enregistrée illisible — déconnecte-toi puis reconnecte-toi".to_string()
        }
        keyring::Error::TooLong(attr, max) => {
            format!("valeur trop longue pour le coffre ({attr} > {max} caractères)")
        }
        keyring::Error::Invalid(attr, reason) => format!("attribut {attr} invalide : {reason}"),
        keyring::Error::Ambiguous(items) => {
            format!(
                "{} entrées correspondent dans le coffre — déconnecte-toi puis reconnecte-toi",
                items.len()
            )
        }
        other => other.to_string(),
    }
}

/// Façade fine. Construit avec `SecretStore::new()`, partagée via Tauri State.
#[derive(Default, Clone, Copy)]
pub struct SecretStore;

impl SecretStore {
    pub fn new() -> Self {
        Self
    }

    pub fn set(&self, key: SecretKey, value: &str) -> Result<(), StorageError> {
        ecrire(key.name(), key.label(), value)
    }

    /// Retourne `Ok(None)` si la clé n'existe pas (premier lancement).
    pub fn get(&self, key: SecretKey) -> Result<Option<String>, StorageError> {
        lire(key.name(), key.label())
    }

    pub fn delete(&self, key: SecretKey) -> Result<(), StorageError> {
        supprimer(key.name(), key.label())
    }

    // ──────────────────────────────────────────────────────────────────
    // Slots per-compte — utilisés par le carousel "switch silencieux".
    //
    // Cohabitent avec les slots legacy (MicrosoftRefresh, RebornRefreshToken,
    // RebornAccessToken) qui restent écrits à chaque login pour préserver
    // la session des staffs déjà en beta. Ces fonctions ajoutent juste des
    // entrées keyring keyées par minecraftUuid pour pouvoir retrouver les
    // tokens d'un compte spécifique quand l'utilisateur clique sur sa carte
    // dans le carousel.
    //
    // Format des clés : "{nom_legacy}:{uuid}", ex
    // "ms_refresh_token:550e8400-e29b-41d4-a716-446655440000".
    // L'UUID Mojang étant public et stable, pas de hashing nécessaire.
    // ──────────────────────────────────────────────────────────────────

    pub fn set_ms_refresh_token_for(&self, uuid: &str, token: &str) -> Result<(), StorageError> {
        set_account(AccountSlot::MicrosoftRefresh, uuid, token)
    }

    pub fn get_ms_refresh_token_for(&self, uuid: &str) -> Result<Option<String>, StorageError> {
        get_account(AccountSlot::MicrosoftRefresh, uuid)
    }

    pub fn set_reborn_refresh_token_for(
        &self,
        uuid: &str,
        token: &str,
    ) -> Result<(), StorageError> {
        set_account(AccountSlot::RebornRefresh, uuid, token)
    }

    pub fn get_reborn_refresh_token_for(&self, uuid: &str) -> Result<Option<String>, StorageError> {
        get_account(AccountSlot::RebornRefresh, uuid)
    }

    /// Supprime les deux slots per-uuid (MS + Reborn refresh) d'un compte.
    /// Utilisé après échec du silent switch : le user devra refaire un
    /// OAuth interactif pour re-peupler ces slots.
    pub fn delete_account_tokens(&self, uuid: &str) -> Result<(), StorageError> {
        for slot in [AccountSlot::MicrosoftRefresh, AccountSlot::RebornRefresh] {
            supprimer(&format!("{}:{uuid}", slot.prefix()), slot.label())?;
        }
        Ok(())
    }
}

fn set_account(slot: AccountSlot, uuid: &str, value: &str) -> Result<(), StorageError> {
    ecrire(&format!("{}:{uuid}", slot.prefix()), slot.label(), value)
}

fn get_account(slot: AccountSlot, uuid: &str) -> Result<Option<String>, StorageError> {
    lire(&format!("{}:{uuid}", slot.prefix()), slot.label())
}

fn entry(name: &str, label: &'static str) -> Result<Entry, StorageError> {
    Entry::new(SERVICE, name).map_err(|e| StorageError::keyring("d'accéder à", label, e))
}

fn write_slot(name: &str, label: &'static str, value: &str) -> Result<(), StorageError> {
    entry(name, label)?
        .set_password(value)
        .map_err(|e| StorageError::keyring("d'enregistrer", label, e))
}

fn read_slot(name: &str, label: &'static str) -> Result<Option<String>, StorageError> {
    match entry(name, label)?.get_password() {
        Ok(v) => Ok(Some(v)),
        Err(keyring::Error::NoEntry) => Ok(None),
        Err(e) => Err(StorageError::keyring("de lire", label, e)),
    }
}

/// Idempotent : supprimer une entrée absente n'est pas une erreur.
#[cfg(not(target_os = "macos"))]
fn delete_slot(name: &str, label: &'static str) -> Result<(), StorageError> {
    match entry(name, label)?.delete_credential() {
        Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
        Err(e) => Err(StorageError::keyring("de supprimer", label, e)),
    }
}

/// Mac : mêmes fonctions, servies par l'entrée unique (cf groupe.rs).
#[cfg(target_os = "macos")]
mod mac {
    use keyring::macos::decode_error;
    use security_framework::item::{ItemClass, ItemSearchOptions, Reference, SearchResult};
    use security_framework::os::macos::keychain::{SecKeychain, SecPreferencesDomain};

    use super::{read_slot, write_slot, StorageError, SERVICE};
    use crate::storage::groupe::{Coffre, Groupe};

    /// Ce que contient l'entrée, pour les messages du journal.
    const LABEL: &str = "les jetons de connexion";

    struct Trousseau;

    impl Coffre for Trousseau {
        type Erreur = StorageError;

        fn lire(&self, nom: &str) -> Result<Option<String>, StorageError> {
            read_slot(nom, LABEL)
        }

        fn ecrire(&self, nom: &str, valeur: &str) -> Result<(), StorageError> {
            write_slot(nom, LABEL, valeur)
        }

        fn supprimer(&self, nom: &str) -> Result<(), StorageError> {
            effacer(nom).map_err(|e| StorageError::keyring("de supprimer", LABEL, e))
        }
    }

    /// Efface une entrée sans ouvrir son contenu, donc sans nouvelle demande de
    /// macOS (même chemin que `security delete-generic-password`).
    ///
    /// Pas `delete_credential` de keyring : il relit le mot de passe d'abord et
    /// ignore un échec. Pas `SecItemDelete` non plus : il refuse une entrée
    /// créée par une application d'un autre nom (errSecInvalidOwnerEdit).
    pub(super) fn effacer(nom: &str) -> keyring::Result<()> {
        // Le trousseau où keyring range ses entrées.
        let trousseau =
            SecKeychain::default_for_domain(SecPreferencesDomain::User).map_err(decode_error)?;
        let mut recherche = ItemSearchOptions::new();
        recherche
            .keychains(&[trousseau])
            .class(ItemClass::generic_password())
            .service(SERVICE)
            .account(nom)
            .load_refs(true);
        let chercher = || match recherche.search().map_err(decode_error) {
            Err(keyring::Error::NoEntry) => Ok(Vec::new()),
            resultat => resultat,
        };

        for trouvee in chercher()? {
            if let SearchResult::Ref(Reference::KeychainItem(entree)) = trouvee {
                entree.delete();
            }
        }
        // `delete` ne rend pas le code de macOS : seule la disparition de
        // l'entrée prouve l'effacement.
        if chercher()?.is_empty() {
            Ok(())
        } else {
            Err(keyring::Error::PlatformFailure(
                "macOS a gardé l'entrée".into(),
            ))
        }
    }

    static GROUPE: Groupe<Trousseau> = Groupe::new(Trousseau, env!("CARGO_PKG_VERSION"));

    pub fn ecrire(nom: &str, _label: &'static str, valeur: &str) -> Result<(), StorageError> {
        GROUPE.ecrire(nom, valeur);
        Ok(())
    }

    pub fn lire(nom: &str, _label: &'static str) -> Result<Option<String>, StorageError> {
        Ok(GROUPE.lire(nom))
    }

    pub fn supprimer(nom: &str, _label: &'static str) -> Result<(), StorageError> {
        GROUPE.supprimer(nom);
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn message_coffre_nomme_le_jeton_et_la_cause_sans_secret() {
        let err = StorageError::keyring(
            "de lire",
            SecretKey::RebornRefreshToken.label(),
            keyring::Error::BadEncoding(b"secret-ultra-sensible".to_vec()),
        );
        let msg = err.to_string();
        assert!(msg.starts_with("Impossible de lire le jeton de session Reborn dans le "));
        assert!(msg.contains("illisible"));
        assert!(!msg.contains("secret-ultra-sensible"));
    }

    /// Dans le vrai trousseau : c'est macOS qui dit si l'entrée a disparu.
    #[cfg(target_os = "macos")]
    #[test]
    fn effacer_retire_l_entree_du_trousseau() {
        let nom = format!("essai:{}", uuid::Uuid::new_v4());
        write_slot(&nom, "l'essai", "valeur").unwrap();
        assert_eq!(
            read_slot(&nom, "l'essai").unwrap().as_deref(),
            Some("valeur")
        );
        mac::effacer(&nom).unwrap();
        assert_eq!(read_slot(&nom, "l'essai").unwrap(), None);
        // Déjà absente : pas une erreur.
        mac::effacer(&nom).unwrap();
    }
}
