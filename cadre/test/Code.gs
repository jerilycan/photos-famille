/**
 * Photos de famille : reçoit les photos de la page web et les range dans Google Drive.
 *
 * Mise en route : choisir la fonction "installer" en haut de l'éditeur, cliquer sur
 * Exécuter, puis lire le code famille dans le journal d'exécution.
 *
 * Changer le code : Paramètres du projet > Propriétés du script, supprimer CODE,
 * puis relancer "installer".
 *
 * Attention : la page web peut appeler toute fonction dont le nom ne finit pas par "_".
 * Toute nouvelle fonction interne doit donc finir par "_".
 */

var NOM_DOSSIER = 'Cadre photo famille';
var TAILLE_MAX = 12 * 1024 * 1024; // 12 Mo par photo, après réduction par la page

function installer() {
  var props = PropertiesService.getScriptProperties();

  if (!props.getProperty('DOSSIER_ID')) {
    props.setProperty('DOSSIER_ID', DriveApp.createFolder(NOM_DOSSIER).getId());
  }
  if (!props.getProperty('CODE')) {
    props.setProperty('CODE', genererCode_(8));
  }
  // Clé du cadre : lit l'album, mais ne peut ni envoyer ni supprimer.
  if (!props.getProperty('CLE_CADRE')) {
    props.setProperty('CLE_CADRE', genererCode_(10));
  }

  // Visible seulement par toi, dans le journal. Ne jamais le renvoyer avec "return".
  console.log('Code famille : ' + props.getProperty('CODE'));
  console.log('Code du cadre : ' + props.getProperty('CLE_CADRE'));
  console.log('Dossier : ' + DriveApp.getFolderById(props.getProperty('DOSSIER_ID')).getUrl());
}

function doGet() {
  return HtmlService.createHtmlOutputFromFile('Index')
    .setTitle('Photos de famille')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1');
}

/** Appelée par la page pour vérifier le code avant le premier envoi. */
function verifierCode(code) {
  return codeValide_(code);
}

/** Appelée par la page, une fois par photo. */
function envoyerPhoto(envoi) {
  if (!envoi || !codeValide_(envoi.code)) throw new Error('CODE_INVALIDE');

  // Même envoi reçu deux fois (réseau coupé avant la réponse) : ne pas créer de doublon.
  var jeton = String(envoi.jeton || '').replace(/[^0-9.]/g, '').slice(0, 60);
  var memoire = CacheService.getScriptCache();
  var dejaRecu = jeton && memoire.get(jeton);
  if (dejaRecu) return { id: dejaRecu, cle: signer_(dejaRecu) };

  // Photo déjà présente dans l'album, envoyée par n'importe quel téléphone.
  var props = PropertiesService.getScriptProperties();
  var empreinte = /^[0-9a-f]{64}$/.test(envoi.empreinte || '') ? 'PHOTO_' + envoi.empreinte.slice(0, 32) : '';
  if (empreinte && encorePresente_(props.getProperty(empreinte))) return { deja: true };

  var donnees = String(envoi.donnees || '');
  if (!donnees || donnees.length * 0.75 > TAILLE_MAX) throw new Error('PHOTO_TROP_LOURDE');

  var octets = Utilities.base64Decode(donnees);
  // Un JPEG commence toujours par FF D8 FF (octets signés : -1, -40, -1).
  if (octets[0] !== -1 || octets[1] !== -40 || octets[2] !== -1) {
    throw new Error('FORMAT_INVALIDE');
  }

  var nom = nomFichier_(envoi.date, envoi.prenom);
  var dossierId = PropertiesService.getScriptProperties().getProperty('DOSSIER_ID');
  var id = DriveApp.getFolderById(dossierId)
    .createFile(Utilities.newBlob(octets, 'image/jpeg', nom)).getId();
  if (jeton) memoire.put(jeton, id, 3600);
  if (empreinte) try { props.setProperty(empreinte, id); } catch (e) { console.warn('Empreinte non gardée : ' + e); }
  return { id: id, cle: signer_(id) };
}

/** Met une photo à la corbeille de Drive. Il faut la clé remise au téléphone qui l'a envoyée. */
function supprimerPhoto(demande) {
  if (!demande || !codeValide_(demande.code)) throw new Error('CODE_INVALIDE');
  var id = String(demande.id || '');
  if (!id || demande.cle !== signer_(id)) throw new Error('NON_AUTORISE');
  DriveApp.getFileById(id).setTrashed(true);
  return true;
}

