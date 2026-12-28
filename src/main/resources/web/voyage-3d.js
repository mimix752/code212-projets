// Le voyage du commit : une scène three.js épinglée à l'écran pendant le défilement du parcours.
// Chaque étape occupe un écran : la caméra cadre la capsule de chrome qui entre dans l'anneau de sa station,
// le texte de l'étape s'affiche à gauche et sa carte à droite. Entre deux étapes, la caméra recule et suit le tube.
// three.js est servi depuis vendor/ (aucune ressource réseau). Sans WebGL, sur petit écran ou avec
// « réduire les animations », rien n'est chargé et la liste habituelle des étapes reste affichée.
import * as THREE from './vendor/three-r170.js';
import { RoomEnvironment } from './vendor/three-room-env.js';

const FOND = '#ece6ff';
const COULEURS = { rose: '#ff3fa4', violet: '#8b5cf6', cyan: '#22d3ee', vert: '#3ef0a1' };
// Preuve gagnée en arrivant à chaque station (la 1re crée la capsule, la 5e la labellise)
const PREUVES = [null, { texte: '#10', couleur: '#3ef0a1' }, { texte: '2d85', couleur: '#a98bff' }, { texte: '♥', couleur: '#38e1ff' }, null];
// Le tube serpente vers le fond de la scène ; les points impairs sont les cinq stations
const POINTS = [
  [-15, 2.5, 8], [-8, 0.4, 3], [-4, -0.6, 0], [0, 0, -3], [4.5, 1, -6], [6, 0, -11],
  [4, -1, -15], [0, 0.3, -19], [-4.5, 1.2, -22], [-6, 0, -27], [-4, -0.5, -32], [1, 0, -37],
];

const section = document.getElementById('parcours');
const ecranLarge = matchMedia('(min-width: 900px)');
const calme = matchMedia('(prefers-reduced-motion: reduce)');

if (section && ecranLarge.matches && !calme.matches && webglDisponible()) demarrer();

function webglDisponible() {
  try { return !!document.createElement('canvas').getContext('webgl2'); } catch { return false; }
}

