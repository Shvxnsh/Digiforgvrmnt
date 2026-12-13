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
const initials = () => (profile.name || "P").trim().charAt(0).toUpperCase();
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
  active = tab; render(); window.scrollTo(0,0); screen.focus({preventScroll:true});
}
function setAvatar() {
  if (photoURL) URL.revokeObjectURL(photoURL);
  photoURL = profile.photo ? URL.createObjectURL(profile.photo) : null;
  $("#profile-shortcut").replaceChildren(photoURL ? el("img",{src:photoURL,alt:""}) : initials());
}
function hero(title, description, extra) {
  return el("section",{class:"hero"},el("h1",{},title),mutedWhite(description),extra);
}
const mutedWhite = text => el("p",{},text);
function docInfo(doc) {
  return el("div",{class:"doc-line"},el("span",{class:"badge","aria-hidden":"true"},initialsFor(doc.type)),
    el("span",{class:"card-text"},el("strong",{},doc.name),el("small",{},displayNumber(doc) ||
      (doc.pages[0].type === "application/pdf" ? "PDF" : doc.pages.length + (doc.pages.length === 1 ? " photo" : " photos")))));
}
function home() {
  return [
    hero("Welcome"+(profile.name ? ", "+profile.name : ""),
      "Keep your identity and other documents together on this device.",
      el("div",{class:"hero-line"},el("h2",{},"Saved documents"),action("See all",() => choose("saved")))),
    el("div",{class:"carousel","aria-label":"Recent documents"},...(
      docs.length ? docs.slice(0,8).map(doc => el("button",{type:"button",class:"doc-card",onclick:() => viewDoc(doc)},
        docInfo(doc),el("small",{},doc.type))) :
      [el("button",{type:"button",class:"doc-card empty",onclick:() => editDoc()},el("strong",{},"Add your first document"),
        el("small",{},"Import a PDF or photos."))]
    )),
    stack(el("section",{class:"panel tint"},el("h2",{},"Your document wallet"),muted("Open your saved files, even offline after setup."),
      el("div",{class:"actions"},action("View documents",() => choose("saved"),"primary"))),
    el("h2",{},"Quick links"),el("div",{class:"quick-grid"},...[
      ["▧","Add document",() => editDoc()],["◉","My profile",() => choose("profile")],["⇄","Backup & restore",backup]
    ].map(([icon,title,fn]) => el("button",{class:"quick",type:"button",onclick:fn},el("span",{"aria-hidden":"true"},icon),title))))
  ];
}
function rows(list, query = "") {
  const key = query.trim().toLowerCase();
  const matched = list.filter(doc => [doc.name,doc.type,doc.number].some(value => value.toLowerCase().includes(key)));
  return matched.length ? matched.map(doc => el("article",{class:"row"},
    el("button",{type:"button",class:"row-main",onclick:() => viewDoc(doc)},docInfo(doc)),
    el("button",{type:"button",class:"plain","aria-label":"Options for "+doc.name,onclick:() => options(doc)},"⋮"))) :
    [panel(muted(key ? "No matching documents." : "No saved documents yet."))];
}
function libraryView(searchOnly) {
  const field = el("input",{type:"search",placeholder:"Search saved documents","aria-label":"Search saved documents"});
  const result = el("div",{class:"results"},...rows(docs));
  field.oninput = () => result.replaceChildren(...rows(docs,field.value));
  return [hero(searchOnly ? "Find your documents" : "Saved documents",
    searchOnly ? "Search by name, document type, or saved number." : "Manage the PDFs and photos you’ve added."),
    el("div",{class:"stack find"},field,el("div",{class:"section-head"},
      el("h2",{},searchOnly ? "Search results" : "My documents ("+docs.length+")"),
      searchOnly ? null : action("Add document",() => editDoc(),"primary")),result)];
}
function profileView() {
  return [el("section",{class:"profile-hero"},
    el("div",{class:"portrait"},photoURL ? el("img",{src:photoURL,alt:""}) : initials()),
    el("h1",{},profile.name || "My profile")),
    stack(panel(el("dl",{class:"fields"},...[
      ["Date of birth",profile.dob],["Gender",profile.gender],["Mobile",profile.mobile],["Email",profile.email]
    ].map(([name,value]) => el("div",{},el("dt",{},name),el("dd",{},value || "—"))))),
    el("div",{class:"actions"},action("Edit profile",editProfile,"primary")))];
}
function render() {
  for (const button of document.querySelectorAll("[data-tab]")) {
    if (button.dataset.tab === active || (active === "profile" && button.dataset.tab === "menu"))
      button.setAttribute("aria-current","page");
    else button.removeAttribute("aria-current");
  }
  const views = {
    home, saved: () => libraryView(false), search: () => libraryView(true), profile:profileView,
    menu: () => [stack(el("h1",{},"Menu"),panel(action("My profile",() => choose("profile")),
      action("Edit profile",editProfile),action("Encrypted backup & restore",backup),
      action("About",() => modal("About",muted("Personal Locker is an independent document wallet for files you save. It does not issue or verify official IDs."),
        muted("Files are stored by this app on your device. Save encrypted backups separately before clearing site data or switching apps."),
        muted("Open the site in Safari, then use Share → Add to Home Screen and enable Open as Web App.")))))]
  };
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
        el("a",{href:url,download:"Personal-Locker-"+new Date().toISOString().slice(0,10)+".locker",class:"primary"},"Save backup to Files"));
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
  $("#profile-shortcut").onclick = () => choose("profile");
  if ("serviceWorker" in navigator) navigator.serviceWorker.register("./sw.js").catch(() => {
    notify("Offline setup did not finish. Reopen the app while online.");
  });
} catch (error) {
  screen.replaceChildren(stack(panel(el("h1",{},"Storage unavailable"),muted("Open Personal Locker in Safari with website storage enabled."))));
  fail(error);
}

