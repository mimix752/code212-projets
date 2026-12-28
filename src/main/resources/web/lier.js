"use strict";
/*
 * Mini-moteur de liaison des pages. La maquette marque ses « trous » avec des attributs :
 *   data-style="nom"   le style de l'élément vient de vals.nom
 *   data-texte="nom"   son texte (jamais du HTML : pas d'injection possible)
 *   data-classe="nom"  classes ajoutées à ses classes de départ
 *   data-attr="aria-pressed:nom"  un attribut
 *   data-ref="nom"     l'élément est passé à vals.nom(el) une fois, au montage
 *   data-clic / data-focus / data-blur / data-saisie="nom"  vals.nom est appelé
 * Un rendu ne touche que ce qui a changé : les éléments, le canvas et les animations restent en place.
 */
class Composant {
  constructor(racine, props = {}) {
    this.racine = racine;
    this.props = props;
    this.state = {};
    this.vals = {};
    this.enfants = [];
    this._prevu = false;
    racine.setAttribute("data-composant", "");
    this.calme = typeof matchMedia === "function" && matchMedia("(prefers-reduced-motion: reduce)").matches;
  }

  setState(maj) {
    Object.assign(this.state, typeof maj === "function" ? maj(this.state) : maj);
    if (this._prevu) return;
    this._prevu = true;
    requestAnimationFrame(() => { this._prevu = false; this.rendre(); });
  }

  /** Les éléments marqués qui appartiennent à ce composant, pas à un composant imbriqué. */
  marques(sel) {
    const liste = [];
    if (this.racine.matches(sel)) liste.push(this.racine);
    this.racine.querySelectorAll(sel).forEach((el) => {
      if (el.closest("[data-composant]") === this.racine) liste.push(el);
    });
    return liste;
  }

  rendre() {
    const v = this.renderVals();
    this.vals = v;
    for (const el of this.marques("[data-style]")) {
      const s = v[el.dataset.style];
      if (s !== undefined && el._style !== s) { el.style.cssText = s; el._style = s; }
    }
    for (const el of this.marques("[data-texte]")) {
      const t = v[el.dataset.texte];
      if (t !== undefined && el.textContent !== String(t)) el.textContent = t;
    }
    for (const el of this.marques("[data-classe]")) {
      if (el._base === undefined) el._base = el.className;
      const c = v[el.dataset.classe];
      const voulu = (el._base + " " + (c || "")).trim();
      if (el.className !== voulu) el.className = voulu;
    }
    for (const el of this.marques("[data-attr]")) {
      for (const paire of el.dataset.attr.split(";")) {
        const [attr, nom] = paire.split(":");
        const val = v[nom];
        if (val === undefined || val === null || val === false) el.removeAttribute(attr);
        else if (el.getAttribute(attr) !== String(val)) el.setAttribute(attr, val);
      }
    }
    for (const enfant of this.enfants) enfant.rendre();
  }

  monter() {
    const v = this.renderVals();
    this.vals = v;
    for (const el of this.marques("[data-ref]")) {
      const f = v[el.dataset.ref];
      if (typeof f === "function") f(el);
    }
    const evenements = { "data-clic": "click", "data-focus": "focus", "data-blur": "blur", "data-saisie": "input" };
    for (const [attr, type] of Object.entries(evenements)) {
      for (const el of this.marques("[" + attr + "]")) {
        const nom = el.getAttribute(attr);
        el.addEventListener(type, (e) => { const f = this.vals[nom]; if (typeof f === "function") f(e); });
      }
    }
    this.rendre();
    if (this.componentDidMount) this.componentDidMount();
    return this;
  }

  renderVals() { return {}; }
}
window.Composant = Composant;