function demarrer() {
  const etapes = [...section.querySelectorAll('li.et')];
  const liste = section.querySelector('ol')?.parentElement;
  if (etapes.length !== 5 || !liste) return;

  // ---- La scène épinglée : canvas, texte de l'étape, carte de l'étape
  const scene3d = document.createElement('div');
  scene3d.className = 'v3-scene';
  scene3d.setAttribute('aria-hidden', 'true');       // la liste reste lue par les lecteurs d'écran
  scene3d.innerHTML = `<div class="v3-collant"><canvas class="v3-toile"></canvas>
    <div class="v3-texte"><span class="v3-num"></span><h3></h3><p></p></div>
    <div class="v3-carte et on"></div></div>`;
  const toile = scene3d.querySelector('canvas');
  const blocTexte = scene3d.querySelector('.v3-texte');
  const blocCarte = scene3d.querySelector('.v3-carte');
  const contenus = etapes.map((li) => ({
    num: li.querySelector('.et-num').textContent,
    titre: li.querySelector('h3').textContent,
    texte: li.querySelector('.et-texte p').textContent,
    carte: li.querySelector('.et-illus'),
  }));

  let rendu;
  try {
    rendu = new THREE.WebGLRenderer({ canvas: toile, antialias: true, powerPreference: 'high-performance' });
  } catch { return; }
  liste.after(scene3d);
  liste.classList.add('v3-lecteurs');               // la liste reste dans la page, pour les lecteurs d'écran seulement
  section.classList.add('voyage3d');
  rendu.setPixelRatio(Math.min(devicePixelRatio || 1, 1.5));
  rendu.toneMapping = THREE.ACESFilmicToneMapping;
  rendu.toneMappingExposure = 0.95;

  const scene = new THREE.Scene();
  scene.background = new THREE.Color(FOND);
  scene.fog = new THREE.Fog(FOND, 12, 34);
  scene.environment = new THREE.PMREMGenerator(rendu).fromScene(new RoomEnvironment(), 0.04).texture;
  scene.add(new THREE.HemisphereLight('#ffffff', '#c9b8ff', 1.1));
  const soleil = new THREE.DirectionalLight('#ffffff', 2.2);
  soleil.position.set(-4, 8, 6);
  scene.add(soleil);
  const camera = new THREE.PerspectiveCamera(32, 1, 0.1, 100);

  // ---- Le tube de verre et sa fibre d'énergie (vive derrière la capsule, pâle devant)
  const chemin = new THREE.CatmullRomCurve3(POINTS.map((p) => new THREE.Vector3(...p)));
  const SEGMENTS = 700;
  scene.add(new THREE.Mesh(new THREE.TubeGeometry(chemin, SEGMENTS, 0.5, 64, false), new THREE.MeshPhysicalMaterial({
    color: '#ffffff', roughness: 0.04, transmission: 1, thickness: 0.5, ior: 1.45,
    attenuationColor: new THREE.Color('#b9a6ff'), attenuationDistance: 2.5, clearcoat: 1, clearcoatRoughness: 0.05,
    envMapIntensity: 1.3, transparent: true,
  })));
  scene.add(new THREE.Mesh(new THREE.TubeGeometry(chemin, SEGMENTS, 0.03, 8, false),
    new THREE.MeshBasicMaterial({ color: '#cdbff5' })));
  const fibreGeo = new THREE.TubeGeometry(chemin, SEGMENTS, 0.045, 8, false);
  {
    const c = new THREE.Color(), rose = new THREE.Color(COULEURS.rose), violet = new THREE.Color(COULEURS.violet), cyan = new THREE.Color(COULEURS.cyan);
    const n = fibreGeo.attributes.position.count, couleurs = new Float32Array(n * 3);
    for (let i = 0; i < n; i++) {
      const u = Math.floor(i / 9) / SEGMENTS;
      if (u < 0.5) c.copy(rose).lerp(violet, u * 2); else c.copy(violet).lerp(cyan, (u - 0.5) * 2);
      couleurs.set([c.r * 1.6, c.g * 1.6, c.b * 1.6], i * 3);
    }
    fibreGeo.setAttribute('color', new THREE.BufferAttribute(couleurs, 3));
  }
  const fibre = new THREE.Mesh(fibreGeo, new THREE.MeshBasicMaterial({ vertexColors: true, toneMapped: false }));
  scene.add(fibre);

  // position (en abscisse curviligne) des stations : les points de contrôle impairs
  const echantillons = 3000, uStations = [1, 3, 5, 7, 9].map((k) => {
    let meilleur = 0, d = Infinity;
    for (let i = 0; i <= echantillons; i++) {
      const e = chemin.getPointAt(i / echantillons).distanceToSquared(chemin.points[k]);
      if (e < d) { d = e; meilleur = i / echantillons; }
    }
    return meilleur;
  });

  // ---- Les stations : anneau de métal et liseré qui s'allume au passage
  const halo = texteHalo();
  const metal = new THREE.MeshPhysicalMaterial({ color: '#d7dcf0', metalness: 1, roughness: 0.18 });
  const liseres = uStations.map((u) => {
    const p = chemin.getPointAt(u), t = chemin.getTangentAt(u);
    const anneau = new THREE.Mesh(new THREE.TorusGeometry(0.62, 0.06, 24, 96), metal);
    const lisere = new THREE.Mesh(new THREE.TorusGeometry(0.62, 0.02, 12, 96),
      new THREE.MeshBasicMaterial({ color: new THREE.Color(0.5, 2.6, 3.2), toneMapped: false, transparent: true, opacity: 0.3 }));
    for (const m of [anneau, lisere]) { m.position.copy(p); m.lookAt(p.clone().add(t)); scene.add(m); }
    return lisere;
  });

  // ---- La capsule, son aura et les preuves en orbite
  const capsule = new THREE.Group();
  const coque = new THREE.Mesh(new THREE.CapsuleGeometry(0.22, 0.95, 16, 48),
    new THREE.MeshPhysicalMaterial({ color: '#eef0f8', metalness: 1, roughness: 0.1, clearcoat: 1 }));
  const axe = new THREE.Group();                      // grand axe de la capsule le long de x, puis du tube
  axe.rotation.z = Math.PI / 2;
  axe.add(coque);
  capsule.add(axe);
  const bague = new THREE.Mesh(new THREE.TorusGeometry(0.225, 0.025, 12, 48),
    new THREE.MeshBasicMaterial({ color: new THREE.Color(0.5, 2.4, 2.8), toneMapped: false }));
  bague.rotation.y = Math.PI / 2;
  capsule.add(bague);
  const aura = new THREE.Sprite(new THREE.SpriteMaterial({ map: halo, color: COULEURS.violet, transparent: true, opacity: 0.5, depthWrite: false }));
  aura.scale.setScalar(2.2);
  capsule.add(aura);
  capsule.add(new THREE.PointLight('#38e1ff', 2.5, 3));
  scene.add(capsule);
  const pieces = PREUVES.map((preuve) => {
    if (!preuve) return null;
    const bord = new THREE.MeshPhysicalMaterial({ color: preuve.couleur, metalness: 1, roughness: 0.22 });
    const piece = new THREE.Mesh(new THREE.CylinderGeometry(0.14, 0.14, 0.04, 48),
      [bord, new THREE.MeshBasicMaterial({ map: textePiece(preuve.texte, preuve.couleur) }), bord]);
    piece.visible = false;
    scene.add(piece);
    return piece;
  });
  const vert = new THREE.Color(COULEURS.vert), blanc = new THREE.Color('#eef0f8');

  // poussière de lumière le long du tube
  {
    const n = 900, pts = new Float32Array(n * 3);
    for (let i = 0; i < n; i++) {
      const p = chemin.getPointAt(Math.random());
      pts.set([p.x + (Math.random() - 0.5) * 4, p.y + (Math.random() - 0.5) * 3, p.z + (Math.random() - 0.5) * 4], i * 3);
    }
    const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.BufferAttribute(pts, 3));
    scene.add(new THREE.Points(g, new THREE.PointsMaterial({ color: '#ffffff', size: 0.035, transparent: true, opacity: 0.9 })));
  }

  // ---- La caméra : un plan de côté à chaque station, un plan large pendant le trajet
  const haut = new THREE.Vector3(0, 1, 0);
  // La caméra se place du côté d'où la capsule file de gauche à droite à l'écran (sinon, à la Recette, elle reculait)
  const cote = (u) => new THREE.Vector3().crossVectors(chemin.getTangentAt(u), haut).normalize();
  const cles = [chemin.getPointAt(0.02).add(cote(0.02).multiplyScalar(9)).add(new THREE.Vector3(0, 3, 0))];
  uStations.forEach((u, i) => {
    cles.push(chemin.getPointAt(u).add(cote(u).multiplyScalar(7.2)).add(new THREE.Vector3(0, 1.1, 0)));
    if (i < 4) {
      const m = (u + uStations[i + 1]) / 2;
      cles.push(chemin.getPointAt(m).add(cote(m).multiplyScalar(9.5)).add(new THREE.Vector3(0, 3.4, 0)));
    }
  });
  const trajetCamera = new THREE.CatmullRomCurve3(cles);

  // ---- Défilement → s ∈ [-1, 4] : -1 avant la 1re station, i à la station i, avec un arrêt à chaque station
  let sCourant = -1, raf = 0, visible = false, dernier = performance.now(), active = -1;
  const lisse = (x) => { const k = Math.min(1, Math.max(0, x)); return k * k * (3 - 2 * k); };
  function sVoulu() {
    const r = scene3d.getBoundingClientRect(), h = innerHeight;
    const q = Math.min(1, Math.max(0, -r.top / Math.max(1, r.height - h))) * 5;   // 0 → 5
    if (q < 0.35) return -1 + lisse(q / 0.35);
    const i = Math.min(4, Math.floor(q)), f = q - i;
    return i === 4 ? 4 : i + lisse((f - 0.55) / 0.45);
  }
  const uDe = (s) => {
    if (s <= 0) return 0.02 + (uStations[0] - 0.02) * (s + 1);
    const i = Math.min(3, Math.floor(s));
    return uStations[i] + (uStations[i + 1] - uStations[i]) * (s - i);
  };
  const cleDe = (s) => (s <= 0 ? s + 1 : 2 * s + 1) / (cles.length - 1);

  function montrer(i) {
    if (i === active) return;
    active = i;
    const c = contenus[i];
    blocTexte.querySelector('.v3-num').textContent = c.num;
    blocTexte.querySelector('h3').textContent = c.titre;
    blocTexte.querySelector('p').textContent = c.texte;
    blocCarte.replaceChildren(c.carte.cloneNode(true));   // la carte réelle de l'étape, avec ses animations CSS
  }

  function dessiner(maintenant) {
    raf = 0;
    const dt = Math.min(0.05, Math.max(0, (maintenant - dernier) / 1000));
    dernier = maintenant;
    sCourant += (sVoulu() - sCourant) * (1 - Math.exp(-dt * 6));
    const s = sCourant, temps = maintenant / 1000;

    // texte et carte : ceux de la station la plus proche, en fondu pendant le trajet
    const proche = Math.max(0, Math.min(4, Math.round(s)));
    montrer(proche);
    const nettete = s < -0.5 ? 0 : Math.max(0, 1 - Math.abs(s - proche) * 3);
    for (const bloc of [blocTexte, blocCarte]) {
      bloc.style.opacity = nettete.toFixed(3);
      bloc.style.transform = `translateY(${((1 - nettete) * 24).toFixed(1)}px)`;
    }

    const u = uDe(s), p = chemin.getPointAt(u), t = chemin.getTangentAt(u);
    capsule.position.copy(p);
    capsule.quaternion.setFromUnitVectors(new THREE.Vector3(1, 0, 0), t);
    coque.rotation.y = temps * 0.9;                    // la capsule tourne sur son grand axe
    fibre.geometry.setDrawRange(0, Math.floor(u * SEGMENTS) * 48);

    const arrivees = uStations.filter((us) => u >= us - 0.002).length;
    liseres.forEach((l, i) => {
      l.material.opacity = i >= arrivees ? 0.3 : Math.abs(u - uStations[i]) < 0.004 ? 0.75 + 0.25 * Math.sin(temps * 5) : 0.9;
    });
    let n = 0;
    pieces.forEach((piece, i) => {
      if (!piece) return;
      piece.visible = arrivees > i;
      if (!piece.visible) return;
      const a = temps * 1.3 + n * 2.1;
      piece.position.set(p.x + Math.cos(a) * 0.8, p.y + 0.25 + Math.sin(a * 0.8) * 0.08, p.z + Math.sin(a) * 0.8);
      n++;
    });
    const label = arrivees === 5 ? lisse((u - uStations[4] + 0.006) / 0.006) : 0;
    coque.material.color.copy(blanc).lerp(vert, label);
    coque.material.emissive.set('#0b5a3c').multiplyScalar(label * 0.4);
    aura.material.color.set(label > 0.5 ? COULEURS.vert : COULEURS.violet);

    camera.position.copy(trajetCamera.getPoint(Math.min(1, Math.max(0, cleDe(s)))));
    // La capsule dans le haut de l'écran : le texte et la carte de l'étape restent dessous, à l'écart du tube
    const distance = camera.position.distanceTo(p);
    camera.lookAt(p);
    camera.translateY(-distance * 0.13);
    // les preuves gardent leur face gravée vers la caméra, à l'endroit
    for (const piece of pieces) if (piece && piece.visible) { piece.quaternion.copy(camera.quaternion); piece.rotateX(Math.PI / 2); }
    rendu.render(scene, camera);
    if (visible && !document.hidden) raf = requestAnimationFrame(dessiner);
  }

  function relancer() { if (!raf && visible) { dernier = performance.now(); raf = requestAnimationFrame(dessiner); } }
  function redimensionner() {
    const w = toile.clientWidth, h = toile.clientHeight;
    rendu.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
    sCourant = sVoulu();
    relancer();
  }
  addEventListener('resize', redimensionner);
  new IntersectionObserver(([e]) => { visible = e.isIntersecting; relancer(); }).observe(scene3d);
  document.addEventListener('visibilitychange', relancer);
  ecranLarge.addEventListener('change', () => location.reload());
  redimensionner();

  window.__voyage3d = { sauter: () => { sCourant = sVoulu(); }, etat: () => ({ s: sCourant, uStations }) };
}

