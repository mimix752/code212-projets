"use strict";
/* Les trois robots de Code 212, portés de la maquette. Usage : new RobotOrbe(el, { taille: 360 }).monter() */
class RobotConnexion extends Composant {
  constructor(racine, props) {
    super(racine, props);
    racine.innerHTML = RobotConnexion.GABARIT;
    this.state = { x: 0, y: 0 };
    this.el = null;
    this.calme = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  }
  componentDidMount() {
    if (this.calme || typeof window === 'undefined') return;
    this.bouger = (e) => {
      if (this.cadre) return;
      this.cadre = requestAnimationFrame(() => {
        this.cadre = 0;
        if (!this.el) return;
        const r = this.el.getBoundingClientRect();
        const cx = r.left + r.width / 2, cy = r.top + r.height * 0.35;
        const x = Math.max(-1, Math.min(1, (e.clientX - cx) / 500));
        const y = Math.max(-1, Math.min(1, (e.clientY - cy) / 400));
        this.setState({ x: Math.round(x * 100) / 100, y: Math.round(y * 100) / 100 });
      });
    };
    window.addEventListener('mousemove', this.bouger);
  }
  componentWillUnmount() {
    if (this.bouger) window.removeEventListener('mousemove', this.bouger);
    if (this.cadre) cancelAnimationFrame(this.cadre);
  }
  renderVals() {
    const cache = !!this.props.cache;
    const sauts = this.props.sauts ?? 0;
    const taille = this.props.taille ?? 260;
    const { x, y } = cache ? { x: 0, y: 0.15 } : this.state;
    const k = taille / 260;
    const main = (gauche) => {
      const repos = gauche ? 'left:0px;top:236px' : 'left:206px;top:236px';
      const devant = gauche ? 'left:71px;top:94px' : 'left:135px;top:94px';
      return `position:absolute;${cache ? devant : repos};width:54px;height:54px;border-radius:50% 50% 46% 46%;background:radial-gradient(circle at 34% 28%,#ffffff,#e3e8f3 45%,#9aa6c1);box-shadow:inset -6px -8px 12px rgba(30,40,80,.35),0 10px 18px rgba(0,0,0,.45);transition:left .38s cubic-bezier(.3,1.4,.5,1),top .38s cubic-bezier(.3,1.4,.5,1);z-index:3`;
    };
    return {
      refRobot: (el) => { this.el = el; },
      cadre: `width:${Math.round(260 * k)}px;height:${Math.round(350 * k)}px`,
      styleEchelle: `position:relative;width:260px;height:340px;transform:scale(${k});transform-origin:top left`,
      styleSaut: `position:absolute;inset:0;transform-origin:130px 200px;${sauts && !this.calme ? `animation:${sauts % 2 ? 'rb-sautA' : 'rb-sautB'} .95s ease-out` : ''}`,
      styleTete: `position:absolute;left:30px;top:36px;width:200px;height:170px;transform:perspective(700px) rotateY(${x * 22}deg) rotateX(${-y * 14}deg);transition:transform .12s ease-out;z-index:2`,
      styleYeux: `position:absolute;inset:0;display:flex;align-items:center;justify-content:center;gap:30px;transform:translate(${x * 14}px,${y * 9}px);transition:transform .12s ease-out`,
      styleMainG: main(true),
      styleMainD: main(false),
    };
  }
}
RobotConnexion.GABARIT = `<div data-style="cadre"> <div data-style="styleEchelle"> <div class="rb-anim" style="position:absolute;inset:0;animation:rb-plane 3.4s ease-in-out infinite"> <div data-ref="refRobot" class="rb-anim" data-style="styleSaut"> <div style="position:absolute;left:126px;top:4px;width:8px;height:40px;border-radius:4px;background:linear-gradient(90deg,#9aa6c4,#e8ecf7,#8b96b3)"></div> <div class="rb-anim" style="position:absolute;left:116px;top:-8px;width:28px;height:28px;border-radius:50%;background:radial-gradient(circle at 35% 30%,#ffd1ea,#ff4fa3 55%,#b81f6d);box-shadow:0 0 14px 3px rgba(255,79,163,.6);animation:rb-antenne 2s ease-in-out infinite"></div> <div style="position:absolute;left:46px;top:202px;width:168px;height:118px;border-radius:50% 50% 44% 44% / 58% 58% 42% 42%;background:radial-gradient(circle at 34% 24%,#ffffff 0%,#eef2fa 30%,#c3cbdc 68%,#8a96b0 100%);box-shadow:inset -12px -16px 26px rgba(30,40,80,.35),0 22px 34px rgba(0,0,0,.5)"> <div style="position:absolute;left:44px;top:34px;width:80px;height:46px;border-radius:16px;background:linear-gradient(160deg,#141d44,#0a1130);box-shadow:inset 0 3px 8px rgba(0,0,0,.6),0 0 0 3px rgba(169,139,255,.55);display:flex;align-items:center;justify-content:center;font:700 20px 'Space Grotesk',sans-serif;color:#ff6fbd;text-shadow:0 0 10px rgba(255,79,163,.9)">212</div> </div> <div data-style="styleTete"> <div style="position:absolute;left:-14px;top:52px;width:30px;height:56px;border-radius:14px;background:linear-gradient(90deg,#8a96b0,#dfe5f1);box-shadow:inset 0 0 0 3px #38e1ff"></div> <div style="position:absolute;right:-14px;top:52px;width:30px;height:56px;border-radius:14px;background:linear-gradient(270deg,#8a96b0,#dfe5f1);box-shadow:inset 0 0 0 3px #38e1ff"></div> <div style="position:absolute;inset:0;border-radius:74px 74px 64px 64px;background:radial-gradient(circle at 32% 22%,#ffffff 0%,#f1f4fb 26%,#cbd3e3 62%,#8995af 100%);box-shadow:inset -14px -18px 30px rgba(30,40,80,.38),inset 10px 10px 20px rgba(255,255,255,.7),0 20px 30px rgba(0,0,0,.45)"></div> <div style="position:absolute;left:24px;top:30px;right:24px;bottom:30px;border-radius:48px;background:radial-gradient(ellipse at 50% 30%,#1d2a5e,#0a1130 70%);box-shadow:inset 0 6px 16px rgba(0,0,0,.75),0 0 0 4px rgba(56,225,255,.25);overflow:hidden"> <div data-style="styleYeux"> <div class="rb-anim" style="width:34px;height:42px;border-radius:17px;background:radial-gradient(circle at 40% 35%,#e9feff,#4ff3ff 55%,#14b8d6);box-shadow:0 0 18px 4px rgba(79,243,255,.75);animation:rb-cligne 4.6s infinite"></div> <div class="rb-anim" style="width:34px;height:42px;border-radius:17px;background:radial-gradient(circle at 40% 35%,#e9feff,#4ff3ff 55%,#14b8d6);box-shadow:0 0 18px 4px rgba(79,243,255,.75);animation:rb-cligne 4.6s infinite"></div> </div> <div style="position:absolute;left:18px;top:8px;width:70px;height:22px;border-radius:50%;background:linear-gradient(180deg,rgba(255,255,255,.28),rgba(255,255,255,0));transform:rotate(-12deg)"></div> </div> <div style="position:absolute;left:64px;bottom:14px;width:72px;height:10px;border-radius:5px;background:rgba(255,79,163,.0)"></div> </div> <div data-style="styleMainG"></div> <div data-style="styleMainD"></div> </div> </div> <div class="rb-anim" style="position:absolute;left:70px;bottom:-6px;width:120px;height:16px;border-radius:50%;background:radial-gradient(ellipse,rgba(56,225,255,.35),transparent 70%);animation:rb-ombre 3.4s ease-in-out infinite"></div> </div> </div>`;

