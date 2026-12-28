"use strict";
/* Outils communs aux pages de l'application : session, en-tête, appels à l'API. */

const $ = (s, racine = document) => racine.querySelector(s);

/** Crée un élément : el("td", { class: "x" }, "texte" | Node | [..]). Le texte n'est jamais interprété comme du HTML. */
function el(nom, attrs = {}, enfants = []) {
  const e = document.createElement(nom);
  for (const [k, v] of Object.entries(attrs)) {
    if (v === null || v === undefined || v === false) continue;
    if (k === "style") e.style.cssText = v;
    else if (k.startsWith("on")) e.addEventListener(k.slice(2), v);
    else e.setAttribute(k, v === true ? "" : v);
  }
  for (const c of [].concat(enfants)) {
    if (c === null || c === undefined || c === false) continue;
    e.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return e;
}

async function api(chemin, options = {}) {
  const r = await fetch(chemin, {
    credentials: "same-origin",
    ...options,
    headers: { ...(options.body ? { "Content-Type": "application/json" } : {}), ...(options.headers || {}) },
  });
  if (r.status === 401 && !chemin.startsWith("/auth/")) {
    location.assign("/connexion.html?suite=" + encodeURIComponent(location.pathname + location.search));
    throw new Error("Session expirée");
  }
  const texte = await r.text();
  let corps = null;
  try { corps = texte ? JSON.parse(texte) : null; } catch { corps = texte; }
  if (!r.ok) throw new Error((corps && corps.erreur) || "Erreur HTTP " + r.status);
  return corps;
}

const poster = (chemin, corps) => api(chemin, { method: "POST", body: JSON.stringify(corps) });

const court = (v, n = 7) => (v ? (v.length > n ? v.slice(0, n) : v) : "–");
const digestCourt = (d) => (d ? d.slice(0, 19) + "…" + d.slice(-4) : "–");
const dateCourte = (iso) => {
  if (!iso) return "–";
  const d = new Date(iso);
  return d.toLocaleDateString("fr-FR", { day: "2-digit", month: "2-digit" }) + " " + d.toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" });
};
const dateLongue = (iso) => (iso ? new Date(iso).toLocaleString("fr-FR") : "–");
const etat = (statut) => el("span", { class: "etat " + statut }, statut);

/** En-tête de l'application. Le lien Encadrant n'apparaît que pour l'encadrant ; le serveur vérifie de toute façon. */
async function monterEntete(page) {
  const moi = await api("/auth/moi").catch(() => null);
  if (!moi) {
    location.assign("/connexion.html?suite=" + encodeURIComponent(location.pathname + location.search));
    return new Promise(() => {});
  }
  const encadrant = moi.role === "ENCADRANT";
  const liens = [["accueil", "/accueil.html", "Accueil"], ["versions", "/versions.html", "Versions"]];
  if (encadrant) liens.push(["encadrant", "/encadrant.html", "Encadrant"]);
  liens.push(["mesures", "/mesures.html", "Mesures"]);
  const pastille = el("span", { class: "pastille", hidden: true });
  const nav = el("nav", { "aria-label": "Menu principal" }, liens.map(([id, href, nom]) =>
    el("a", { href, "aria-current": id === page ? "page" : null }, [nom, id === "encadrant" ? pastille : null])));
  const sortir = el("button", { type: "button", class: "lien-bouton", onclick: async () => {
    await fetch("/auth/deconnexion", { method: "POST", headers: { "Content-Type": "application/json" }, body: "{}" });
    location.assign("/");
  } }, "Se déconnecter");
  const entete = el("header", { class: "entete" }, [
    el("a", { class: "marque", href: "/accueil.html" }, [el("img", { src: "/img/logo-code212.png", alt: "Code 212" }), el("span", {}, "Projets")]),
    nav,
    el("div", { class: "compte" }, [
      el("span", { title: moi.email }, moi.nom),
      el("span", { class: "role" + (encadrant ? " encadrant" : "") }, encadrant ? "Encadrant" : "Équipe"),
      sortir,
    ]),
  ]);
  document.body.prepend(entete);
  // Nombre de décisions qui attendent l'encadrant ; recalculé après chaque décision
  window.rafraichirPastille = () => {
    if (!encadrant) return;
    api("/api/soumissions").then((l) => {
      const n = l.filter((s) => (s.statut === "VERIFIED" && s.digestAtteste) || (s.statut === "READY" && !s.productLabel)).length;
      pastille.textContent = n;
      pastille.hidden = n === 0;
    }).catch(() => {});
  };
  window.rafraichirPastille();
  return moi;
}
