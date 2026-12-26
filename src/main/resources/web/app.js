"use strict";

const $ = (s) => document.querySelector(s);
const court = (v, n = 10) => (v ? (v.length > n ? v.slice(0, n) + "…" : v) : "–");

async function api(chemin, options = {}) {
  const reponse = await fetch(chemin, {
    headers: { "Content-Type": "application/json" },
    ...options,
  });
  const texte = await reponse.text();
  const corps = texte ? JSON.parse(texte) : null;
  if (!reponse.ok) {
    throw new Error((corps && corps.erreur) || `Erreur HTTP ${reponse.status}`);
  }
  return corps;
}

function cellule(contenu, classe) {
  const td = document.createElement("td");
  if (classe) td.className = classe;
  if (contenu instanceof Node) td.appendChild(contenu);
  else td.textContent = contenu ?? "–";
  return td;
}

function badge(statut) {
  const span = document.createElement("span");
  span.className = "etat " + statut;
  span.textContent = statut;
  return span;
}

/* Action proposée selon l'état : chaque acteur du parcours a son bouton. */
const ACTIONS = {
  VERIFYING: { libelle: "Résultat Jenkins", action: "build" },
  VERIFIED: { libelle: "Approuver l'image", action: "approbation" },
  DEPLOYING: { libelle: "Résultat de recette", action: "recette" },
  READY: { libelle: "Attribuer le label", action: "label" },
};

async function chargerVersions() {
  const versions = await api("/api/soumissions");
  const tbody = $("#versions");
  tbody.replaceChildren();
  if (versions.length === 0) {
    const tr = document.createElement("tr");
    const td = cellule("Aucune version soumise.", "vide");
    td.colSpan = 8;
    tr.appendChild(td);
    tbody.appendChild(tr);
    return;
  }
  for (const v of versions) {
    const tr = document.createElement("tr");
    tr.appendChild(cellule(v.version));
    tr.appendChild(cellule(v.projet));
    const rev = cellule(court(v.revision, 12), "mono");
    rev.title = v.revision;
    tr.appendChild(rev);
    tr.appendChild(cellule(badge(v.statut)));
    tr.appendChild(cellule(v.buildNumber != null ? "#" + v.buildNumber : "–", "mono"));
    const dig = cellule(court(v.digestApprouve, 19), "mono");
    if (v.digestApprouve) dig.title = v.digestApprouve;
    tr.appendChild(dig);
    tr.appendChild(cellule(v.productLabel ? badge("LABEL") : "–"));
    if (v.productLabel) tr.lastChild.firstChild.textContent = v.productLabel;
    const a = ACTIONS[v.statut];
    if (a && !(v.statut === "READY" && v.productLabel)) {
      const b = document.createElement("button");
      b.type = "button";
      b.className = "petit secondaire";
      b.textContent = a.libelle;
      b.addEventListener("click", () => ouvrirAction(v, a.action));
      tr.appendChild(cellule(b));
    } else {
      tr.appendChild(cellule("–"));
    }
    tbody.appendChild(tr);
  }
}

async function chargerJournal() {
  const evenements = await api("/api/evenements");
  const ul = $("#journal");
  ul.replaceChildren();
  if (evenements.length === 0) {
    const li = document.createElement("li");
    li.className = "vide";
    li.textContent = "Aucun événement.";
    ul.appendChild(li);
    return;
  }
  for (const e of [...evenements].reverse()) {
    const li = document.createElement("li");
    const t = document.createElement("time");
    t.dateTime = e.horodatage;
    t.textContent = new Date(e.horodatage).toLocaleString("fr-FR");
    const type = document.createElement("strong");
    type.textContent = e.type;
    const detail = document.createElement("span");
    detail.textContent = `${e.version} (${court(e.revision, 8)})` + (e.build != null ? ` · build #${e.build}` : "") + ` · ${e.detail}`;
    li.append(t, type, detail);
    ul.appendChild(li);
  }
}

async function chargerMesures() {
  const m = await api("/api/metriques");
  $("#k-livrees").textContent = m.livraisons;
  const moyenne = m.delais.length ? m.delais.reduce((s, d) => s + d.minutes, 0) / m.delais.length : null;
  $("#k-delai").textContent = moyenne == null ? "–" : `${moyenne.toFixed(0)} min`;
  $("#k-freq").textContent = m.livraisons ? m.frequenceParJour.toFixed(2) : "–";
  $("#k-exclues").textContent = m.exclues.length ? "Exclues du délai : " + m.exclues.join(", ") : "";
}

async function chargerService() {
  try {
    const r = await fetch("/version").then((x) => x.json());
    $("#service").textContent = `commit ${court(r.commit, 8)} · build ${r.build}` + (r.delaiMs > 0 ? ` · variante dégradée +${r.delaiMs} ms` : "");
  } catch {
    $("#service").textContent = "Service : informations indisponibles";
  }
}

async function toutCharger() {
  try {
    await Promise.all([chargerVersions(), chargerJournal(), chargerMesures()]);
  } catch (e) {
    $("#err-depot").textContent = e.message;
  }
}

