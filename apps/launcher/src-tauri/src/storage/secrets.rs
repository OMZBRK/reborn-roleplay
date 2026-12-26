//! Wrapper autour de `keyring` avec un namespace unique par clé.
//!
//! Les messages d'erreur nomment le jeton concerné (« jeton de session
//! Reborn »…) et la cause système, jamais sa valeur.
//!
//! Windows et Linux : une entrée par jeton. Mac : un fichier privé, pas le
//! trousseau (cf session_mac.rs), et aucune de ces fonctions ne rend d'erreur.

#[cfg(not(target_os = "macos"))]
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
    #[cfg_attr(target_os = "macos", allow(dead_code))]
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

#[cfg(not(target_os = "macos"))]
fn entry(name: &str, label: &'static str) -> Result<Entry, StorageError> {
    Entry::new(SERVICE, name).map_err(|e| StorageError::keyring("d'accéder à", label, e))
}

#[cfg(not(target_os = "macos"))]
fn write_slot(name: &str, label: &'static str, value: &str) -> Result<(), StorageError> {
    entry(name, label)?
        .set_password(value)
        .map_err(|e| StorageError::keyring("d'enregistrer", label, e))
}

#[cfg(not(target_os = "macos"))]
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

/// Mac : mêmes fonctions, servies par le fichier de session (cf session_mac.rs).
#[cfg(target_os = "macos")]
mod mac {
    use std::path::PathBuf;
    use std::sync::{Mutex, PoisonError};

    use security_framework::base::Result as TrousseauResult;
    use security_framework::item::{ItemClass, ItemSearchOptions, Limit, Reference, SearchResult};
    use security_framework::os::macos::keychain::{SecKeychain, SecPreferencesDomain};

    use super::{StorageError, SERVICE};
    use crate::storage::session_mac::Session;

    static SESSION: Mutex<Option<Session>> = Mutex::new(None);

    pub fn ecrire(nom: &str, _label: &'static str, valeur: &str) -> Result<(), StorageError> {
        avec(|s| s.ecrire(nom, valeur));
        Ok(())
    }

    pub fn lire(nom: &str, _label: &'static str) -> Result<Option<String>, StorageError> {
        Ok(avec(|s| s.lire(nom)))
    }

    pub fn supprimer(nom: &str, _label: &'static str) -> Result<(), StorageError> {
        avec(|s| s.supprimer(nom));
        Ok(())
    }

    fn avec<T>(action: impl FnOnce(&mut Session) -> T) -> T {
        let mut verrou = SESSION.lock().unwrap_or_else(PoisonError::into_inner);
        action(verrou.get_or_insert_with(ouvrir))
    }

    fn ouvrir() -> Session {
        let (session, premier) = Session::ouvrir(chemin());
        // Jusqu'à la 0.4.1, les jetons étaient dans le trousseau : on n'y laisse
        // rien. Une seule fois : le fichier, même vide, marque que c'est fait.
        if premier && session.enregistrer() {
            match vider_trousseau(SERVICE) {
                Ok(0) => {}
                Ok(n) => {
                    tracing::info!("session : {n} ancienne(s) entrée(s) du trousseau effacée(s)")
                }
                Err(e) => tracing::warn!("session : anciennes entrées du trousseau gardées ({e})"),
            }
        }
        session
    }

    /// `~/Library/Application Support/fr.reborn-rp.launcher/session`.
    fn chemin() -> Option<PathBuf> {
        let dossier = PathBuf::from(std::env::var_os("HOME")?);
        Some(
            dossier
                .join("Library/Application Support")
                .join(SERVICE)
                .join("session"),
        )
    }

    /// Efface les entrées d'un service sans lire leur contenu, et sans jamais
    /// rien demander au joueur : ce que macOS ne laisse pas faire en silence
    /// reste en place. Rend le nombre d'entrées disparues.
    ///
    /// Les jetons ne sont pas repris : les lire ferait demander le mot de passe
    /// du Mac, une fois par entrée. Se reconnecter une fois est plus simple.
    ///
    /// Pas `SecItemDelete` : il refuse une entrée créée par une application
    /// d'un autre nom (errSecInvalidOwnerEdit).
    pub(super) fn vider_trousseau(service: &str) -> TrousseauResult<usize> {
        let _silence = SecKeychain::disable_user_interaction()?;
        let trousseau = SecKeychain::default_for_domain(SecPreferencesDomain::User)?;
        let mut recherche = ItemSearchOptions::new();
        recherche
            .keychains(&[trousseau])
            .class(ItemClass::generic_password())
            .service(service)
            .load_refs(true)
            .limit(Limit::All);
        let chercher = || match recherche.search() {
            Err(e) if e.code() == INTROUVABLE => Ok(Vec::new()),
            resultat => resultat,
        };

        let trouvees = chercher()?;
        let avant = trouvees.len();
        for trouvee in trouvees {
            if let SearchResult::Ref(Reference::KeychainItem(entree)) = trouvee {
                entree.delete();
            }
        }
        // `delete` ne rend pas le code de macOS : on recompte.
        Ok(avant.saturating_sub(chercher()?.len()))
    }

    /// errSecItemNotFound.
    const INTROUVABLE: i32 = -25300;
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

    /// Dans le vrai trousseau : c'est macOS qui dit si les entrées ont disparu.
    #[cfg(target_os = "macos")]
    #[test]
    fn vider_le_trousseau_n_efface_que_nos_entrees() {
        use security_framework::os::macos::keychain::SecKeychain;

        let service = format!("fr.reborn-rp.essai.{}", uuid::Uuid::new_v4());
        let voisin = format!("{service}.voisin");
        let trousseau = SecKeychain::default().unwrap();
        for (service, nom) in [(&service, "a"), (&service, "b:u1"), (&voisin, "a")] {
            trousseau
                .set_generic_password(service, nom, b"valeur")
                .unwrap();
        }
        assert_eq!(mac::vider_trousseau(&service).unwrap(), 2);
        assert_eq!(mac::vider_trousseau(&service).unwrap(), 0);
        assert_eq!(mac::vider_trousseau(&voisin).unwrap(), 1);
    }
}
