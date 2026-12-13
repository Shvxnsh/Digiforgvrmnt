const MB = 1024 * 1024;
export const kinds = ["Aadhaar Card", "PAN Card", "Driving Licence", "Passport", "Voter ID", "Vehicle Registration", "Marksheet", "Other"];
const encoder = new TextEncoder();
const decoder = new TextDecoder("utf-8", {fatal: true});
const magic = "LOCKER1\n";
const maxBackup = 62 * MB;

export function cleanNumber(kind, input) {
  const value = input.trim().toUpperCase();
  if (!value || !kinds.slice(0, 3).includes(kind)) return "";
  const ok = kind === kinds[0] ? /^\d{4}$/.test(value)
    : kind === kinds[1] ? /^(?:[A-Z]{5}\d{4}[A-Z]|[A-Z\d]{4})$/.test(value)
    : /^\d{4}$/.test(value) || (/^[A-Z\d]+(?:[ -][A-Z\d]+)*$/.test(value) &&
        value.length <= 24 && value.replace(/[ -]/g, "").length >= 5 &&
        value.replace(/[ -]/g, "").length <= 20);
  if (!ok) throw new Error(kind === kinds[0] ? "Enter the last four Aadhaar digits."
    : kind === kinds[1] ? "Enter a full PAN or its last four characters."
    : "Enter a Driving Licence number using letters, digits, spaces or hyphens.");
  return value;
}

export function displayNumber(doc) {
  if (!doc.number || doc.number.length !== 4) return doc.number;
  return ({[kinds[0]]:"xxxxxxxx",[kinds[1]]:"xxxxxx",[kinds[2]]:"xxxxxxxxxxx"}[doc.type] || "") + doc.number;
}

export async function checkPages(files, imagesOnly = false) {
  if (!files.length || files.length > 12) throw new Error("Choose one PDF or up to 12 JPEG or PNG photos.");
  if (files.reduce((sum, file) => sum + file.size, 0) > 30 * MB) throw new Error("Choose up to 30 MB per document.");
  const result = [];
  for (const file of files) {
    const b = new Uint8Array(await file.slice(0, 8).arrayBuffer());
    let type;
    if (!imagesOnly && files.length === 1 && [37,80,68,70,45].every((n,i) => b[i] === n)) type = "application/pdf";
    else if ([255,216,255].every((n,i) => b[i] === n)) type = "image/jpeg";
    else if ([137,80,78,71,13,10,26,10].every((n,i) => b[i] === n)) type = "image/png";
    else throw new Error(imagesOnly ? "Choose a JPEG or PNG photo." : "Choose one PDF or JPEG and PNG photos.");
    result.push(file.slice(0, file.size, type));
  }
  return result;
}

export function openVault() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open("personal-locker-web-v1", 1);
    request.onupgradeneeded = () => {
      request.result.createObjectStore("documents", {keyPath: "id"});
      request.result.createObjectStore("settings");
    };
    request.onerror = () => reject(request.error);
    request.onsuccess = () => resolve(request.result);
  });
}

export function transact(db, store, mode, operation) {
  return new Promise((resolve, reject) => {
    const tx = db.transaction(store, mode);
    let result;
    try { result = operation(tx.objectStore(store)); }
    catch (error) { tx.abort(); reject(error); return; }
    tx.oncomplete = () => resolve(result?.result);
    tx.onabort = () => reject(tx.error || new Error("The save was interrupted."));
  });
}

async function signingKey(raw, uses) {
  if (raw.length !== 32) throw new Error("Enter the recovery key saved with this backup.");
  return crypto.subtle.importKey("raw", raw, "AES-GCM", false, uses);
}

export async function exportBackup(docs) {
  if (!docs.length) throw new Error("Add at least one document before exporting.");
  const meta = docs.map(({pages, ...record}) => ({...record, lengths: pages.map(page => page.size)}));
  const blobs = docs.flatMap(doc => doc.pages);
  if (blobs.reduce((sum,b) => sum + b.size, 0) > 60 * MB) throw new Error("Backups support up to 60 MB of documents.");
  const json = encoder.encode(JSON.stringify(meta));
  const length = new Uint8Array(4);
  new DataView(length.buffer).setUint32(0, json.length);
  const plain = await new Blob([magic, length, json, ...blobs]).arrayBuffer();
  const raw = crypto.getRandomValues(new Uint8Array(32));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const cipher = await crypto.subtle.encrypt({name:"AES-GCM", iv}, await signingKey(raw, ["encrypt"]), plain);
  return {
    file: new Blob([iv, cipher], {type:"application/octet-stream"}),
    key: btoa(String.fromCharCode(...raw))
  };
}

