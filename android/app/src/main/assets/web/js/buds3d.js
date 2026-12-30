// The earbuds and their case, drawn from 3D models with WebGL, and only while something moves.
// buds.bin is the right bud, in millimetres; the left one is its mirror image.
// case.bin is the base, the lid and the fittings inside a clear lid. X is right, Y is away from the viewer, Z is up.
(() => {
  const app = window.BudsApp;
  const { springTo, jumpTo, prefersReducedMotion } = app;
  const DEG = Math.PI / 180;

  // How each finish reflects light: case, inside of the case and its gloss, front of the bud,
  // thin edge, body, ear tip. `glass` is the tint of a lid you can see through.
  const FINISHES = {
    white: {
      paint: [
        [0.84,0.85,0.88], [0.52,0.54,0.58], [0.08,0.08,0.09],
        [0.88,0.89,0.91], [0.65,0.69,0.74], [0.74,0.76,0.8], [0.63,0.65,0.68],
      ],
    },
    black: {
      paint: [
        [0.018,0.019,0.023], [0.006,0.007,0.009], [0.014,0.015,0.018],
        [0.031,0.033,0.04], [0.14,0.15,0.17], [0.013,0.014,0.017], [0.024,0.025,0.027],
      ],
    },
    blue: {
      paint: [
        [0.26,0.52,0.81], [0.07,0.16,0.29], [0.03,0.06,0.09],
        [0.34,0.62,0.92], [0.56,0.76,0.96], [0.18,0.38,0.63], [0.13,0.21,0.34],
      ],
    },
    grey: {
      paint: [
        [0.15, 0.152, 0.158],
        [0.006, 0.006, 0.006],
        [0.013, 0.013, 0.013],
        [0.21, 0.213, 0.223],
        [0.36, 0.365, 0.38],
        [0.007, 0.007, 0.007],
        [0.044, 0.044, 0.045],
      ],
    },
    gold: {
      paint: [
        [0.55, 0.49, 0.4],
        [0.36, 0.33, 0.28],
        [0.03, 0.03, 0.03],
        [0.56, 0.5, 0.41],
        [0.8, 0.72, 0.6],
        [0.36, 0.33, 0.285],
        [0.36, 0.335, 0.29],
      ],
    },
    red: {
      paint: [
        [0.62, 0.055, 0.036], [0.007, 0.005, 0.005], [0.012, 0.011, 0.011],
        [0.68, 0.06, 0.034], [0.86, 0.18, 0.11], [0.42, 0.032, 0.021], [0.05, 0.046, 0.042],
      ],
    },
    green: {
      paint: [
        [0.076, 0.277, 0.210], [0.003, 0.003, 0.003], [0.009, 0.009, 0.010],
        [0.076, 0.29, 0.209], [0.36, 0.69, 0.54], [0.038, 0.135, 0.093], [0.048, 0.046, 0.041],
      ],
    },
  };

  const VERTEX = `
    attribute vec3 position, normal;
    attribute vec2 extra; // shade from nearby parts, material
    uniform mat3 turn;
    uniform vec4 place;   // position and size
    uniform vec3 pivot;   // the point of the model that sits at that position
    uniform vec2 view;    // half the view, in millimetres
    uniform float mirror;
    uniform vec3 proportions;
    varying vec3 vPos, vNormal, vSpot;
    varying float vShade, vMat;
    const float EYE = 190.0;
    void main() {
      vec3 flip = vec3(mirror, 1.0, 1.0);
      vPos = turn * ((position * 32.767 - pivot) * flip * proportions) * place.w;
      vNormal = turn * (normal * flip / proportions);
      vShade = extra.x;
      vSpot = position * 32.767;
      vMat = floor(extra.y * 255.0 + 0.5);
      vec3 at = vPos + place.xyz;
      float depth = EYE + at.y;
      gl_Position = vec4(at.x / view.x * EYE, at.z / view.y * EYE, (at.y / 90.0) * depth, depth);
    }`;

  // A black studio with four softboxes, like a product photo, plus one light from below
  // that carries the colour of the current status.
  const FRAGMENT = `
    #extension GL_OES_standard_derivatives : enable
    precision highp float;
    uniform float alpha;
    uniform sampler2D wordmark;
    uniform vec4 status;
    uniform vec2 taps[3];  // ripples on the front: how far they have spread, how bright
    uniform float held;    // how far the line on the front has filled
    uniform vec4 led;      // the light bar on the case
    uniform vec3 paint[7]; // see FINISHES
    uniform vec4 glass;    // tint, and how much of the clear lid is showing
    varying vec3 vPos, vNormal, vSpot;
    varying float vShade, vMat;

    float box(vec3 p, vec3 r, vec3 c, vec2 half_, float rough) {
      vec3 n = normalize(-c);
      float down = dot(r, n);
      if (down > -0.02) return 0.0;
      float t = dot(c - p, n) / down;
      vec3 u = normalize(cross(vec3(0.0, 0.02, 1.0), n));
      vec3 q = p + r * t - c;
      vec2 at = abs(vec2(dot(q, u), dot(q, cross(n, u))));
      float soft = 5.0 + rough * rough * t * 3.4;
      vec2 e = smoothstep(half_ + soft, half_ - soft, at);
      vec2 keep = min(vec2(1.0), half_ / soft);
      return e.x * e.y * keep.x * keep.y;
    }

    float studio(vec3 p, vec3 r, float rough) {
      float l = 3.6 * box(p, r, vec3(-75.0, -55.0, 10.0), vec2(12.0, 58.0), rough);
      l += 4.4 * box(p, r, vec3(85.0, -34.0, 18.0), vec2(12.0, 62.0), rough);
      l += 2.7 * smoothstep(0.0, 1.0, r.z) * box(p, r, vec3(0.0, 8.0, 92.0), vec2(95.0, 66.0), rough);
      l += 1.6 * box(p, r, vec3(10.0, 95.0, 34.0), vec2(60.0, 14.0), rough);
      return l + 0.03 + 0.06 * smoothstep(-0.6, 1.0, r.z);
    }

    float wrap(vec3 n, vec3 l) { return max(0.0, dot(n, normalize(l)) * 0.6 + 0.4); }

    vec3 film(vec3 light) {
      light = (light * (2.51 * light + 0.03)) / (light * (2.43 * light + 0.59) + 0.14);
      return pow(clamp(light, 0.0, 1.0), vec3(1.0 / 2.2));
    }

    // Clear plastic: almost nothing face on, darker and more tinted where it is seen edge on.
    vec4 clearPlastic(vec3 n, vec3 v) {
      if (!gl_FrontFacing) n = -n;
      bool within = vMat < 7.5;
      float facing = max(0.0, dot(n, v));
      vec3 r = reflect(-v, n);
      float rim = pow(1.0 - facing, 2.2);
      float body = mix(0.07, 0.6, rim);
      if (vMat > 8.5 && abs(vSpot.z - 0.2) < 0.21) body = 0.7; // the lip
      float fill = wrap(n, vec3(-75.0, -55.0, 10.0)) + wrap(n, vec3(85.0, -34.0, 18.0)) + 0.9 * wrap(n, vec3(0.0, -20.0, 95.0));
      float shine = (0.045 + 0.955 * pow(1.0 - facing, 5.0)) * studio(vPos, r, 0.08);
      vec3 gloss = film(vec3(shine) * mix(glass.rgb, vec3(1.0), 0.6) * (gl_FrontFacing && !within ? 0.42 : 0.12));
      vec3 color = film(glass.rgb * fill * 0.28) * body + gloss;
      return vec4(color, clamp(max(body, max(gloss.r, max(gloss.g, gloss.b))), 0.0, 1.0));
    }

    void main() {
      vec3 n = normalize(vNormal);
      vec3 v = normalize(vec3(0.0, -190.0, 0.0) - vPos);
      if (glass.a > 0.0) {
        gl_FragColor = clearPlastic(n, v) * alpha * glass.a;
        return;
      }
      vec3 base = paint[5];
      vec3 f0 = vec3(0.038);
      float rough = 0.32, matte = 1.0;
      bool metal = vMat > 8.5;
      if (metal) { f0 = paint[0]; rough = 0.52; matte = 0.0; }                                // case
      else if (vMat > 7.5) { base = vec3(0.02); rough = 0.4; }                                    // light bar
      else if (vMat > 6.5) { base = paint[1]; f0 = paint[2]; rough = 0.46; }                // inside of the case
      else if (vMat > 5.5) { f0 = vec3(0.90, 0.68, 0.38); rough = 0.62; matte = 0.0; }         // contacts
      else if (vMat > 4.5) { base = vec3(0.004); f0 = vec3(0.01); rough = 0.7; }                                // mesh
      else if (vMat > 3.5) { base = paint[6]; f0 = vec3(0.035); rough = 0.55; }              // silicone
      else if (vMat > 1.5 && vMat < 2.5) { f0 = paint[4]; rough = 0.30; matte = 0.0; }       // thin edge
      else if (vMat > 0.5) { f0 = paint[3]; rough = 0.31; matte = 0.0; }                    // satin front and groove
      bool satin = vMat > 0.5 && vMat < 3.5;

      // Widen highlights where the surface curves faster than the pixels can show.
      vec3 dx = dFdx(n), dy = dFdy(n);
      rough = min(1.0, sqrt(rough * rough + min(0.5 * (dot(dx, dx) + dot(dy, dy)), 0.2)));

      float facing = max(0.0, dot(n, v));
      vec3 r = reflect(-v, n);
      vec3 fresnel = f0 + (max(vec3(1.0 - rough), f0) - f0) * pow(1.0 - facing, 5.0);
      float open = clamp(pow(facing + vShade, exp2(-16.0 * rough - 1.0)) - 1.0 + vShade, 0.0, 1.0);

      vec3 light = fresnel * studio(vPos, r, rough) * open;
      float fill = wrap(n, vec3(-75.0, -55.0, 10.0)) + wrap(n, vec3(85.0, -34.0, 18.0)) + 0.9 * wrap(n, vec3(0.0, -20.0, 95.0));
      light += base * matte * fill * vShade;

      // The satin front spreads each softbox into a wide sheen instead of reflecting its shape.
      if (satin) {
        float sheen = 1.15 * pow(max(0.0, dot(n, normalize(vec3(-0.81, -0.59, 0.11) + v))), 30.0);
        sheen += 1.3 * pow(max(0.0, dot(n, normalize(vec3(0.91, -0.37, 0.19) + v))), 30.0);
        sheen += 0.17 * pow(max(0.0, dot(n, normalize(vec3(0.0, -0.80, 0.60) + v))), 5.0);
        light += f0 * sheen;
      }

      if (metal) {
        float sheen = 1.0 * pow(max(0.0, dot(n, normalize(vec3(-0.81, -0.59, 0.11) + v))), 9.0);
        sheen += 1.15 * pow(max(0.0, dot(n, normalize(vec3(0.91, -0.37, 0.19) + v))), 9.0);
        sheen += 1.35 * pow(max(0.0, dot(n, normalize(vec3(0.0, -0.96, -0.28) + v))), 6.0);
        light += f0 * sheen;
      }

      float below = box(vPos, r, vec3(0.0, -46.0, -78.0), vec2(70.0, 26.0), max(rough, 0.3));
      light += status.rgb * status.a * (metal ? 0.3 : 1.0) * (fresnel * below * 2.2 * open + base * 0.35 * wrap(n, vec3(0.0, -46.0, -78.0)) * vShade);

      // Touch feedback lives on the front only, in signal orange.
      if (satin) {
        float away = length(vSpot.xz - vec2(-0.1, 6.0));
        float touch = 0.0;
        for (int i = 0; i < 3; i++) {
          float ring = (away - taps[i].x) / 1.5;
          touch += taps[i].y * exp(-ring * ring);
        }
        float line = step(2.5, vMat);
        float level = mix(2.8, 9.2, held);
        float lit = smoothstep(level + 0.35, level - 0.35, vSpot.z) * step(0.001, held);
        vec2 off = vec2(vSpot.x + 0.1, max(0.0, max(vSpot.z - level, 2.8 - vSpot.z)));
        float halo = exp(-dot(off, off) / 1.9) * step(0.001, held);
        touch += lit * line * 2.6 + (1.0 - line) * halo * 0.4 + line * (taps[0].y + taps[1].y + taps[2].y) * 1.4;
        light += vec3(0.15, 1.0, 0.68) * touch;
      }

      // Brushed centre band around the charging case, polished stem and gold ear-tip collar.
      if (metal) {
        float seam = abs(vSpot.z);
        if (seam < 2.4) {
          light *= mix(0.13, 0.68, smoothstep(0.0, 0.32, seam));
          light += f0 * 0.25 * smoothstep(2.05, 2.36, seam);
        }
        // Suppress subpixel grain on distant surfaces.
        float grain = sin(vSpot.y * 29.0 + vSpot.z * 12.0);
        light *= 1.0 + 0.035 * grain * (1.0 - smoothstep(0.05, 0.25, fwidth(vSpot.y)));
        vec2 uv = vec2(vSpot.x / 22.0, -vSpot.y / 5.5) + 0.5;
        if (vSpot.z > 9.5) light *= 1.0 - 0.83 * texture2D(wordmark, uv).a;
      }
      if (satin) {
        float across = vSpot.x / 4.0;
        float stripe = across + vSpot.z * 0.018 - 0.36;
        light *= 0.43 + 0.24 * across + 0.19 * across * across;
        light += f0 * 0.85 * exp(-13.0 * stripe * stripe);
        light += mix(f0, vec3(1.0), 0.25) * 0.44 * exp(-250.0 * pow(abs(stripe - 0.35), 2.0));
      }
      if (vMat < 0.5) light *= 0.79 + 0.25 * n.z;
      if (vMat > 3.5 && vMat < 4.5) {
        float along = dot(vSpot - vec3(5.8, 12.3, 6.1), vec3(0.50, 0.85, -0.16));
        float gold = smoothstep(-2.9, -2.25, along) * (1.0 - smoothstep(-1.4, 0.25, along));
        light = mix(light, vec3(0.52, 0.29, 0.036) * (0.28 + 0.72 * facing), gold);
      }
      if (vMat > 7.5 && !metal) light += led.rgb * led.a;

      gl_FragColor = vec4(film(light) * alpha, alpha);
    }`;

  const loads = {};
  const loadModel = (name) =>
    (loads[name] ??= fetch(name).then((r) => {
      if (!r.ok) throw new Error(`${name} not found`);
      return r.arrayBuffer();
    }));

  function setUp(gl, models) {
    gl.getExtension("OES_standard_derivatives");
    const program = gl.createProgram();
    [
      [gl.VERTEX_SHADER, VERTEX],
      [gl.FRAGMENT_SHADER, FRAGMENT],
    ].forEach(([type, source]) => {
      const shader = gl.createShader(type);
      gl.shaderSource(shader, source);
      gl.compileShader(shader);
      if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS) && !gl.isContextLost())
        throw new Error(gl.getShaderInfoLog(shader));
      gl.attachShader(program, shader);
    });
    gl.linkProgram(program);
    gl.useProgram(program);

    // The lid print follows the model coordinates as the hinge turns.
    const label = document.createElement("canvas");
    label.width = 512;
    label.height = 128;
    const ctx = label.getContext("2d");
    ctx.font = "115px sans-serif";
    ctx.textAlign = "center";
    ctx.fillText("realme", 256, 96);
    gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, label);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    gl.generateMipmap(gl.TEXTURE_2D);

    // Each part in a file: two counts, then 16 bytes per point, then the triangles.
    const parts = [];
    models.forEach((buffer) => {
      for (let start = 0; start < buffer.byteLength;) {
        const [vertices, indices] = new Uint32Array(buffer, start, 2);
        const points = gl.createBuffer();
        gl.bindBuffer(gl.ARRAY_BUFFER, points);
        gl.bufferData(
          gl.ARRAY_BUFFER,
          new Uint8Array(buffer, start + 8, vertices * 16),
          gl.STATIC_DRAW,
        );
        const triangles = gl.createBuffer();
        gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, triangles);
        const first = start + 8 + vertices * 16;
        gl.bufferData(
          gl.ELEMENT_ARRAY_BUFFER,
          new Uint16Array(buffer, first, indices),
          gl.STATIC_DRAW,
        );
        parts.push({ points, triangles, indices });
        start = first + Math.ceil((indices * 2) / 4) * 4;
      }
    });
    const layout = [
      ["position", 3, gl.SHORT, 0],
      ["extra", 2, gl.UNSIGNED_BYTE, 6],
      ["normal", 3, gl.SHORT, 8],
    ].map(([name, ...rest]) => [gl.getAttribLocation(program, name), ...rest]);
    layout.forEach(([at]) => gl.enableVertexAttribArray(at));

    gl.enable(gl.DEPTH_TEST);
    gl.enable(gl.CULL_FACE);
    gl.depthFunc(gl.LEQUAL);
    gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    const at = {};
    [
      "turn",
      "place",
      "pivot",
      "view",
      "mirror",
      "proportions",
      "alpha",
      "status",
      "taps",
      "held",
      "led",
      "paint",
      "glass",
    ].forEach((name) => (at[name] = gl.getUniformLocation(program, name)));

    // Depth first, so faded parts never show their own insides or each other's.
    function drawParts(items) {
      gl.disable(gl.BLEND);
      if (items.every(([, pose]) => pose.alpha >= 1)) {
        items.forEach(([part, pose]) => drawPart(part, pose));
        return;
      }
      gl.colorMask(false, false, false, false);
      items.forEach(([part, pose]) => drawPart(part, pose));
      gl.colorMask(true, true, true, true);
      gl.enable(gl.BLEND);
      items.forEach(([part, pose]) => drawPart(part, pose));
    }
    // The far walls first, then the near ones, over whatever is already there.
    function drawGlass(part, pose, tint, amount) {
      gl.uniform4f(at.glass, ...tint, amount);
      gl.enable(gl.BLEND);
      gl.depthMask(false);
      [gl.FRONT, gl.BACK].forEach((hidden) => {
        gl.cullFace(hidden);
        drawPart(part, pose);
      });
      gl.depthMask(true);
      gl.uniform4f(at.glass, 0, 0, 0, 0);
    }
    function drawPart(part, { turn, place, pivot, size = 1, mirror = 1, alpha = 1 }) {
      gl.bindBuffer(gl.ARRAY_BUFFER, part.points);
      gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, part.triangles);
      layout.forEach(([slot, count, type, offset]) =>
        gl.vertexAttribPointer(slot, count, type, true, 16, offset),
      );
      gl.uniformMatrix3fv(at.turn, false, turn);
      gl.uniform4f(at.place, ...place, size);
      gl.uniform3f(at.pivot, ...pivot);
      gl.uniform1f(at.mirror, mirror);
      gl.uniform3fv(at.proportions, part === bud ? shape.bud : shape.box);
      gl.uniform1f(at.alpha, Math.min(1, alpha));
      gl.frontFace(mirror > 0 ? gl.CCW : gl.CW);
      gl.drawElements(gl.TRIANGLES, part.indices, gl.UNSIGNED_SHORT, 0);
    }
    const [bud, base, lid, fittings] = parts;
    return { at, bud, base, lid, fittings, drawParts, drawGlass };
  }

  // Turn around the upright axis, then tilt towards the viewer, then lean sideways.
  function rotation(yaw, pitch, lean) {
    const [cy, sy, cp, sp, cl, sl] = [yaw, pitch, lean].flatMap((a) => [Math.cos(a), Math.sin(a)]);
    const m = [
      [cy, -sy, 0],
      [cp * sy, cp * cy, -sp],
      [sp * sy, sp * cy, cp],
    ];
    const row0 = m[0].map((x, i) => cl * x + sl * m[2][i]);
    const row2 = m[0].map((x, i) => -sl * x + cl * m[2][i]);
    const rows = [row0, m[1], row2];
    return [0, 1, 2].flatMap((c) => rows.map((row) => row[c]));
  }

  // 3x3 matrices, column by column
  const multiply = (a, b) =>
    [0, 1, 2].flatMap((c) =>
      [0, 1, 2].map((r) => a[r] * b[c * 3] + a[r + 3] * b[c * 3 + 1] + a[r + 6] * b[c * 3 + 2]),
    );
  const transform = (m, [x, y, z]) => [0, 1, 2].map((r) => m[r] * x + m[r + 3] * y + m[r + 6] * z);
  const mix = (a, b, t) => a + (b - a) * t;
  const mix3 = (a, b, t) => a.map((x, i) => mix(x, b[i], t));
  const ease = (from, to, x) => {
    const t = Math.max(0, Math.min(1, (x - from) / (to - from)));
    return t * t * (3 - 2 * t);
  };

  // The case scene is seen from above, like the product photo.
  const TILT = 36;
  const LID = { hinge: [0, 24.91, 0], open: -92 };
  const LEVEL = rotation(0, -TILT * DEG, 0); // undoes the tilt, to place things as seen on screen
  const DOCK = { place: [13.3, -1.8, -1.8], swing: 14.5 };
  const FLOAT = {
    left: transform(LEVEL, [-10.5, -22, 17]),
    right: transform(LEVEL, [12.5, -22, 36]),
  };

  let count = 0;
  // Approximate silhouettes from shared meshes. Preserve hinge and dock centres.
  const shapes = {
    // Air 7 Pro reference has a shallower case and more upright stems.
    0x064c12: { bud:[.98,.96,1.025], box:[1,1,.89], upright:true },
    0x066812: { bud:[1.04,1,.94], box:[1.04,1,1] },
    0x064812: { bud:[.95,.97,1.02], box:[.97,1,1] },
    base: { bud:[1,1,1], box:[1,1,1] },
  };
  let shape = shapes.base;
  let finish = "green";
  const painters = [];
  // The Android host opens this gate after the first UI frame is ready.
  let enable;
  const ready = new Promise(resolve => { enable = resolve; });
  window.__enableModels = () => enable();
  if (!window.EarshotAndroid) requestAnimationFrame(window.__enableModels);

  // Every picture of the buds changes colour together.
  app.paintBuds = (name, productId) => {
    const next = shapes[productId] || shapes.base;
    if ((name === finish && shape === next) || !FINISHES[name]) return;
    shape = next;
    finish = name;
    painters.forEach((paint) => paint());
  };

  /*
   * rest: where a bud settles, { x, z, yaw, pitch, lean, size } for the right one.
   *       `left` holds what differs for the left one. Millimetres and degrees.
   * caseScale: pixels per millimetre while the case is in view. Leave it out for buds alone.
   * keepCase: stay with the case after the buds have risen, instead of moving in on them.
   */
  function makeBuds(
    canvas,
    { scale, rest, left = {}, only = null, caseScale = 0, keepCase = false, onClosing = () => {}, onDrain = () => {}, onMeter = () => {} },
  ) {
    const id = `buds${count++}`;
    let gl;
    canvas.classList.add("is-missing");
    const buds = {
      left: { sign: -1, home: { ...rest, x: -rest.x, yaw: -rest.yaw, lean: -rest.lean, ...left } },
      right: { sign: 1, home: { ...rest } },
    };
    const now = {
      turn: 0,
      px: 0, // pointer
      py: 0,
      r: 1, // light from below
      g: 1,
      b: 1,
      glow: 0,
      near: caseScale ? 0 : 1, // 0: looking down at the case, 1: close to the buds
      lid: 0,
      solid: 0, // how much of the case is showing
      ledR: 0.03,
      ledG: 1,
      ledB: 0.05,
      led: 0,
      paint: 1, // from the finish before this one to this one
    };
    let from = FINISHES[finish];
    let to = from;
    Object.values(buds).forEach((b) =>
      Object.assign(b, {
        ...b.home,
        alpha: 0,
        rise: caseScale ? 0 : 1,
        spin: 0,
        press: 0,
        held: 0,
        taps: [0, 0, 0, 0, 0, 0],
      }),
    );
    let kit = null;
    let missing = false; // this phone can't draw it
    let waiting = null; // what to show once the models have arrived
    let queued = false;

    function draw() {
      queued = false;
      const w = canvas.clientWidth;
      const h = canvas.clientHeight;
      if (!kit || !w) return;
      const density = Math.min(3, window.devicePixelRatio || 1);
      const seen = canvas.getBoundingClientRect(); // narrow windows shrink the stage
      const pw = Math.round(seen.width * density);
      const ph = Math.round(seen.height * density);
      if (canvas.width !== pw || canvas.height !== ph) {
        canvas.width = pw;
        canvas.height = ph;
      }
      gl.viewport(0, 0, pw, ph);
      gl.clearColor(0, 0, 0, 0);
      gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
      const { near } = now;
      const fit = keepCase ? Math.min(1, w / 324, h / 290) : 1;
      const zoom = caseScale ? mix(caseScale * fit, scale, near) : scale;
      const tilt = (TILT + (keepCase ? 22 * (1 - now.lid) : 0)) * (1 - near);
      const camera = rotation(
        (now.turn + now.px * 9 * (1 - near)) * DEG,
        (tilt + now.py * 5 * (1 - near)) * DEG,
        0,
      );
      const lift = mix(-3, 15, now.lid) * (1 - near); // keeps the open case in the middle
      const put = (place) => {
        const [x, y, z] = transform(camera, place);
        return [x, y, z - lift];
      };
      gl.uniform2f(kit.at.view, w / 2 / zoom, h / 2 / zoom);
      gl.uniform4f(kit.at.status, now.r, now.g, now.b, now.glow);
      gl.uniform4f(kit.at.led, now.ledR, now.ledG, now.ledB, now.led * 0.75);

      const blend = to.paint.flatMap((color, i) => mix3(from.paint[i], color, now.paint));
      gl.uniform3fv(kit.at.paint, blend);
      const clear = mix(from.glass ? 1 : 0, to.glass ? 1 : 0, now.paint);
      let lidPose = null;

      if (kit.base && now.solid > 0.004) {
        gl.uniform2fv(kit.at.taps, [0, 0, 0, 0, 0, 0]);
        gl.uniform1f(kit.at.held, 0);
        const sink = [0, 0, -26 * near];
        const lid = multiply(camera, rotation(0, LID.open * now.lid * DEG, 0));
        lidPose = {
          turn: lid,
          place: put([0, LID.hinge[1], sink[2]]),
          pivot: LID.hinge,
          alpha: now.solid,
        };
        kit.drawParts([
          [kit.base, { turn: camera, place: put(sink), pivot: [0, 0, 0], alpha: now.solid }],
          [clear > 0.004 ? kit.fittings : kit.lid, lidPose],
        ]);
      }

      Object.entries(buds).forEach(([side, b]) => {
        if (b.alpha < 0.004) return;
        // From lying in the case, up and out, then round to face the viewer.
        const out = ease(0.12, 1, b.rise);
        const dock = [DOCK.place[0] * b.sign, DOCK.place[1], DOCK.place[2]];
        const [fx, fy, fz] = FLOAT[side];
        const over = [
          mix(dock[0], fx, ease(0.3, 1, b.rise)),
          mix(dock[1], fy, ease(0.3, 1, b.rise)),
          mix(dock[2], fz, ease(0, 0.85, b.rise)),
        ];
        const place = mix3(over, [b.x, 0, b.z], near);
        const yaw = -42 * b.sign * (1 - out) + (b.yaw + b.spin + now.px * 24 + b.press * b.sign * 5) * out;
        const pitch = mix(-90, b.pitch + now.py * 12 + b.press * 5 - tilt, out);
        // Ease into the display pose only after clearing the charging wells.
        const upright = shape.upright && caseScale ? out * (1 - near) : 0;
        const own = rotation((yaw + upright * b.sign * 12) * DEG, pitch * DEG,
          b.lean * out * (1 - .9 * upright) * DEG);
        const swing = rotation(DOCK.swing * b.sign * (1 - out) * DEG, 0, 0);
        gl.uniform2fv(kit.at.taps, b.taps);
        gl.uniform1f(kit.at.held, b.held);
        const pose = {
          turn: multiply(camera, multiply(swing, own)),
          place: put(place),
          pivot: [0, 3, 0],
          size: b.size * (1 - b.press * 0.05),
          mirror: b.sign,
          alpha: b.alpha,
        };
        kit.drawParts([[kit.bud, pose]]);
      });

      // Last, because the buds show through it.
      if (lidPose && clear > 0.004) {
        const tint = mix3(from.glass ?? to.glass, to.glass ?? from.glass, now.paint);
        kit.drawGlass(kit.lid, lidPose, tint, clear);
        if (clear < 0.996)
          kit.drawParts([[kit.lid, { ...lidPose, alpha: now.solid * (1 - clear) }]]);
      }
    }

    function redraw() {
      if (queued) return;
      queued = true;
      requestAnimationFrame(draw);
    }

    // Move any set of values with a spring; interrupted moves keep their speed.
    function set(how, name, target, spring) {
      const item = name === "all" ? now : buds[name];
      Object.entries(target).forEach(([key, value]) =>
        how(
          `${id}-${name}-${key}`,
          value,
          (x) => {
            item[key] = x;
            redraw();
          },
          spring,
        ),
      );
    }
    const move = (name, target, spring) => set(springTo, name, target, spring);
    const jump = (name, target) => set(jumpTo, name, target);
    jump("all", { ...now });
    painters.push(() => {
      from = {
        paint: to.paint.map((color, i) => mix3(from.paint[i], color, now.paint)),
        glass: now.paint > 0.5 ? to.glass : from.glass,
      };
      to = FINISHES[finish];
      jump("all", { paint: 0 });
      move("all", { paint: 1 }, { k: 60, c: 16 });
    });
    ["left", "right"].forEach((side) => {
      const { x, z, yaw, pitch, lean, size, alpha, rise, spin, press, held } = buds[side];
      jump(side, { x, z, yaw, pitch, lean, size, alpha, rise, spin, press, held });
    });

    function fail() {
      missing = true;
      canvas.classList.add("is-missing"); // the still pictures underneath show instead
      if (waiting) show(...waiting);
    }

    function start() {
      Promise.all((caseScale ? ["buds.bin", "case.bin"] : ["buds.bin"]).map(loadModel))
        .then((models) => {
          kit = setUp(gl, models);
          missing = false;
          canvas.classList.remove("is-missing");
          redraw();
          if (waiting) show(...waiting);
        })
        .catch(fail);
    }
    function initialize() {
      try {
        gl = canvas.getContext("webgl", {
          alpha: true, antialias: true, powerPreference: "low-power",
        });
        if (!gl) return fail();
        if (window.ResizeObserver) new ResizeObserver(redraw).observe(canvas);
        canvas.addEventListener("webglcontextlost", (e) => {
          e.preventDefault();
          kit = null;
          fail();
        });
        canvas.addEventListener("webglcontextrestored", start);
        start();
      } catch {
        fail();
      }
    }

    // Defer WebGL until the native startup frame and a visible scene.
    let requestModel;
    const requested = new Promise(resolve => { requestModel = resolve; });
    if (!caseScale) requestModel();
    if (location.search === "?flat") fail();
    else Promise.all([ready, requested]).then(() => {
      if (!window.IntersectionObserver) return initialize();
      const observer = new IntersectionObserver(entries => {
        if (!entries.some(entry => entry.isIntersecting)) return;
        observer.disconnect();
        requestAnimationFrame(initialize);
      });
      observer.observe(canvas);
    });

    // Each canvas owns its gesture, including hover before the first press.
    let grab = null;
    canvas.addEventListener("pointerdown", (e) => {
      if (e.button || grab) return;
      canvas.setPointerCapture(e.pointerId);
      canvas.dataset.drag = "1";
      grab = { turn: now.turn, id: e.pointerId, x: e.clientX, left: buds.left.spin, right: buds.right.spin };
    });
    canvas.addEventListener("pointermove", (e) => {
      if (!grab || grab.id !== e.pointerId) return;
      const by = (e.clientX - grab.x) * 0.9;
      if (keepCase) {
        jump("all", { turn: grab.turn + by * 400 / Math.max(1,canvas.clientWidth) });
        return;
      }
      ["left", "right"].forEach((side) => move(side, { spin: grab[side] + by }, { k: 420, c: 38 }));
    });
    const drop = e => {
      if (!grab || grab.id !== e.pointerId) return;
      grab = null;
      delete canvas.dataset.drag;
      if (keepCase) return;
      // Settle on the nearest full turn.
      ["left", "right"].forEach((side) =>
        move(side, { spin: Math.round(buds[side].spin / 360) * 360 }, { k: 46, c: 10.5 }),
      );
    };
    canvas.addEventListener("pointerup", drop);
    canvas.addEventListener("pointercancel", drop);
    canvas.addEventListener("lostpointercapture", drop);

    // present: which buds are there. Missing ones fade back and turn away.
    // docked: which buds are sitting in the open case.
    let shown = "";
    let closing = false;
    let previousDock = {};
    let opening = false;
    let latestPose = null;
    let steps = [];
    // Match the spring integrator's 32 ms cap so dropped frames cannot
    // advance the lid or search overlay ahead of the actual bud motion.
    let frame = null, elapsed = 0, previous = 0;
    function tick(time) {
      elapsed += Math.max(0, Math.min(32, time - previous));
      previous = time;
      const due = steps.filter(step => step.ms <= elapsed);
      steps = steps.filter(step => step.ms > elapsed);
      frame = steps.length ? requestAnimationFrame(tick) : null;
      due.forEach(step => step.fn());
    }
    const then = (ms, fn) => {
      if (prefersReducedMotion() || !ms) fn();
      else {
        steps.push({ ms, fn });
        if (frame === null) {
          elapsed = 0;
          previous = performance.now();
          frame = requestAnimationFrame(tick);
        }
      }
    };

    function settle(present) {
      ["left", "right"].forEach((side) => {
        const { sign, home } = buds[side];
        const here = present[side];
        if (only && side !== only) return;
        move(
          side,
          {
            alpha: here ? 1 : 0.2,
            x: home.x,
            size: here ? home.size : home.size * 0.92,
            yaw: here ? home.yaw : home.yaw - sign * 34,
            spin: 0,
          },
          { k: 34, c: 9 },
        );
      });
    }

    // A different pair must never resume an interrupted lift or return.
    function resetPose() {
      if (frame !== null) cancelAnimationFrame(frame);
      frame = null;
      steps = [];
      waiting = latestPose = null;
      opening = closing = false;
      shown = "";
      previousDock = {};
      onClosing(false);
      jump("all", { near: 0, lid: 0, led: 0, solid: 0 });
      for (const side of ["left", "right"]) jump(side, { alpha: 0, rise: 0 });
    }

    function show(on, present, docked = {}) {
      if (on) requestModel();
      waiting = null;
      if (caseScale && !kit && !missing) {
        waiting = [on, present, docked]; // don't let the opening play unseen
        return;
      }
      // Partial battery replies can arrive between the lid and the second bud.
      // Retain the newest pose without cancelling the opening. Disconnect immediately.
      if (opening && on && !docked.left && !docked.right) {
        latestPose = [on, present, docked];
        return;
      }
      opening = false;
      latestPose = null;
      const key = JSON.stringify([on, on && present, on && docked]);
      if (key === shown) return;
      const wasOn = shown.startsWith("[true");
      const resuming = on && closing;
      const arriving = on && !wasOn && !resuming;
      shown = key;
      if (resuming) {
        closing = false;
        onClosing(false);
      }
      if (frame !== null) cancelAnimationFrame(frame);
      frame = null;
      steps = [];
      if (!caseScale) {
        if (on) {
          if (arriving)
            ["left", "right"].forEach((side) =>
              jump(side, { spin: buds[side].sign * 230, size: 0.7 }),
            );
          settle(present);
        } else
          ["left", "right"].forEach((side) =>
            move(side, { alpha: 0, size: 0.8 }, { k: 60, c: 15 }),
          );
        return;
      }

      const both = (fn) => ["left", "right"].forEach(fn);
      const rise = (side, up) => move(side, { rise: up ? 1 : 0 }, { k: 30, c: 9.5 });
      const lid = (open) =>
        move("all", { lid: open ? 1 : 0, led: open ? 1 : 0 }, { k: 46, c: 11.5 });
      const solid = (yes, spring = { k: 60, c: 15 }) => move("all", { solid: yes ? 1 : 0 }, spring);
      const near = (yes) => move("all", { near: yes ? 1 : 0 }, { k: 24, c: 9 });

      const dockingBoth = on && docked.left && docked.right && !keepCase &&
        !previousDock.left && !previousDock.right && !arriving;
      const removed = on && ["left", "right"].some(side => previousDock[side] && !docked[side]);
      previousDock = on ? docked : {};
      if (!on) {
        if (!wasOn || keepCase) {
          solid(false);
          both((side) => move(side, { alpha: 0 }, { k: 60, c: 15 }));
          return;
        }
        closing = true;
        onClosing(true);
        // Reverse from the current pose, including a partially completed lift.
        const raised = Math.max(buds.left.rise, buds.right.rise) > 0.02;
        const back = now.near > 0.02 ? 480 : 0;
        near(false);
        if (raised) {
          lid(true);
          then(back / 2, () => solid(true, { k: 90, c: 18 }));
          both(side => move(side, {
            alpha: buds[side].alpha < .3 ? .2 : 1, spin: 0, size: 1, yaw: buds[side].home.yaw,
          }, { k: 46, c: 12 }));
        }
        // Mirror the 520 ms lift stagger. Meter progress shares the capped
        // scene clock so a slow frame cannot empty a lane ahead of its bud.
        const drain = (side, start) => {
          for (let i = 0; i <= 25; i++)
            then(start + i * 18, () => onDrain(side, 1 - i / 25));
        };
        const gap = buds.left.rise > .02 && buds.right.rise > .02 ? 520 : 0;
        then(back, () => rise("right", false));
        drain("right", back);
        then(back + gap, () => rise("left", false));
        drain("left", back + gap);
        const shut = back + gap + (raised ? 720 : 0);
        then(shut, () => lid(false));
        drain("case", shut);
        then(shut + 680, () => {
          solid(false);
          both(side => move(side, { alpha: 0 }, { k: 60, c: 15 }));
        });
        then(shut + 1020, () => {
          closing = false;
          onClosing(false);
        });
        return;
      }

      if (keepCase && docked.closed) {
        solid(true);
        both(side => { rise(side, false); move(side, { alpha: 1 }); });
        then(arriving ? 0 : 650, () => lid(false));
        return;
      }
      const anyDocked = docked.left || docked.right;
      const upright = { alpha: 1, size: 1, spin: 0 };
      let wait = 0;
      if (arriving) {
        jump("all", { near: 0, lid: 0, led: 0, solid: 0 });
        both((side) =>
          jump(side, {
            ...upright,
            alpha: 0,
            rise: 0,
            yaw: buds[side].home.yaw,
            x: buds[side].home.x,
          }),
        );
        then(120, () => solid(true, { k: 120, c: 22 }));
        then(180, () => {
          both((side) => jump(side, { alpha: 1 }));
          lid(true);
        });
        wait = 620;
      } else if (anyDocked || keepCase || resuming) {
        near(false);
        solid(true);
        lid(true);
        both((side) => move(side, { ...upright, yaw: buds[side].home.yaw }, { k: 34, c: 9 }));
        wait = 420;
      }

      // Buds that are out rise one after the other; docked ones lie back down.
      const stayIn = (side) => docked[side] || ((anyDocked || keepCase) && !present[side]);
      // Cue each meter from the same frame clock as its bud. Leave charging
      // levels visible in the case and replay only a newly lifted side.
      const gap = keepCase ? 130 : 520;
      const stagger = (arriving || resuming || removed) && !stayIn("left") && !stayIn("right");
      const delay = removed && !wait ? 100 : wait;
      both(side => {
        const up = !stayIn(side);
        const lifting = up && buds[side].rise < 0.02;
        if (!lifting) onMeter(side, true);
        else onMeter(side, false);
        const offset = dockingBoth ? (side === "left" ? gap : 0)
          : side === "right" && (stagger || (keepCase && wait)) ? gap : 0;
        then(delay + offset, () => {
          rise(side, up);
          if (lifting) onMeter(side, true);
        });
      });
      if (anyDocked || keepCase) return;
      opening = arriving || resuming || removed;
      then(opening ? delay + (stagger ? gap : 0) + 720 : wait, () => {
        opening = false;
        near(true);
        solid(false, { k: 80, c: 18 });
        settle(latestPose ? latestPose[1] : present);
        if (latestPose) {
          shown = JSON.stringify(latestPose);
          latestPose = null;
        }
      });
    }

    // The light under the buds takes the colour of the current status.
    const LIGHT = { signal: [0.03, 0.60, 0.38], live: [0.06, 0.8, 0.24], low: [1, 0.05, 0.08] };
    function setStatus(tone) {
      const [r, g, b] = LIGHT[tone] || [now.r, now.g, now.b];
      move("all", { r, g, b, glow: LIGHT[tone] ? 0.8 : 0 }, { k: 24, c: 10 });
    }
    // Green like the real one, red when the case itself is low.
    const setCaseLight = (low) =>
      move("all", low ? { ledR: 1, ledG: 0.08, ledB: 0.1 } : { ledR: 0.03, ledG: 1, ledB: 0.05 }, {
        k: 60,
        c: 15,
      });

    // Act out a gesture on one bud: 2 or 3 taps, or 0 to touch and hold.
    let acting = 0;
    let timers = [];
    function stopActing() {
      acting++;
      timers.forEach(clearTimeout);
      timers = [];
      ["left", "right"].forEach((side) => {
        buds[side].taps.fill(0);
        move(side, { press: 0, held: 0 }, { k: 160, c: 22 });
      });
    }
    const later = (ms, fn) => timers.push(setTimeout(fn, ms));
    const push = (side) => move(side, { press: 1 }, { k: 900, c: 42 });
    const release = (side) => move(side, { press: 0 }, { k: 420, c: 24 });

    function act(side, taps) {
      stopActing();
      if (prefersReducedMotion()) return;
      const mine = acting;
      if (!taps) {
        push(side);
        const began = performance.now();
        jump(side, { held: 0 });
        const fill = (time) => {
          if (mine !== acting) return;
          const p = Math.min(1, (time - began) / 900);
          jump(side, { held: Math.max(0.001, p) });
          if (p < 1) requestAnimationFrame(fill);
        };
        requestAnimationFrame(fill);
        later(1300, () => {
          release(side);
          move(side, { held: 0 }, { k: 70, c: 17 });
        });
        return;
      }
      for (let i = 0; i < taps; i++) {
        later(i * 260, () => {
          push(side);
          const began = performance.now();
          const spread = (time) => {
            if (mine !== acting) return;
            const p = Math.min(1, Math.max(0, time - began) / 700);
            const out = 1 - Math.pow(1 - p, 2.2);
            buds[side].taps[i * 2] = out * 21;
            buds[side].taps[i * 2 + 1] = p < 1 ? 0.75 * Math.pow(1 - p, 1.6) : 0;
            redraw();
            if (p < 1) requestAnimationFrame(spread);
          };
          requestAnimationFrame(spread);
        });
        later(i * 260 + 110, () => release(side));
      }
    }

    return { buds, move, faceFront: () => move("all", {turn: Math.round(now.turn / 360) * 360}), resetPose, prepare: requestModel, show, setStatus, setCaseLight, act, stopActing };
  }

  app.makeBuds = makeBuds;
})();
