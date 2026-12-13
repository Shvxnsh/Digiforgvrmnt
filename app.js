import {kinds, openVault, transact, cleanNumber, displayNumber, checkPages, importBackup, exportBackup} from "./vault.js";

const $ = selector => document.querySelector(selector);
function el(name, props = {}, ...children) {
  const item = document.createElement(name);
  for (const [key,value] of Object.entries(props)) {
    if (key === "class") item.className = value;
    else if (key.startsWith("on")) item.addEventListener(key.slice(2),value);
    else if (value === true) item.setAttribute(key,"");
    else if (value !== false && value != null) item.setAttribute(key,value);
  }
  item.append(...children.filter(child => child != null && child !== false));
  return item;
}
const action = (label, fn, type = "secondary") => el("button",{type:"button",class:type,onclick:fn},label);
const label = (title, input) => el("label",{},title,input);
const stack = (...children) => el("div",{class:"stack"},...children);
const panel = (...children) => el("section",{class:"panel"},...children);
const muted = message => el("p",{class:"muted"},message);
const dialog = $("#dialog");
const content = $("#dialog-content");
const screen = $("#screen");
let db, docs = [], profile = {}, active = "home", statusTimer;
let dialogURLs = [], photoURL;
let modalReturn;
let dialogBusy = false;
const initials = () => (profile.name || "D").trim().charAt(0).toUpperCase();
let previousTab = "home";
const issuerArt = {"Aadhaar Card":"issuer_aadhaar","PAN Card":"issuer_income_tax","Driving Licence":"issuer_maharashtra_transport"};
const issuerName = {"Aadhaar Card":"Unique Identification Authority of India (UIDAI)",
  "PAN Card":"Income Tax Department","Driving Licence":"Motor Vehicle Department, Maharashtra"};
const art = (name, alt = "") => el("img",{src:"assets/"+name+".png",alt,decoding:"async"});
const unavailable = () => modal("Service unavailable",action("OK",() => dialog.close(),"primary"));
const initialsFor = kind => ["ID","PAN","DL","PP","VOTE","RC","EDU","DOC"][kinds.indexOf(kind)] || "DOC";