class RobotOrbe extends Composant {
  constructor(racine, props) {
    super(racine, props);
    racine.innerHTML = RobotOrbe.GABARIT;
    this.state = { x: 0, y: 0 };
    this.el = null;
    this.calme = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  }
  componentDidMount() {
    if (this.calme || typeof window === 'undefined') return;
    this.bouger = (e) => {
      if (this.cadreRaf) return;
      this.cadreRaf = requestAnimationFrame(() => {
        this.cadreRaf = 0;
        if (!this.el) return;
        const r = this.el.getBoundingClientRect();
        const x = Math.max(-1, Math.min(1, (e.clientX - (r.left + r.width / 2)) / 500));
        const y = Math.max(-1, Math.min(1, (e.clientY - (r.top + r.height / 2)) / 400));
        this.setState({ x: Math.round(x * 100) / 100, y: Math.round(y * 100) / 100 });
      });
    };
    window.addEventListener('mousemove', this.bouger);
  }
  componentWillUnmount() {
    if (this.bouger) window.removeEventListener('mousemove', this.bouger);
    if (this.cadreRaf) cancelAnimationFrame(this.cadreRaf);
  }
  renderVals() {
    const t = this.props.taille ?? 320;
    const k = t / 320;
    const { x, y } = this.state;
    return {
      refRobot: (el) => { this.el = el; },
      cadre: `width:${Math.round(320 * k)}px;height:${Math.round(384 * k)}px`,
      echelle: `position:relative;width:320px;height:384px;transform:scale(${k});transform-origin:top left`,
      styleTete: `position:absolute;left:50px;top:40px;width:220px;height:220px;transform:perspective(700px) rotateY(${x * 24}deg) rotateX(${-y * 16}deg);transition:transform .12s ease-out`,
      styleYeux: `position:absolute;inset:0;display:flex;align-items:center;justify-content:center;gap:34px;transform:translate(${x * 16}px,${y * 10 - 6}px);transition:transform .12s ease-out`,
    };
  }
}
RobotOrbe.GABARIT = `<div data-style="cadre"> <div data-style="echelle"> <div class="ro-anim" style="position:absolute;left:40px;top:300px;width:240px;height:70px;border-radius:50%;background:radial-gradient(ellipse,rgba(169,139,255,.45),transparent 68%);animation:ro-halo 3s ease-in-out infinite"></div> <div style="position:absolute;left:50px;top:286px;width:220px;height:60px;transform:perspective(500px) rotateX(68deg)"> <div class="ro-anim" style="position:absolute;inset:0;border-radius:50%;background:conic-gradient(from 0deg,#38e1ff,#a98bff,#ff4fa3,#38e1ff);-webkit-mask:radial-gradient(farthest-side,transparent calc(100% - 9px),#000 calc(100% - 8px));mask:radial-gradient(farthest-side,transparent calc(100% - 9px),#000 calc(100% - 8px));animation:ro-tourne 4s linear infinite;box-shadow:0 0 30px rgba(56,225,255,.5)"></div> </div> <div class="ro-anim" style="position:absolute;inset:0;animation:ro-plane 3s ease-in-out infinite"> <div data-ref="refRobot" data-style="styleTete"> <div class="ro-anim" style="position:absolute;left:-34px;top:96px;width:44px;height:20px;border-radius:10px;background:linear-gradient(180deg,#e7e0ff,#8f74e8);box-shadow:0 6px 14px rgba(0,0,0,.4);transform-origin:right center;animation:ro-aileG 2.4s ease-in-out infinite"></div> <div class="ro-anim" style="position:absolute;right:-34px;top:96px;width:44px;height:20px;border-radius:10px;background:linear-gradient(180deg,#e7e0ff,#8f74e8);box-shadow:0 6px 14px rgba(0,0,0,.4);transform-origin:left center;animation:ro-aileD 2.4s ease-in-out infinite"></div> <div style="position:absolute;inset:0;border-radius:50%;background:radial-gradient(circle at 30% 24%,#ffffff 0%,#f3efff 18%,#c4b2ff 46%,#7b5ce6 76%,#3f2a9e 100%);box-shadow:inset -18px -22px 40px rgba(30,15,90,.55),0 26px 40px rgba(0,0,0,.5)"></div> <div style="position:absolute;left:34px;top:56px;width:152px;height:104px;border-radius:50%;background:radial-gradient(ellipse at 50% 35%,#1f2a62,#080d26 72%);box-shadow:inset 0 8px 18px rgba(0,0,0,.8),0 0 0 4px rgba(255,255,255,.35)"> <div data-style="styleYeux"> <div class="ro-anim" style="width:26px;height:38px;border-radius:13px;background:radial-gradient(circle at 40% 30%,#ffe9f5,#ff6fbd 55%,#c62a7f);box-shadow:0 0 18px 4px rgba(255,111,189,.7);animation:ro-cligne 5.2s infinite"></div> <div class="ro-anim" style="width:26px;height:38px;border-radius:13px;background:radial-gradient(circle at 40% 30%,#ffe9f5,#ff6fbd 55%,#c62a7f);box-shadow:0 0 18px 4px rgba(255,111,189,.7);animation:ro-cligne 5.2s infinite"></div> </div> <div style="position:absolute;left:58px;bottom:16px;width:36px;height:10px;border-bottom:4px solid #38e1ff;border-radius:0 0 20px 20px"></div> </div> <div style="position:absolute;left:40px;top:22px;width:70px;height:34px;border-radius:50%;background:linear-gradient(180deg,rgba(255,255,255,.85),rgba(255,255,255,0));transform:rotate(-24deg)"></div> <div style="position:absolute;left:94px;top:-18px;width:32px;height:32px;border-radius:50%;background:radial-gradient(circle at 35% 30%,#e9feff,#38e1ff 55%,#0f8fb0);box-shadow:0 0 18px rgba(56,225,255,.8)"></div> </div> </div> </div> </div>`;

