"use strict";
/* Décisions de l'encadrant, partagées par la page d'une version et l'espace encadrant.
   Le serveur vérifie le rôle et les règles : seule l'image attestée par Jenkins peut être autorisée. */

const styleDigest = "padding:12px 14px;border-radius:10px;border:1px solid rgba(120,150,255,.3);background:#0b1430;color:#e8ecff;"
  + "font:13px 'JetBrains Mono',ui-monospace,monospace;word-break:break-all";

function formulaireAutorisation(s, apres) {
  if (!s.digestAtteste) {
    return el("p", { style: "margin:0;color:#9aa6d1;line-height:1.5" },
      "En attente de Jenkins : l'image du build #" + (s.buildNumber ?? "?") + " n'est pas encore attestée (étape 03). La demande se mettra à jour toute seule.");
  }
  const erreur = el("p", { class: "message erreur", role: "alert", hidden: true });
  const bouton = el("button", { type: "button", class: "bouton vert" }, "Autoriser cette image");
  bouton.addEventListener("click", async () => {
    erreur.hidden = true;
    bouton.disabled = true;
    try {
      await poster("/api/soumissions/" + s.id + "/approbation", { digest: s.digestAtteste });
      if (window.rafraichirPastille) window.rafraichirPastille();
      apres(s.version + " autorisée. Jenkins reprend et lance la recette avec ce digest.");
    } catch (err) {
      erreur.textContent = err.message;
      erreur.hidden = false;
      bouton.disabled = false;
    }
  });
  return el("div", { style: "display:grid;gap:10px" }, [
    el("span", { style: "color:#9aa6d1;font-size:14px" }, "Image attestée par Jenkins (build #" + s.buildNumber + ", provenance.json)"),
    el("div", { class: "mono", style: styleDigest }, s.digestAtteste),
    bouton, erreur,
  ]);
}

function boutonLabel(s, apres) {
  const erreur = el("p", { class: "message erreur", role: "alert", hidden: true });
  const bouton = el("button", { type: "button", class: "bouton vert" }, "Attribuer « Code 212 Ready »");
  bouton.addEventListener("click", async () => {
    erreur.hidden = true;
    bouton.disabled = true;
    try {
      await poster("/api/soumissions/" + s.id + "/label", { label: "Code 212 Ready" });
      if (window.rafraichirPastille) window.rafraichirPastille();
      apres(s.version + " porte maintenant le label « Code 212 Ready ».");
    } catch (err) {
      erreur.textContent = err.message;
      erreur.hidden = false;
      bouton.disabled = false;
    }
  });
  return el("div", { style: "display:grid;gap:10px" }, [bouton, erreur]);
}
