// Test the actual popup timer even when slow GPU tests use an extended timeout.
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const assert = require("node:assert/strict");
const elements = {}, listeners = {}, timers = new Map();
const $ = id => elements[id] ??= {hidden:true};
const state = {connected:true, vendor:true, standard:false, airControls:true,
  hasAnc:true, outputId:4, profileSession:1, welcomed:true, battery:{left:82,right:46},
  outputName:"realme Buds Air 7", gestures:{}, page:"home"};
const app = {state, $, isAir:()=>true, COLORS:{}, colorOf:()=>"green"};
vm.runInNewContext(fs.readFileSync(path.join(__dirname,"../app/src/main/assets/web/js/profile.js"),"utf8"), {
  window:{BudsApp:app}, document:{addEventListener(name, fn){listeners[name]=fn}},
  setTimeout(fn,ms){timers.set(fn,ms);return fn}, clearTimeout(fn){timers.delete(fn)}
});
const render = patch => { Object.assign(state,patch); app.renderProfile(); };
const popup = $("connection-card");
render({});
assert.equal(popup.hidden,false);
assert.equal($("connection-levels").textContent,"L 82% · R 46%");
const [close, duration] = [...timers][0];
assert.equal(duration,3800);
render({outputId:18,battery:{left:80,right:45,case:30}});
assert.equal($("connection-levels").textContent,"L 80% · R 45% · Case 30%");
assert.equal(timers.size,1);
assert(timers.has(close));
close();
render({});
assert.equal(popup.hidden,true);
app.checkingProfile = true;
render({standard:true,vendor:false});
app.checkingProfile = false;
render({standard:false,vendor:true});
assert.equal(popup.hidden,true);
render({profileSession:2,outputName:"realme Buds Air 8"});
assert.equal(popup.hidden,false);
listeners["buds:page"]();
assert.equal(popup.hidden,true);
render({profileSession:3,connectionCard:false});
assert.equal(popup.hidden,true);
render({connected:false});
render({connected:true,connectionCard:true});
assert.equal(popup.hidden,false);
console.log("Popup duration, live levels, duplicate events, session changes and opt-out passed");