export async function importBackup(file, recovery) {
  if (!file || file.size > maxBackup || file.size < 29) throw new Error("Choose a supported backup under 62 MB.");
  let plain;
  try {
    const raw = Uint8Array.from(atob(recovery.trim()), c => c.charCodeAt(0));
    const input = await file.arrayBuffer();
    plain = new Uint8Array(await crypto.subtle.decrypt(
      {name:"AES-GCM", iv:input.slice(0,12)}, await signingKey(raw, ["decrypt"]), input.slice(12)
    ));
  } catch { throw new Error("Couldn’t unlock the backup. Check the recovery key and file."); }
  const starts = key => Array.from(encoder.encode(key)).every((byte,i) => plain[i] === byte);
  let entries;
  if (starts(magic)) {
    const start = magic.length + 4;
    const length = new DataView(plain.buffer).getUint32(magic.length);
    if (length > MB || length + start > plain.length) throw new Error("Invalid web backup.");
    const metadata = JSON.parse(decoder.decode(plain.subarray(start,start+length)));
    if (!Array.isArray(metadata)) throw new Error("Invalid web backup.");
    let cursor = start + length;
    entries = metadata.map(({lengths,...document}) => {
      if (!Array.isArray(lengths) || lengths.length > 12) throw new Error("Invalid document pages.");
      return {document, pages:lengths.map(size => {
        if (!Number.isSafeInteger(size) || size <= 0 || cursor + size > plain.length) throw new Error("Invalid document page.");
        const data = plain.subarray(cursor,cursor+size);
        cursor += size;
        return data;
      })};
    });
    if (cursor !== plain.length) throw new Error("Unexpected backup data.");
  } else if (starts("bplist00")) entries = readPlist(plain);
  else throw new Error("This backup format isn’t supported.");
  if (!Array.isArray(entries) || entries.length > 1500) throw new Error("Invalid document list.");
  const docs = [];
  for (const {document:record,pages} of entries) {
    if (!record || !kinds.includes(record.type) || typeof record.name !== "string" ||
        !/^[0-9a-f-]{36}$/i.test(record.id) || !Array.isArray(pages) ||
        !pages.every(page => page instanceof Uint8Array)) throw new Error("Invalid backup record.");
    const number = cleanNumber(record.type, record.number ?? record.fullNumber ?? record.lastFour ?? "");
    const verifiedPages = await checkPages(pages.map(page => new Blob([page])));
    docs.push({id: record.id.toLowerCase(), type:record.type, name: record.name.trim().slice(0,120) || record.type,
      number, pages:verifiedPages, added:Number.isFinite(record.added) ? record.added : Date.now()});
  }
  return docs;
}

// Decode only the binary plist types used by the Swift document backups.
function readPlist(bytes) {
  const bad = () => { throw new Error("Invalid iOS backup structure."); };
  const trailer = bytes.length - 32;
  if (trailer < 8) bad();
  const uint = (pos, size, limit = bytes.length) => {
    if (size < 1 || size > 8 || pos < 0 || pos + size > limit) bad();
    let n = 0;
    for (let i = 0; i < size; i++) n = n * 256 + bytes[pos + i];
    if (!Number.isSafeInteger(n)) bad();
    return n;
  };
  const offSize = uint(trailer+6,1);
  const refSize = uint(trailer+7,1);
  const count = uint(trailer+8,8);
  const top = uint(trailer+16,8);
  const table = uint(trailer+24,8);
  if (count > 50000 || top >= count || table < 8 || table + count*offSize > trailer) bad();
  const values = new Map();
  const pending = new Set();
  let remainingRefs = 100000;
  function read(id, depth) {
    if (id >= count || depth > 20 || pending.has(id) || --remainingRefs < 0) bad();
    if (values.has(id)) return values.get(id);
    const offset = uint(table + id * offSize, offSize, trailer);
    if (offset < 8 || offset >= table) bad();
    let pos = offset + 1;
    const tag = bytes[offset] >> 4;
    let length = bytes[offset] & 15;
    let value;
    if (tag === 1) value = uint(pos,2 ** length,table);
    else if (tag === 0 && length === 0) value = null;
    else {
      if (length === 15) {
        const marker = uint(pos++,1,table);
        if (marker >> 4 !== 1) bad();
        const width = 2 ** (marker & 15);
        length = uint(pos,width,table);
        pos += width;
      }
      if ([4,5,6,7].includes(tag)) {
        const lengthBytes = tag === 6 ? length * 2 : length;
        if (pos + lengthBytes > table || (tag !== 4 && lengthBytes > MB)) bad();
        const data = bytes.subarray(pos,pos+lengthBytes);
        value = tag === 4 ? data : tag === 6 ? new TextDecoder("utf-16be").decode(data) : decoder.decode(data);
      } else if (tag === 10 || tag === 13) {
        const slots = tag === 13 ? length * 2 : length;
        if (slots > 30000 || pos + slots*refSize > table) bad();
        pending.add(id);
        const at = i => read(uint(pos+i*refSize,refSize,table),depth+1);
        if (tag === 10) value = Array.from({length}, (_,i) => at(i));
        else {
          value = Object.create(null);
          for (let i = 0; i < length; i++) {
            const key = at(i);
            if (typeof key !== "string" || Object.hasOwn(value,key)) bad();
            value[key] = at(length+i);
          }
        }
        pending.delete(id);
      } else bad();
    }
    values.set(id,value);
    return value;
  }
  return read(top,0);
}