function notify(message) {
  const status = $("#status");
  status.textContent = message;
  status.hidden = false;
  clearTimeout(statusTimer);
  statusTimer = setTimeout(() => { status.hidden = true; }, 5400);
}
function clearDialogURLs() {
  dialogURLs.forEach(url => URL.revokeObjectURL(url));
  dialogURLs = [];
}
function modal(title, ...children) {
  if (!dialog.open) modalReturn = document.activeElement;
  $("#dialog-title").textContent = title;
  clearDialogURLs();
  content.replaceChildren(stack(...children));
  if (!dialog.open) dialog.showModal();
}
function modalURL(blob) {
  const url = URL.createObjectURL(blob);
  dialogURLs.push(url);
  return url;
}
function fail(error) {
  const message = error?.name === "QuotaExceededError" ? "Storage is full. Free up space and try again."
    : error?.message || "Couldn’t complete that action.";
  if (dialog.open) {
    let feedback = content.querySelector(".error");
    if (!feedback) {
      feedback = el("p",{class:"error",role:"alert"});
      content.firstElementChild.prepend(feedback);
    }
    feedback.textContent = message;
  } else notify(message);
}
$("#close-dialog").onclick = () => { if (!dialogBusy) dialog.close(); };
dialog.addEventListener("cancel",event => { if (dialogBusy) event.preventDefault(); });
dialog.addEventListener("close",() => {
  if (dialog.open) return;
  clearDialogURLs(); content.replaceChildren();
  if (modalReturn?.isConnected) modalReturn.focus();
});
function formAction(form, work) {
  form.addEventListener("submit",async event => {
    event.preventDefault();
    if (dialogBusy) return;
    const button = form.querySelector("[type=submit]");
    const close = $("#close-dialog");
    dialogBusy = button.disabled = close.disabled = true;
    content.querySelector(".error")?.remove();
    try { await work(); } catch (error) { fail(error); }
    finally { dialogBusy = button.disabled = close.disabled = false; }
  });
}
const submit = text => el("button",{class:"primary",type:"submit"},text);
async function getDocs() {
  docs = (await transact(db,"documents","readonly",s => s.getAll())).sort((a,b) => b.added-a.added);
}
function choose(tab) {
  if (active !== "profile") previousTab = active;
  active = tab; render(); window.scrollTo(0,0); screen.focus({preventScroll:true});
}
function setAvatar() {
  if (photoURL) URL.revokeObjectURL(photoURL);
  photoURL = profile.photo ? URL.createObjectURL(profile.photo) : null;

}
function hero(title, description, extra, trailing) {
  return el("section",{class:"hero"},
    el("div",{class:"hero-line"},el("h1",{},title),trailing),description ? el("p",{},description) : null,extra);
}
function docInfo(doc) {
  const icon = issuerArt[doc.type];
  return el("div",{class:"doc-line"},el("span",{class:"badge"+(icon ? " issuer" : ""),"aria-hidden":"true"},icon ? art(icon) : initialsFor(doc.type)),
    el("span",{class:"card-text"},el("strong",{},doc.name),el("small",{},displayNumber(doc) ||
      (doc.pages[0].type === "application/pdf" ? "PDF" : doc.pages.length + (doc.pages.length === 1 ? " photo" : " photos")))));
}
function avatar(className = "avatar") {
  return el("span",{class:className,"aria-hidden":"true"},photoURL ? el("img",{src:photoURL,alt:""}) : initials());
}
function home() {
  const utilities = [
    ["Authenticator","utility_auth",unavailable],["Drive","utility_drive",() => choose("saved")],
    ["Verifiable Credential","ref_credential",unavailable],["Govt. Employee","india_emblem_dark",unavailable],
    ["Nominee","ref_nominee",unavailable],["My Consent","utility_consent",unavailable],
    ["My Activity","ref_activity",unavailable],["Scan QR","utility_scan",unavailable],
    ["UMANG","utility_umang",unavailable],["ABHA","ref_abha",unavailable]
  ];
  const bannerTrack = el("div",{class:"banner-track",tabindex:"0","aria-label":"Featured links"},
    el("section",{class:"banner tint"},
      el("div",{},el("h2",{},"Your Credentials Wallet"),muted("All your identity cards in one place"),
        action("View All Credentials",() => choose("saved"),"primary")),
      el("span",{class:"credential-art","aria-hidden":"true"},art("brand_mark_white"))),
    el("section",{class:"banner"},
      el("div",{},el("h2",{},"Access UMANG in DigiLocker"),muted("Your one-stop destination for government services."),
        action("Access UMANG",unavailable,"primary orange")),
      art("promo_umang")));
  const dots = el("div",{class:"banner-dots","aria-label":"Choose a banner"},...["Credentials Wallet","UMANG"].map((name,i) =>
    el("button",{type:"button","aria-label":name,onclick:() => bannerTrack.scrollTo({
      left: i * bannerTrack.clientWidth,behavior:matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth"
    })},"●")));
  return [
    hero("Welcome"+(profile.name ? ", "+profile.name : ""),
      "Access your saved documents and credentials in one place.",
      el("div",{class:"hero-line"},el("h2",{},"Issued Documents"),action("See All",() => choose("saved"))),
      el("button",{class:"avatar-button",type:"button","aria-label":"Open profile",onclick:() => choose("profile")},avatar())),
    el("div",{class:"carousel","aria-label":"Recent documents"},...(
      docs.length ? docs.slice(0,8).map(doc => el("button",{type:"button",class:"doc-card",onclick:() => viewDoc(doc)},
        docInfo(doc),el("small",{},issuerName[doc.type] || doc.type),
        issuerArt[doc.type] ? el("span",{class:"watermark","aria-hidden":"true"},art(issuerArt[doc.type])) : null)) :
      [el("button",{type:"button",class:"doc-card empty",onclick:() => editDoc()},el("strong",{},"Add your first document"),
        el("small",{},"Import a PDF or photos."))]
    )),
    stack(bannerTrack,dots,el("h2",{},"DigiLocker Utility"),el("div",{class:"quick-grid"},...utilities.map(([name,icon,fn]) =>
      el("button",{class:"quick",type:"button",onclick:fn},art(icon),name))))
  ];
}
function rows(list, query = "") {
  const key = query.trim().toLowerCase();
  const matched = list.filter(doc => [doc.name,doc.type,doc.number].some(value => value.toLowerCase().includes(key)));
  return matched.length ? matched.map(doc => el("article",{class:"row"},
    el("button",{type:"button",class:"row-main",onclick:() => viewDoc(doc)},docInfo(doc),
      issuerName[doc.type] ? el("span",{class:"row-issuer muted"},issuerName[doc.type]) : null),
    el("button",{type:"button",class:"plain","aria-label":"Options for "+doc.name,onclick:() => options(doc)},"⋮"))) :
    [panel(muted(key ? "No matching documents." : "No saved documents yet."))];
}
function libraryView(searchOnly) {
  const field = el("input",{type:"search",placeholder:"Search for documents","aria-label":"Search saved documents"});
  const result = el("div",{class:"results"});
  const searchFor = text => {
    field.value = text;
    update();
    field.focus();
  };
  const browse = () => el("div",{class:"search-browse"},
    el("div",{class:"search-chips"},...["PAN Verification Record","UAN Card","Aadhaar Card","Driving Licence"].map((name,i) =>
      action(name,() => searchFor(i === 0 ? "PAN" : name)))),
    el("h2",{},"Most Popular Documents"),
    el("div",{class:"photo-cards"},...[
      ["PAN Verification Record","popular_pan","PAN"],["UAN Card","popular_uan","UAN Card"]
    ].map(([name,image,query]) => el("button",{type:"button",onclick:() => searchFor(query)},art(image,name)))),
    el("h2",{},"New Added Documents"),
    el("div",{class:"search-chips"},action("Degree / Diploma Marksheet",() => searchFor("Marksheet")),
      action("Vehicle Registration",() => searchFor("Vehicle Registration"))),
    el("h2",{},"States"),
    el("div",{class:"state-cards"},...[
      ["Andaman","state_andaman"],["Arunachal","state_arunachal"],["Assam","state_assam"],["Bihar","state_bihar"]
    ].map(([name,image]) => el("button",{type:"button",onclick:() => searchFor(name)},art(image),name))));
  function update() {
    if (searchOnly && !field.value.trim()) result.replaceChildren(browse());
    else result.replaceChildren(...rows(docs,field.value));
  }
  field.oninput = update;
  update();
  return [hero(searchOnly ? "Find your documents in DigiLocker" : "Issued Documents",
    searchOnly ? null : "View and manage your saved documents."),
    el("div",{class:"stack find"},field,searchOnly ? null : el("div",{class:"section-head"},
      el("h2",{},"My Documents ("+docs.length+")"),action("Add document",() => editDoc(),"plain")),result)];
}
function exportContact() {
  if (!profile.name) { notify("Add your name under Edit profile first."); return; }
  const escapeVCard = value => String(value || "").replace(/\\/g,"\\\\").replace(/\r?\n/g,"\\n")
    .replace(/[;,]/g,char => "\\"+char);
  const data = ["BEGIN:VCARD","VERSION:3.0","FN:"+escapeVCard(profile.name),
    "N:"+escapeVCard(profile.name)+";;;;",profile.mobile ? "TEL;TYPE=CELL:"+escapeVCard(profile.mobile) : null,
    profile.email ? "EMAIL:"+escapeVCard(profile.email) : null,"END:VCARD",""].filter(line => line !== null).join("\r\n");
  modal("Generate vCard");
  const link = modalURL(new Blob([data],{type:"text/vcard"}));
  content.firstElementChild.append(el("a",{href:link,download:"contact.vcf",class:"primary"},"Save contact card"));
}
function profileView() {
  return [el("section",{class:"profile-hero"},avatar("portrait"),
    el("h1",{},profile.name || "My Profile"),action("Generate vCard",exportContact,"secondary vcard")),
    stack(panel(el("dl",{class:"fields"},...[
      ["DOB",profile.dob],["Gender",profile.gender],["Mobile",profile.mobile],["Email",profile.email]
    ].map(([name,value]) => el("div",{},el("dt",{},name),el("dd",{},value || "—"))))),
    el("h2",{},"Quick Links"),
    el("div",{class:"actions profile-links"},action("My Account",editProfile),
      action("Nominee",unavailable),action("My Activity",unavailable)))];
}
function about() {
  modal("About",el("div",{class:"about"},art("icon-192"),el("h2",{},"DigiLocker Beta"),
    muted("This web app stores document copies you save. It does not issue documents or verify identity."),
    muted("Files stay on this device. Save an encrypted backup before clearing site data or switching devices.")));
}
function settings() {
  modal("Settings",action("Edit profile",editProfile),action("Encrypted backup & restore",backup),action("About",about));
}
function menuView() {
  const row = (icon, title, fn) => el("button",{type:"button",class:"menu-row",onclick:fn},
    el("span",{class:"menu-icon","aria-hidden":"true"},icon),title,el("span",{class:"chevron","aria-hidden":"true"},"›"));
  return [stack(el("button",{type:"button",class:"profile-menu panel",onclick:() => choose("profile")},
    avatar("avatar menu-avatar"),el("strong",{},profile.name || "My Profile"),el("span",{class:"chevron","aria-hidden":"true"},"›")),
    el("div",{class:"menu-group"},row("▣","Drive",() => choose("saved")),row("◉","My Account",() => choose("profile")),
      row("＋","Nominee",unavailable),row("⚙","Settings",settings)),
    el("div",{class:"menu-group"},row("▦","Scan QR",unavailable),row("↗","My Activity",unavailable)),
    el("div",{class:"menu-group"},row("⇄","Encrypted backup & restore",backup),row("ⓘ","About",about)))];
}
function render() {
  document.body.dataset.screen = active;
  $("#wordmark").hidden = active === "menu" || active === "profile";
  $("#profile-back").hidden = $("#profile-title").hidden = active !== "profile";
  for (const button of document.querySelectorAll("[data-tab]")) {
    if (button.dataset.tab === active || (active === "profile" && button.dataset.tab === "menu"))
      button.setAttribute("aria-current","page");
    else button.removeAttribute("aria-current");
  }
  const views = {home, saved:() => libraryView(false), search:() => libraryView(true), profile:profileView, menu:menuView};
  screen.replaceChildren(...views[active]());
}
function options(doc) {
  modal(doc.name, action("Open document",() => viewDoc(doc)),action("Edit details",() => editDoc(doc)),
    action("Remove document",() => confirmRemove(doc),"danger"));
}
function confirmRemove(doc) {
  const form = el("form",{class:"form"},muted("Remove this saved copy from this device?"),submit("Remove document"));
  formAction(form,async () => {
    await transact(db,"documents","readwrite",s => s.delete(doc.id));
    await getDocs();
    dialog.close(); render(); notify("Document removed.");
  });
  modal(doc.name, form);
}
function editDoc(doc) {
  const type = el("select",{name:"type"},...kinds.map(kind => el("option",{value:kind},kind)));
  type.value = doc?.type || kinds[0];
  const name = el("input",{name:"name",maxlength:120,value:doc?.name || "",placeholder:"Optional"});
  const number = el("input",{name:"number",maxlength:24,autocomplete:"off",autocapitalize:"characters",
    spellcheck:"false",value:doc?.number || ""});
  const numberLabel = label("Number",number);
  function setNumber() {
    const kind = type.value;
    numberLabel.hidden = !kinds.slice(0,3).includes(kind);
    numberLabel.firstChild.textContent = ({
      [kinds[0]]:"Last four Aadhaar digits", [kinds[1]]:"PAN number", [kinds[2]]:"Driving Licence number"
    })[kind] || "Number";
    number.inputMode = kind === kinds[0] ? "numeric" : "text";
  }
  type.onchange = () => { number.value = ""; setNumber(); };
  setNumber();
  const files = el("input",{type:"file",name:"files",accept:"application/pdf,image/jpeg,image/png",multiple:true,required:!doc});
  const form = el("form",{class:"form"},label("Document type",type),label("Name",name),numberLabel,
    label(doc ? "Replace file (optional)" : "Choose a PDF or photos",files),
    muted("Up to 30 MB per document. Choose one PDF or up to 12 JPEG or PNG photos."),submit(doc ? "Save changes" : "Save document"));
  formAction(form,async () => {
    const value = cleanNumber(type.value,number.value);
    const pages = files.files.length ? await checkPages([...files.files]) : doc.pages;
    const saved = {id:doc?.id || crypto.randomUUID(),type:type.value,name:name.value.trim() || type.value,
      number:value,pages,added:doc?.added || Date.now()};
    await transact(db,"documents","readwrite",s => s.put(saved));
    await getDocs();
    dialog.close(); render(); notify("Saved on this device.");
  });
  modal(doc ? "Edit details" : "Add document",form);
}
function viewDoc(doc, page = 0) {
  const file = doc.pages[page];
  const pdf = file.type === "application/pdf";
  modal(doc.name);
  const url = modalURL(file);
  const buttons = el("div",{class:"actions"});
  if (doc.pages.length > 1) buttons.append(
    action("Previous",() => viewDoc(doc,page-1)),
    muted((page+1)+" of "+doc.pages.length),
    action("Next",() => viewDoc(doc,page+1)));
  if (doc.pages.length > 1) {
    buttons.firstElementChild.disabled = page === 0;
    buttons.lastElementChild.disabled = page === doc.pages.length-1;
  }
  buttons.append(el("a",{href:url,target:"_blank",rel:"noopener noreferrer",class:"secondary"},pdf ? "Open full PDF" : "Open full photo"));
  if (pdf) buttons.append(el("a",{href:url,download:doc.name+".pdf",class:"plain"},"Save PDF to Files"));
  const element = pdf
    ? el("iframe",{src:url,class:"preview",title:"PDF preview",sandbox:""})
    : el("img",{src:url,class:"preview",alt:"Saved document page "+(page+1)});
  content.firstElementChild.append(muted(doc.type+(displayNumber(doc) ? " · "+displayNumber(doc) : "")),element,buttons);
}
function editProfile() {
  const fields = [["name","Name","text"],["dob","Date of birth","text"],["gender","Gender","text"],
    ["mobile","Mobile","tel"],["email","Email","email"]].map(([key,title,type]) =>
    [key,label(title,el("input",{type,name:key,value:profile[key] || "",maxlength:120}))]);
  const file = el("input",{type:"file",accept:"image/jpeg,image/png"});
  const remove = el("input",{type:"checkbox"});
  const form = el("form",{class:"form"},...fields.map(([,field]) => field),label("Profile photo (JPEG or PNG)",file),
    profile.photo ? label("Remove current photo",remove) : null,submit("Save profile"));
  formAction(form,async () => {
    const next = Object.fromEntries(fields.map(([key,field]) => [key,field.lastElementChild.value.trim()]));
    if (file.files.length) {
      if (file.files[0].size > 8*1024*1024) throw new Error("Choose a photo under 8 MB.");
      [next.photo] = await checkPages([...file.files],true);
    } else if (!remove.checked && profile.photo) next.photo = profile.photo;
    await transact(db,"settings","readwrite",s => s.put(next,"profile"));
    profile = next; setAvatar(); dialog.close(); choose("profile");
  });
  modal("Edit profile",form);
}
function backup() {
  const recovery = el("input",{type:"password",name:"key",required:true,autocomplete:"off",spellcheck:"false"});
  const file = el("input",{type:"file",name:"backup",required:true});
  const form = el("form",{class:"form"},label("Backup file",file),label("Recovery key",recovery),submit("Restore documents"));
  formAction(form,async () => {
    const incoming = await importBackup(file.files[0],recovery.value);
    let added = 0;
    await transact(db,"documents","readwrite",s => {
      const lookup = s.getAllKeys();
      lookup.onsuccess = () => {
        const known = new Set(lookup.result);
        for (const doc of incoming) {
          if (known.has(doc.id)) continue;
          s.add(doc); known.add(doc.id); added++;
        }
      };
    });
    await getDocs();
    dialog.close(); render(); notify("Restored "+added+(added === 1 ? " document." : " documents."));
  });
  const create = action("Create encrypted backup",async () => {
    if (dialogBusy) return;
    dialogBusy = create.disabled = $("#close-dialog").disabled = true;
    try {
      const data = await exportBackup(docs);
      modal("Save your backup");
      const url = modalURL(data.file);
      content.firstElementChild.append(muted("Save this recovery key separately. It’s required to restore the backup."),
        el("code",{class:"key"},data.key),
        el("a",{href:url,download:"DigiLocker-"+new Date().toISOString().slice(0,10)+".locker",class:"primary"},"Save backup to Files"));
    } catch (error) { fail(error); }
    finally { dialogBusy = create.disabled = $("#close-dialog").disabled = false; }
  },"secondary");
  modal("Encrypted backup",muted("Backups contain documents and their numbers. Set up your profile and photo separately. Restore skips existing documents."),
    create,el("h3",{},"Restore from iPhone or web backup"),form);
}
try {
  db = await openVault();
  await getDocs();
  profile = await transact(db,"settings","readonly",s => s.get("profile")) || {};
  setAvatar(); render();
  for (const button of document.querySelectorAll("[data-tab]")) button.onclick = () => choose(button.dataset.tab);
  $("#profile-back").onclick = () => choose(previousTab);
  $("#umang").onclick = unavailable;
  if ("serviceWorker" in navigator) navigator.serviceWorker.register("./sw.js").catch(() => {
    notify("Offline setup did not finish. Reopen the app while online.");
  });
} catch (error) {
  screen.replaceChildren(stack(panel(el("h1",{},"Storage unavailable"),muted("Open DigiLocker in Safari with website storage enabled."))));
  fail(error);
}

