// Project the two preview surfaces in depth order. Group adjacent segments into
// strokes to avoid thousands of style changes per frame on Android WebView.
(() => {
  const { $, state, prefersReducedMotion } = window.BudsApp;
  const stage = $("home-stage"), canvas = $("silk");
  const ctx = canvas.getContext("2d");
  if (!ctx) return; // keep the static Blender fallback
  const {cos, sin, PI} = Math, tau = 2 * PI;
  const hash = n => (sin(n * 75.72) * 42342.671 % 1 + 1) % 1;
  const lines = 48, sections = 32, points = 6;
  let strips, ordered;
  function prepare() {
    if (strips) return;
    strips = Array.from({length:lines * sections}, (_, index) => ({
    j:Math.floor(index / sections), coords:new Float32Array(2 * (points + 1))
  }));
    ordered = strips.slice();
  }

  function draw(t) {
    prepare();
    const wave = !!state.waveMotion;
    ctx.setTransform(2,0,0,2,360,330);
    ctx.clearRect(-180,-165,360,330);
    ctx.save();
    ctx.translate(0,142);
    ctx.scale(86-9*cos(t),6);
    const glow = ctx.createRadialGradient(0,0,0,0,0,1);
    glow.addColorStop(0,"rgba(92,255,205,.15)");
    glow.addColorStop(1,"rgba(13,209,193,0)");
    ctx.fillStyle = glow;
    ctx.fillRect(-1,-1,2,2);
    ctx.restore();
    for (let i=0;i<112;i++) {
      const a=hash(i)*tau+t*(i%2?1:-1), r=95+hash(i+143)*64;
      ctx.fillStyle="rgba(166,255,238,"+hash(i+43)*(.19+.18*cos(t*2+i))+")";
      ctx.beginPath();
      ctx.arc(r*cos(a),r*sin(a)*.94,.26+hash(i+295)*.56,0,tau);
      ctx.fill();
    }
    ctx.translate(0,5*cos(t)-1);
    const pitch=.32*sin(t)+.15, roll=wave?-.32+.16*sin(t):.19*sin(2*t)-t;
    for (let j=0;j<lines;j++) {
      const u=j/(lines-1), v=u*2-1;
      for (let n=0;n<sections;n++) {
        const strip=strips[j*sections+n];
        for (let k=0;k<=points;k++) {
          const a=(n+k/points)*tau/sections;
          let x,y,z;
          if (wave) {
            const b=PI*v*.495, r=107*cos(b), w=3*a-2*t+v*4;
            x=r*cos(a)+9*sin(w)*cos(b);
            z=r*sin(a);
            y=107*sin(b)+cos(b)*(26*sin(w)+11*sin(2*a+t));
          } else {
            const b=3*a+t*2+1.6+v*.62, r=79+(31+7*sin(t))*cos(b)+v*8;
            x=-r*sin(2*a);
            y=r*cos(2*a);
            z=43*sin(b)+v*13;
          }
          const h=y*cos(pitch)-z*sin(pitch);
          strip.coords[k*2]=x*cos(roll)-h*sin(roll);
          strip.coords[k*2+1]=x*sin(roll)+h*cos(roll);
          if (k===points/2) {
            strip.z=y*sin(pitch)+z*cos(pitch);
            strip.pulse=(.5+.5*cos((wave?2:3)*a-2*t+(wave?v*3:u*1.7)))**(wave?18:14);
          }
        }
      }
    }
    ordered.sort((a,b)=>a.z-b.z);
    ctx.lineCap="round";
    for (const {coords,j,z,pulse} of ordered) {
      const h=(z/(wave?110:62)+1)*.5, u=j/(lines-1), edge=j===0||j===lines-1;
      const lum=Math.min(1,.18+.72*h+.44*pulse+.09*cos(u*17+t));
      const shine=(.5+.5*cos(11*u+t*2+.008*coords[7]))**4;
      const g=lum*lum, alpha=Math.min(.95,.15+.62*h+.15*pulse+(edge?.16:0));
      ctx.strokeStyle="rgba("+[Math.round(12+92*g+112*shine*g),Math.round(93+158*lum),
        Math.round(101+114*lum+36*shine),alpha].join(",")+")";
      ctx.lineWidth=(edge?1.14:wave?1:.67)+.25*pulse;
      ctx.beginPath();
      ctx.moveTo(coords[0],coords[1]);
      for(let k=2;k<coords.length;k+=2) ctx.lineTo(coords[k],coords[k+1]);
      ctx.stroke();
    }
    canvas.classList.add("painted");
    canvas.dataset.design=wave?"wave":"silk";
  }

  let frame=0, last=0, elapsed=0;
  function tick(now) {
    if (now-last>=48) {
      elapsed+=Math.min(80,now-last);
      last=now;
      draw(tau*(elapsed%8000)/8000);
    }
    frame=requestAnimationFrame(tick);
  }
  function sync() {
    cancelAnimationFrame(frame);
    frame=0;
    if (document.hidden || state.page!=="home" || stage.matches(".is-on,.is-closing")) return;
    // Delay the first projection until the WebView has presented its launch frame.
    frame=requestAnimationFrame(now=>{
      last=now;
      draw(tau*(elapsed%8000)/8000);
      if (!prefersReducedMotion()) frame=requestAnimationFrame(tick);
    });
  }
  new MutationObserver(sync).observe(stage,{attributes:true,attributeFilter:["class"]});
  document.addEventListener("buds:page",sync);
  document.addEventListener("visibilitychange",sync);
  matchMedia("(prefers-reduced-motion: reduce)").addListener(sync);
  window.BudsApp.syncSilk=sync;
  sync();
})();
