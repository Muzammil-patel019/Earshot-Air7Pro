// Draws a QR code for short texts: up to 38 capitals, digits and a few signs. That fits one
// size of code (version 2, 25 by 25), so none of the tables for the other 39 are needed.
(() => {
  const SIGNS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
  const SIZE = 25;
  const DATA_BYTES = 28;
  const CHECK_BYTES = 16;

  // Numbers in the field that QR codes calculate in
  const powers = [1];
  for (let i = 1; i < 255; i++) {
    const next = powers[i - 1] * 2;
    powers.push(next > 255 ? next ^ 0x11d : next);
  }
  const times = (a, b) => (a && b ? powers[(powers.indexOf(a) + powers.indexOf(b)) % 255] : 0);

  function dataBytes(text) {
    const bits = [];
    const add = (value, size) => {
      for (let i = size - 1; i >= 0; i--) bits.push((value >> i) & 1);
    };
    add(0b0010, 4); // capitals and digits
    add(text.length, 9);
    for (let i = 0; i < text.length; i += 2) {
      const first = SIGNS.indexOf(text[i]);
      if (i + 1 < text.length) add(first * 45 + SIGNS.indexOf(text[i + 1]), 11);
      else add(first, 6);
    }
    add(0, Math.min(4, DATA_BYTES * 8 - bits.length));
    while (bits.length % 8) bits.push(0);
    const bytes = [];
    for (let i = 0; i < bits.length; i += 8) bytes.push(parseInt(bits.slice(i, i + 8).join(""), 2));
    for (let i = 0; bytes.length < DATA_BYTES; i++) bytes.push(i % 2 ? 0x11 : 0xec);
    return bytes;
  }

  /** The bytes that let a camera repair what it can't see. */
  function checkBytes(data) {
    let divisor = [1];
    for (let i = 0; i < CHECK_BYTES; i++) {
      const next = [...divisor, 0];
      divisor.forEach((value, at) => {
        next[at + 1] ^= times(value, powers[i]);
      });
      divisor = next;
    }
    const rest = [...data, ...Array(CHECK_BYTES).fill(0)];
    data.forEach((_, i) => {
      const factor = rest[i];
      divisor.forEach((value, at) => {
        rest[i + at] ^= times(value, factor);
      });
    });
    return rest.slice(data.length);
  }

  const MASKS = [
    (x, y) => (x + y) % 2 === 0,
    (x, y) => y % 2 === 0,
    (x) => x % 3 === 0,
    (x, y) => (x + y) % 3 === 0,
    (x, y) => (Math.floor(y / 2) + Math.floor(x / 3)) % 2 === 0,
    (x, y) => ((x * y) % 2) + ((x * y) % 3) === 0,
    (x, y) => (((x * y) % 2) + ((x * y) % 3)) % 2 === 0,
    (x, y) => (((x + y) % 2) + ((x * y) % 3)) % 2 === 0,
  ];

  function draw(bytes, mask) {
    const grid = Array.from({ length: SIZE }, () => Array(SIZE).fill(null));
    const square = (left, top, size, on) => {
      for (let y = top; y < top + size; y++)
        for (let x = left; x < left + size; x++) if (grid[y]?.[x] !== undefined) grid[y][x] = on;
    };
    [
      [0, 0],
      [SIZE - 7, 0],
      [0, SIZE - 7],
    ].forEach(([x, y]) => {
      square(x - 1, y - 1, 9, false);
      square(x, y, 7, true);
      square(x + 1, y + 1, 5, false);
      square(x + 2, y + 2, 3, true);
    });
    square(16, 16, 5, true);
    square(17, 17, 3, false);
    square(18, 18, 1, true);
    for (let i = 8; i < SIZE - 8; i++) grid[6][i] = grid[i][6] = i % 2 === 0;

    // Which mask this is, with its own check bits, twice around the corners
    let code = mask << 10;
    for (let i = 14; i >= 10; i--) if ((code >> i) & 1) code ^= 0x537 << (i - 10);
    code = ((mask << 10) | code) ^ 0x5412;
    for (let i = 0; i < 15; i++) {
      const on = ((code >> i) & 1) === 1;
      grid[i < 6 ? i : i < 8 ? i + 1 : SIZE - 15 + i][8] = on;
      grid[8][i < 8 ? SIZE - 1 - i : i < 9 ? 7 : 14 - i] = on;
    }
    grid[SIZE - 8][8] = true;

    // The text runs up and down in columns two wide, from the right
    const bits = bytes.flatMap((byte) => [7, 6, 5, 4, 3, 2, 1, 0].map((i) => (byte >> i) & 1));
    let at = 0;
    let up = true;
    for (let right = SIZE - 1; right > 0; right -= 2) {
      if (right === 6) right = 5; // a fixed pattern is there
      for (let i = 0; i < SIZE; i++) {
        const y = up ? SIZE - 1 - i : i;
        [right, right - 1].forEach((x) => {
          if (grid[y][x] === null) grid[y][x] = (bits[at++] === 1) !== MASKS[mask](x, y);
        });
      }
      up = !up;
    }
    return grid;
  }

  /** How hard a pattern is to read: long runs, blocks, false corners and uneven light. */
  function penalty(grid) {
    let total = 0;
    const lines = [...grid, ...grid.map((_, x) => grid.map((row) => row[x]))];
    lines.forEach((line) => {
      const text = line.map(Number).join("");
      (text.match(/0{5,}|1{5,}/g) ?? []).forEach((run) => {
        total += run.length - 2;
      });
      for (let i = 0; i + 11 <= SIZE; i++)
        if (["10111010000", "00001011101"].includes(text.slice(i, i + 11))) total += 40;
    });
    for (let y = 1; y < SIZE; y++)
      for (let x = 1; x < SIZE; x++) {
        const here = grid[y][x];
        if (here === grid[y - 1][x] && here === grid[y][x - 1] && here === grid[y - 1][x - 1])
          total += 3;
      }
    const dark = grid.flat().filter(Boolean).length / SIZE ** 2;
    return total + Math.floor(Math.abs(dark - 0.5) * 20) * 10;
  }

  /** Rows of true and false, true for a dark square. */
  function qrCode(text) {
    const data = dataBytes(text);
    const bytes = [...data, ...checkBytes(data)];
    const grids = MASKS.map((_, mask) => draw(bytes, mask));
    return grids.reduce((best, grid) => (penalty(grid) < penalty(best) ? grid : best));
  }

  /** The same as a picture, with the quiet edge that cameras look for. */
  function qrPicture(text) {
    const path = qrCode(text)
      .flatMap((row, y) => row.map((on, x) => (on ? `M${x + 4} ${y + 4}h1v1h-1z` : "")))
      .join("");
    const size = SIZE + 8;
    return `<svg viewBox="0 0 ${size} ${size}" shape-rendering="crispEdges" role="img" aria-label="QR code"><path d="${path}" /></svg>`;
  }

  Object.assign(window.BudsApp, { qrCode, qrPicture });
})();