function texteHalo() {
  const cv = document.createElement('canvas'); cv.width = cv.height = 128;
  const g = cv.getContext('2d'), d = g.createRadialGradient(64, 64, 0, 64, 64, 64);
  d.addColorStop(0, 'rgba(255,255,255,1)'); d.addColorStop(0.25, 'rgba(255,255,255,.5)'); d.addColorStop(1, 'rgba(255,255,255,0)');
  g.fillStyle = d; g.fillRect(0, 0, 128, 128);
  const t = new THREE.CanvasTexture(cv); t.colorSpace = THREE.SRGBColorSpace; return t;
}

function textePiece(texte, couleur) {
  const cv = document.createElement('canvas'); cv.width = cv.height = 256;
  const g = cv.getContext('2d');
  g.fillStyle = couleur; g.fillRect(0, 0, 256, 256);
  g.fillStyle = '#06141c'; g.font = `800 ${texte.length > 3 ? 78 : 104}px Inter, system-ui, sans-serif`;
  g.textAlign = 'center'; g.textBaseline = 'middle';
  g.fillText(texte, 128, 136);
  const t = new THREE.CanvasTexture(cv);
  t.colorSpace = THREE.SRGBColorSpace;
  t.center.set(0.5, 0.5);
  t.rotation = Math.PI / 2;
  return t;
}
