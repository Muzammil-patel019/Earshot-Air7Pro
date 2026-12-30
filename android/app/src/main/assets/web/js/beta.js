(() => {
  const app=window.BudsApp;
  const {$,api,state}=app;
  for (const option of $("ambient-choice").options) $("mix-layer").add(option.cloneNode(true));
  function mix() {
    $("mix-level").hidden = $("mix-layer").value==="0";
    $("mix-value").textContent=$("mix-slider").value+"%";
    if (state.ambientScene) api()?.ambient_mix(+$("mix-layer").value,+$("mix-slider").value);
  }
  $("mix-layer").onchange=mix;
  $("mix-slider").oninput=mix;
  for (const [id,action] of [["save-all","save_all"],["read-all","read_all"]]) {
    $(id).onclick=async()=>{ if (!await api()?.[action]()) app.showToast("Cannot open the file picker."); };
  }

  const languages={en:"English",hi:"Hindi",gu:"Gujarati",mr:"Marathi",bn:"Bengali",ta:"Tamil",te:"Telugu",
    kn:"Kannada",ur:"Urdu",ar:"Arabic",zh:"Chinese",fr:"French",de:"German",it:"Italian",ja:"Japanese",
    ko:"Korean",pt:"Portuguese",ru:"Russian",es:"Spanish",tr:"Turkish",id:"Indonesian",vi:"Vietnamese"};
  const from=$("lang-from"), to=$("lang-to");
  for (const [code,title] of Object.entries(languages)) {
    from.add(new Option(title,code)); to.add(new Option(title,code));
  }
  to.value="hi";
  $("lang-swap").onclick=()=>{ const temp=to.value;to.value=from.value;from.value=temp; };
  function busy(flag) {
    for (const id of ["lang-from","lang-to","lang-swap","lang-get","lang-run","translate-text"])
      $(id).disabled=flag;
  }
  window.receiveTranslation=text=>{
    $("lang-result").textContent=text;
    busy(false);
  };
  async function translate(download) {
    const phrase=$("translate-text").value.trim();
    if (from.value===to.value) return app.showToast("Choose two different languages.");
    if (!download && !phrase) return app.showToast("Enter a phrase first.");
    busy(true);
    $("lang-result").textContent=download?"Preparing languages over Wi-Fi…":"Translating on this phone…";
    if (!await api()?.offline_translation(from.value,to.value,download?"":phrase,download))
      window.receiveTranslation("Language pair unavailable. Try another pair.");
  }
  $("lang-get").onclick=()=>translate(true);
  $("lang-run").onclick=()=>translate(false);

  const presets={Music:[2,2,1,0,-1,0,1,1,2,1],Gaming:[-3,-2,-1,0,0,1,3,2,1,0],
    Movies:[3,2,1,-1,-1,1,2,2,0,0],Podcast:[-4,-3,-1,0,1,2,2,1,-1,-2],Flat:Array(10).fill(0)};
  const slot=()=>+$("daily-slot").value;
  const clock=n=>String(Math.floor(n/60)).padStart(2,"0")+":"+String(n%60).padStart(2,"0");
  function fillRule() {
    const rule=state.dailyProfiles?.[slot()];
    $("daily-name").value=rule?.name||"";
    $("daily-start").value=clock(rule?.start??540);
    $("daily-end").value=clock(rule?.end??1020);
    $("daily-anc").value=rule?.noise||"";
    $("daily-eq").querySelector('[value="keep"]').disabled=!rule;
    $("daily-eq").value=rule?"keep":"custom";
    $("daily-delete").disabled=!rule;
  }
  $("daily-slot").onchange=fillRule;
  async function saveRule(remove) {
    const name=$("daily-name").value.trim(), choice=$("daily-eq").value;
    const start=$("daily-start").valueAsNumber/60000, end=$("daily-end").valueAsNumber/60000;
    if (!remove && (!name || !Number.isInteger(start) || !Number.isInteger(end) || start===end))
      return app.showToast("Choose a name and two different times.");
    const trim=choice==="keep"?state.dailyProfiles?.[slot()]?.trim:presets[choice]||state.phoneTrim||presets.Flat;
    const value={name,start,end,trim,noise:$("daily-anc").value};
    const ok=await api()?.daily(state.profileSession,slot(),remove?"":JSON.stringify(value));
    app.showToast(ok?(remove?"Profile removed":"Profile saved"):"Check your device and schedule.");
  }
  $("daily-save").onclick=()=>saveRule(false);
  $("daily-delete").onclick=()=>saveRule(true);
  let signature="", readings="", retryUntil=0;
  function retryNote() {
    if (!state.controlRecovery || state.controlsPaused || !retryUntil) return;
    const left=Math.ceil((retryUntil-Date.now())/1000);
    $("control-note").textContent=left>0?"Audio stays connected. Retrying in "+left+"s.":"Audio stays connected. Checking controls…";
  }
  setInterval(()=>{if (!document.hidden && state.page==="devices") retryNote();},1000);
  let lastRetry;
  app.renderBeta=()=>{
    const next=JSON.stringify([state.profileSession,state.dailyProfiles]);
    if (signature!==next) { signature=next; fillRule(); }
    $("daily-active").textContent=state.activeDaily?[state.activeDaily,state.dailyNoise].filter(Boolean).join(" · "):"No profile active";
    if (lastRetry!==state.retrySeconds) {
      lastRetry=state.retrySeconds;
      retryUntil=lastRetry?Date.now()+1000*lastRetry:0;
    }
    retryNote();
    const key=JSON.stringify([state.vendor,state.dischargeRate,state.chargeMinutes,state.runtimeTrend,state.battery]);
    if (key===readings) return;
    readings=key;
    const rows=[];
    for (const [i,side] of ["left","right","case"].entries()) {
      if (state.battery?.[side]==null) continue;
      const eta=state.chargeMinutes?.[i], rate=state.dischargeRate?.[i], trend=state.runtimeTrend?.[i];
      let note="";
      if (state.battery["charging_"+side]) note=eta==null?"Learning charge rate":eta===0?"Full":"About "+eta+" min to full";
      else if (i<2) note=rate?rate.toFixed(1)+"% per hour":"Learning drain rate";
      if (trend!=null) note+=" · Runtime "+(trend>0?"+":"")+trend+"%";
      if (!note) continue;
      const row=document.createElement("div");
      row.className="beta-line";
      const title=document.createElement("strong"), info=document.createElement("span");
      title.textContent=["Left","Right","Case"][i];
      info.textContent=note;
      row.append(title,info);
      rows.push(row);
    }
    $("beta-readings").replaceChildren(...rows);
    $("beta-battery").hidden=!state.vendor || !rows.length;
  };
})();