/** Appelée par le cadre : toutes les photos de l'album. */
function listerPhotos(demande) {
  if (!demande || !cadreValide_(demande.cle)) throw new Error('CODE_INVALIDE');
  var photos = [];
  var fichiers = dossier_().getFiles();
  while (fichiers.hasNext()) {
    var f = fichiers.next();
    if (/^image\/(jpeg|png|webp)$/.test(f.getMimeType()) && f.getSize() <= TAILLE_MAX) {
      photos.push({ id: f.getId(), nom: f.getName() });
    }
  }
  return photos;
}

/** Appelée par le cadre : le contenu d'une photo de l'album, et de l'album seulement. */
function lirePhoto(demande) {
  if (!demande || !cadreValide_(demande.cle)) throw new Error('CODE_INVALIDE');
  var fichier;
  try { fichier = DriveApp.getFileById(String(demande.id || '')); } catch (e) { throw new Error('PHOTO_ABSENTE'); }
  if (fichier.isTrashed() || !dansAlbum_(fichier)) throw new Error('PHOTO_ABSENTE');
  if (fichier.getSize() > TAILLE_MAX) throw new Error('PHOTO_TROP_LOURDE');
  return Utilities.base64Encode(fichier.getBlob().getBytes());
}

function dossier_() {
  return DriveApp.getFolderById(PropertiesService.getScriptProperties().getProperty('DOSSIER_ID'));
}

function dansAlbum_(fichier) {
  var album = PropertiesService.getScriptProperties().getProperty('DOSSIER_ID');
  var parents = fichier.getParents();
  while (parents.hasNext()) if (parents.next().getId() === album) return true;
  return false;
}

function cadreValide_(cle) {
  var attendue = PropertiesService.getScriptProperties().getProperty('CLE_CADRE');
  var recue = String(cle || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  return !!attendue && recue === attendue;
}

function encorePresente_(id) {
  if (!id) return false;
  try { return !DriveApp.getFileById(id).isTrashed(); } catch (e) { return false; }
}

/** Même service pour une page hébergée ailleurs que chez Google. */
function doPost(e) {
  var permises = { verifierCode: verifierCode, envoyerPhoto: envoyerPhoto, supprimerPhoto: supprimerPhoto,
    listerPhotos: listerPhotos, lirePhoto: lirePhoto };
  var reponse;
  try {
    var demande = JSON.parse(e.postData.contents);
    if (!Object.prototype.hasOwnProperty.call(permises, demande.fonction)) throw new Error('FONCTION_INCONNUE');
    reponse = { valeur: permises[demande.fonction](demande.argument) };
  } catch (err) {
    reponse = { erreur: String(err && err.message || err) };
  }
  return ContentService.createTextOutput(JSON.stringify(reponse)).setMimeType(ContentService.MimeType.JSON);
}

function signer_(id) {
  var props = PropertiesService.getScriptProperties();
  var secret = props.getProperty('SECRET');
  if (!secret) {
    var verrou = LockService.getScriptLock();
    verrou.waitLock(10000);
    secret = props.getProperty('SECRET');
    if (!secret) {
      secret = Utilities.getUuid() + Utilities.getUuid();
      props.setProperty('SECRET', secret);
    }
    verrou.releaseLock();
  }
  return Utilities.base64EncodeWebSafe(Utilities.computeHmacSha256Signature(id, secret));
}

function codeValide_(code) {
  var attendu = PropertiesService.getScriptProperties().getProperty('CODE');
  var recu = String(code || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  return !!attendu && recu === attendu;
}

function genererCode_(longueur) {
  var lettres = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; // sans I, O, 0, 1
  var hasard = Utilities.computeDigest(
    Utilities.DigestAlgorithm.SHA_256, Utilities.getUuid() + Utilities.getUuid());
  var code = '';
  for (var i = 0; i < longueur; i++) code += lettres.charAt(hasard[i] & 31);
  return code;
}

function nomFichier_(date, prenom) {
  var d = new Date(Number(date));
  if (!Number(date) || isNaN(d.getTime())) d = new Date();
  var qui = String(prenom || '').replace(/[^A-Za-zÀ-ÖØ-öø-ÿ0-9 -]/g, '').trim().slice(0, 30);
  return Utilities.formatDate(d, 'Europe/Paris', 'yyyy-MM-dd_HH-mm-ss') +
    '_' + (qui || 'Famille') + '_' + Utilities.getUuid().slice(0, 6) + '.jpg';
}