/* ---------- Dépôt d'une version ---------- */
$("#form-depot").addEventListener("submit", async (ev) => {
  ev.preventDefault();
  const f = ev.target;
  const err = $("#err-depot");
  err.textContent = "";
  for (const champ of f.querySelectorAll("input")) champ.removeAttribute("aria-invalid");
  const revision = f.revision.value.trim();
  if (!f.version.value.trim()) return invalide(f.version, err, "Indique le numéro de version (par exemple V1).");
  if (!/^[0-9a-f]{7,40}$/.test(revision)) return invalide(f.revision, err, "Le SHA doit être en hexadécimal minuscule (7 à 40 caractères).");
  const corps = { projet: f.projet.value.trim(), version: f.version.value.trim(), revision };
  if (f.commitLe.value.trim()) corps.commitLe = f.commitLe.value.trim();
  try {
    await api("/api/soumissions", { method: "POST", body: JSON.stringify(corps) });
    f.version.value = "";
    f.revision.value = "";
    f.commitLe.value = "";
    await toutCharger();
  } catch (e) {
    err.textContent = e.message;
  }
});

function invalide(champ, zone, message) {
  champ.setAttribute("aria-invalid", "true");
  champ.setAttribute("aria-describedby", zone.id);
  zone.textContent = message;
  champ.focus();
}

/* ---------- Actions des acteurs ---------- */
const DIALOGUES = {
  build: {
    titre: "Résultat Jenkins",
    aide: "Le commit doit être exactement celui de la soumission, sinon le résultat est refusé.",
    champs: (v) => [
      { nom: "commit", libelle: "Commit construit", valeur: v.revision, mono: true },
      { nom: "buildNumber", libelle: "Numéro de build", type: "number" },
      { nom: "passed", libelle: "Contrôles passés", type: "checkbox" },
    ],
    corps: (f) => ({ commit: f.commit.value.trim(), buildNumber: Number(f.buildNumber.value), passed: f.passed.checked }),
    verifier: (f) => (f.buildNumber.value ? null : [f.buildNumber, "Indique le numéro de build Jenkins."]),
  },
  approbation: {
    titre: "Autoriser l'image attestée",
    aide: "Colle le digest relevé dans le registre (provenance.json du build validé).",
    champs: () => [{ nom: "digest", libelle: "Digest approuvé", placeholder: "sha256:…", mono: true }],
    corps: (f) => ({ digest: f.digest.value.trim() }),
    verifier: (f) => (/^sha256:[0-9a-f]{64}$/.test(f.digest.value.trim()) ? null : [f.digest, "Format attendu : sha256: suivi de 64 caractères hexadécimaux."]),
  },
  recette: {
    titre: "Résultat de recette",
    aide: "Digest réellement lancé (docker inspect) et santé de /health.",
    champs: (v) => [
      { nom: "digestObserve", libelle: "Digest observé", valeur: v.digestApprouve, mono: true },
      { nom: "santeOk", libelle: "/health répond ok", type: "checkbox", coche: true },
    ],
    corps: (f) => ({ digestObserve: f.digestObserve.value.trim(), santeOk: f.santeOk.checked }),
    verifier: (f) => (f.digestObserve.value.trim() ? null : [f.digestObserve, "Indique le digest observé en recette."]),
  },
  label: {
    titre: "Attribuer le Product Label",
    aide: "Possible uniquement pour une version READY. La décision reste liée au commit et au digest.",
    champs: () => [{ nom: "label", libelle: "Product Label", placeholder: "Code 212 Ready" }],
    corps: (f) => ({ label: f.label.value.trim() }),
    verifier: (f) => (f.label.value.trim() ? null : [f.label, "Indique le Product Label."]),
  },
};

let courant = null;

function ouvrirAction(version, action) {
  const d = DIALOGUES[action];
  courant = { version, action };
  $("#d-titre").textContent = `${d.titre} · ${version.version}`;
  $("#d-aide").textContent = d.aide;
  $("#err-action").textContent = "";
  const zone = $("#d-champs");
  zone.replaceChildren();
  for (const c of d.champs(version)) {
    const input = document.createElement("input");
    input.name = c.nom;
    input.id = "c-" + c.nom;
    if (c.type) input.type = c.type;
    if (c.placeholder) input.placeholder = c.placeholder;
    if (c.valeur) input.value = c.valeur;
    if (c.coche) input.checked = true;
    if (c.mono) input.className = "mono";
    input.spellcheck = false;
    const label = document.createElement("label");
    if (c.type === "checkbox") {
      label.className = "case";
      label.append(input, document.createTextNode(c.libelle));
    } else {
      label.append(document.createTextNode(c.libelle), input);
    }
    zone.appendChild(label);
  }
  $("#dialogue").showModal();
  zone.querySelector("input").focus();
}

$("#d-annuler").addEventListener("click", () => $("#dialogue").close());

$("#form-action").addEventListener("submit", async (ev) => {
  ev.preventDefault();
  const f = ev.target;
  const d = DIALOGUES[courant.action];
  const err = $("#err-action");
  err.textContent = "";
  const probleme = d.verifier(f);
  if (probleme) return invalide(probleme[0], err, probleme[1]);
  try {
    await api(`/api/soumissions/${courant.version.id}/${courant.action}`, { method: "POST", body: JSON.stringify(d.corps(f)) });
    $("#dialogue").close();
    await toutCharger();
  } catch (e) {
    err.textContent = e.message;
  }
});

$("#rafraichir").addEventListener("click", toutCharger);

chargerService();
toutCharger();