class RobotRover extends Composant {
  constructor(racine, props) {
    super(racine, props);
    racine.innerHTML = RobotRover.GABARIT;
    this.state = { x: 0, y: 0 };
    this.el = null;
    this.calme = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  }
  componentDidMount() {
    if (this.calme || typeof window === 'undefined') return;
    this.bouger = (e) => {
      if (this.cadreRaf) return;
      this.cadreRaf = requestAnimationFrame(() => {
        this.cadreRaf = 0;
        if (!this.el) return;
        const r = this.el.getBoundingClientRect();
        const x = Math.max(-1, Math.min(1, (e.clientX - (r.left + r.width / 2)) / 500));
        const y = Math.max(-1, Math.min(1, (e.clientY - (r.top + r.height / 2)) / 400));
        this.setState({ x: Math.round(x * 100) / 100, y: Math.round(y * 100) / 100 });
      });
    };
    window.addEventListener('mousemove', this.bouger);
  }
  componentWillUnmount() {
    if (this.bouger) window.removeEventListener('mousemove', this.bouger);
    if (this.cadreRaf) cancelAnimationFrame(this.cadreRaf);
  }
  renderVals() {
    const t = this.props.taille ?? 280;
    const k = t / 280;
    const { x, y } = this.state;
    return {
      refRobot: (el) => { this.el = el; },
      cadre: `width:${Math.round(280 * k)}px;height:${Math.round(340 * k)}px`,
      echelle: `position:relative;width:280px;height:340px;transform:scale(${k});transform-origin:top left`,
      styleTete: `position:absolute;left:40px;top:40px;width:200px;height:150px;transform:perspective(700px) rotateY(${x * 22}deg) rotateX(${-y * 14}deg);transition:transform .12s ease-out`,
      styleOeil: `position:absolute;inset:0;display:flex;align-items:center;justify-content:center;transform:translate(${x * 46}px,${y * 8}px);transition:transform .12s ease-out`,
    };
  }
}
RobotRover.GABARIT = `<div data-style="cadre"> <div data-style="echelle"> <div class="rv-anim" style="position:absolute;inset:0;animation:rv-roule 2.6s ease-in-out infinite"> <div style="position:absolute;left:78px;top:6px;width:6px;height:46px;border-radius:3px;background:#9aa6c4;transform:rotate(-14deg);transform-origin:bottom"></div> <div class="rv-anim" style="position:absolute;left:66px;top:0;width:20px;height:20px;border-radius:50%;background:radial-gradient(circle at 35% 30%,#d9ffef,#3ef0a1 60%,#12a865);box-shadow:0 0 14px rgba(62,240,161,.8);animation:rv-led 1.6s ease-in-out infinite"></div> <div style="position:absolute;left:196px;top:6px;width:6px;height:46px;border-radius:3px;background:#9aa6c4;transform:rotate(14deg);transform-origin:bottom"></div> <div class="rv-anim" style="position:absolute;left:194px;top:0;width:20px;height:20px;border-radius:50%;background:radial-gradient(circle at 35% 30%,#d9ffef,#3ef0a1 60%,#12a865);box-shadow:0 0 14px rgba(62,240,161,.8);animation:rv-led 1.6s ease-in-out .8s infinite"></div> <div data-ref="refRobot" data-style="styleTete"> <div style="position:absolute;inset:0;border-radius:34px;background:linear-gradient(155deg,#ffffff 0%,#eef1f8 30%,#c6cddd 72%,#929db5 100%);box-shadow:inset -12px -14px 26px rgba(30,40,80,.35),inset 8px 8px 16px rgba(255,255,255,.8),0 18px 28px rgba(0,0,0,.45)"></div> <div style="position:absolute;left:0;right:0;bottom:0;height:26px;border-radius:0 0 34px 34px;background:linear-gradient(90deg,#ffb547,#ff8a3d)"></div> <div style="position:absolute;left:22px;top:24px;right:22px;height:76px;border-radius:38px;background:linear-gradient(180deg,#141d44,#070c24);box-shadow:inset 0 6px 14px rgba(0,0,0,.8);overflow:hidden"> <div class="rv-anim" style="position:absolute;top:0;bottom:0;width:30px;background:linear-gradient(90deg,transparent,rgba(56,225,255,.25),transparent);animation:rv-scan 2.8s ease-in-out infinite"></div> <div data-style="styleOeil"> <div style="width:52px;height:52px;border-radius:50%;background:radial-gradient(circle at 38% 34%,#ffffff 0 10%,#7ff7ff 22%,#19c7e6 55%,#0a6f8a 100%);box-shadow:0 0 22px 6px rgba(56,225,255,.65);display:flex;align-items:center;justify-content:center"> <div style="width:20px;height:20px;border-radius:50%;background:#06122b"></div> </div> </div> </div> </div> <div style="position:absolute;left:28px;top:196px;width:34px;height:64px;border-radius:17px;background:linear-gradient(90deg,#929db5,#eef1f8);box-shadow:0 8px 14px rgba(0,0,0,.4)"></div> <div style="position:absolute;left:218px;top:196px;width:34px;height:64px;border-radius:17px;background:linear-gradient(270deg,#929db5,#eef1f8);box-shadow:0 8px 14px rgba(0,0,0,.4)"></div> <div style="position:absolute;left:70px;top:184px;width:140px;height:84px;border-radius:24px;background:linear-gradient(160deg,#ffffff,#cfd5e3 60%,#97a2ba);box-shadow:inset -8px -10px 18px rgba(30,40,80,.3),0 12px 20px rgba(0,0,0,.4)"> <div style="position:absolute;left:30px;top:22px;width:80px;height:38px;border-radius:12px;background:#0b1430;display:flex;align-items:center;justify-content:center;gap:6px"> <span class="rv-anim" style="width:10px;height:10px;border-radius:50%;background:#3ef0a1;animation:rv-led 1.2s infinite"></span> <span class="rv-anim" style="width:10px;height:10px;border-radius:50%;background:#ffb547;animation:rv-led 1.2s .4s infinite"></span> <span class="rv-anim" style="width:10px;height:10px;border-radius:50%;background:#ff4fa3;animation:rv-led 1.2s .8s infinite"></span> </div> </div> </div> <div style="position:absolute;left:46px;top:270px;width:188px;height:52px;border-radius:26px;background:#1a2140;box-shadow:inset 0 0 0 5px #2c3560,0 14px 22px rgba(0,0,0,.5);overflow:hidden"> <div class="rv-anim" style="position:absolute;inset:8px 16px;border-radius:18px;background:repeating-linear-gradient(90deg,#3a4472 0 10px,#232b52 10px 20px);animation:rv-chenille .6s linear infinite"></div> <div style="position:absolute;left:10px;top:10px;width:32px;height:32px;border-radius:50%;background:radial-gradient(circle,#ffb547 0 30%,#59618c 32%)"></div> <div style="position:absolute;right:10px;top:10px;width:32px;height:32px;border-radius:50%;background:radial-gradient(circle,#ffb547 0 30%,#59618c 32%)"></div> </div> <div style="position:absolute;left:40px;top:318px;width:200px;height:16px;border-radius:50%;background:radial-gradient(ellipse,rgba(255,181,71,.3),transparent 70%)"></div> </div> </div>`;

window.RobotConnexion = RobotConnexion; window.RobotOrbe = RobotOrbe; window.RobotRover = RobotRover;
