// Test the actual case timeline with a virtual clock and immediate spring targets.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const path = require("node:path");
const queue = new Map();
const targets = {};
let now = 0, reduced = false;
function set(key, value, draw) {
  targets[key] = value;
  draw(value);
}
const BudsApp = {springTo: set, jumpTo: set, prefersReducedMotion: () => reduced};
const file = path.join(__dirname, "../app/src/main/assets/web/js/buds3d.js");
vm.runInNewContext(fs.readFileSync(file, "utf8"), {
  window: {BudsApp, EarshotAndroid:{}}, location:{search:"?flat"},
  performance: {now: () => now},
  requestAnimationFrame(cb) { queue.set(cb, cb); return cb; },
  cancelAnimationFrame(cb) { queue.delete(cb); },
});
function step(ms) {
  now += ms;
  const callbacks = [...queue.values()];
  queue.clear();
  callbacks.forEach(cb => cb(now));
}
function advance(ms) {
  while (ms-- > 0) step(1);
}
let closing = false;
const meters = {}, remaining = {};
const scene = BudsApp.makeBuds({classList:{add(){}}, addEventListener(){}},
  {onDrain: (side, fraction) => remaining[side] = fraction, onMeter: (side, visible) => meters[side] = visible, onClosing: value => closing = value, scale:5.6, caseScale:2.45, rest:{x:13, z:1, yaw:-30, pitch:6, lean:-6, size:1}});
const both = {left:true, right:true};
function pose(lid, right, left, near) {
  assert.deepEqual(["all-lid","right-rise","left-rise","all-near"].map(k => targets["buds0-"+k]),
    [lid,right,left,near]);
}
scene.show(true, both);
advance(100);
scene.show(true, {left:true, right:false});
advance(79);
pose(0,0,0,0);
advance(1);
pose(1,0,0,0);
assert.deepEqual(meters, {left:false, right:false});
advance(440);
pose(1,0,1,0);
assert.deepEqual(meters, {left:true, right:false});
advance(519);
assert.equal(meters.right, false);
advance(1);
assert.equal(meters.right, true);
pose(1,1,1,0);
advance(720);
pose(1,1,1,1);
assert.equal(scene.buds.right.alpha, .2);
scene.show(false, {});
scene.show(true, both);
advance(210);
scene.show(false, {});
advance(2000);
assert.equal(targets["buds0-all-solid"], 0);
assert.equal(scene.buds.left.alpha, 0);
scene.show(true, both);
advance(1860);
pose(1,1,1,1);
scene.show(false, {});
assert.equal(closing, true);
pose(1,1,1,0);
step(1500); // Renderer stalled, lid must still be open.
pose(1,1,1,0);
advance(448);
pose(1,0,1,0);
assert.equal(remaining.right, 1);
assert.equal(targets["buds0-all-solid"], 1);
scene.show(false, {});
advance(234);
assert(remaining.right < .6 && remaining.right > .4);
advance(286);
assert.equal(remaining.right,0);
assert.equal(remaining.left,1);
pose(1,0,0,0);
advance(719);
assert.equal(remaining.left,0);
pose(1,0,0,0);
advance(1);
pose(0,0,0,0);
assert.equal(remaining.case,1);
advance(680);
assert.equal(remaining.case,0);
assert.equal(targets["buds0-all-solid"], 0);
assert.equal(closing, true);
advance(340);
assert.equal(closing, false);
scene.show(true, both);
advance(1860);
scene.show(false, {});
advance(560);
scene.show(true, both);
assert.equal(closing, false);
advance(2600);
pose(1,1,1,1);
assert.equal(scene.buds.left.alpha, 1);
scene.show(true, both, both);
advance(420);
pose(1,0,1,0);
advance(1080);
pose(1,0,0,0);
assert.deepEqual(meters, {left:true, right:true});
scene.show(true, both, {right:true});
assert.deepEqual(meters, {left:false, right:true});
advance(420);
pose(1,0,1,0);
assert.deepEqual(meters, {left:true, right:true});
scene.show(true, both, both);
advance(1500);
pose(1,0,0,0);
scene.show(false, {});
advance(1050);
pose(0,0,0,0);
assert.equal(closing, false);
// The Air8 is returning when a different pair replaces it.
scene.show(true, both);
advance(1900);
scene.show(false, {});
advance(600);
scene.resetPose();
assert.equal(closing, false);
pose(0,0,0,0);
scene.show(true, both);
advance(620);
assert.deepEqual(meters, {left:true, right:false});
advance(520);
assert.deepEqual(meters, {left:true, right:true});
advance(1500);
pose(1,1,1,1);
scene.resetPose();
reduced = true;
scene.show(true, both);
assert.deepEqual(meters, {left:true, right:true});
pose(1,1,1,1);
scene.show(false, {});
pose(0,0,0,0);
assert.equal(closing, false);
advance(1);
assert.equal(queue.size, 0);
console.log("Left then right battery cues, opening, return to case, lid timing, partial reports, interrupted opening, reconnect and reduced motion passed");

// Hovering before a drag must be harmless. Only the captured finger changes yaw.
const handlers = {};
const preview = BudsApp.makeBuds({classList:{add(){}}, dataset:{}, clientWidth:300,
  setPointerCapture(){}, addEventListener(type, fn){ handlers[type] = fn; }},
  {scale:5, caseScale:3, keepCase:true, rest:{x:13, z:1, yaw:-30, pitch:6, lean:-6, size:1}});
handlers.pointermove({pointerId:1,clientX:20});
handlers.pointerdown({pointerId:1,clientX:20});
handlers.pointermove({pointerId:2,clientX:240});
assert.equal(targets["buds1-all-turn"],0);
handlers.pointermove({pointerId:1,clientX:320});
assert.equal(targets["buds1-all-turn"],360);
handlers.pointermove({pointerId:1,clientX:245});
handlers.pointerup({pointerId:1});
assert.equal(targets["buds1-all-turn"],270);
preview.faceFront();
assert.equal(targets["buds1-all-turn"],360);
console.log("Case hover, pointer isolation, full turn and reset passed");
