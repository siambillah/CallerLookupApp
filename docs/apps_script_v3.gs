// CallerLookupApp v3.0 — Google Apps Script Backend (Dual API Key: Read/Write & Read-Only)
// Sheet1 Columns: Phone | Name | Note | Tag | UpdatedAt

const SHEET_NAME = "Sheet1";
const READ_WRITE_API_KEY = "REPLACE_WITH_STRONG_ADMIN_KEY";
const READ_ONLY_API_KEY  = "REPLACE_WITH_TEAM_READONLY_KEY";

function normalizePhone(raw) {
  const digits = String(raw || "").replace(/[^0-9]/g, "");
  return digits.length > 10 ? digits.slice(-10) : digits;
}

function getKeyRole(key) {
  const k = String(key || "").trim();
  if (k && k === READ_WRITE_API_KEY) return "READ_WRITE";
  if (k && k === READ_ONLY_API_KEY) return "READ_ONLY";
  return null;
}

function jsonOut(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function doGet(e) {
  const role = getKeyRole(e.parameter.key);
  if (!role) {
    return jsonOut({ status: "error", error: "Unauthorized API key" });
  }

  const sheet = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET_NAME);
  const rows = sheet.getDataRange().getValues();

  // Full offline sync
  if (e.parameter.action === "sync") {
    const contacts = [];
    for (let i = 1; i < rows.length; i++) {
      const phone = String(rows[i][0] || "").trim();
      const name  = String(rows[i][1] || "").trim();
      if (phone && name) {
        contacts.push({
          phone: phone,
          name: name,
          note: String(rows[i][2] || "").trim(),
          tag:  String(rows[i][3] || "").trim()
        });
      }
    }
    return jsonOut({ status: "ok", role: role, count: contacts.length, contacts: contacts });
  }

  // Single number lookup
  const target = normalizePhone(e.parameter.phone);
  if (!target) {
    return jsonOut({ status: "error", error: "Missing phone parameter" });
  }

  for (let i = 1; i < rows.length; i++) {
    if (normalizePhone(rows[i][0]) === target) {
      return jsonOut({
        status: "ok",
        found: true,
        phone: String(rows[i][0] || "").trim(),
        name:  String(rows[i][1] || "").trim(),
        note:  String(rows[i][2] || "").trim(),
        tag:   String(rows[i][3] || "").trim()
      });
    }
  }

  return jsonOut({ status: "ok", found: false, name: "Unknown Number" });
}

function doPost(e) {
  let payload;
  try {
    payload = JSON.parse(e.postData.contents);
  } catch (err) {
    return jsonOut({ status: "error", error: "Invalid JSON payload" });
  }

  const role = getKeyRole(payload.key);
  if (!role) {
    return jsonOut({ status: "error", error: "Unauthorized API key" });
  }
  if (role !== "READ_WRITE") {
    return jsonOut({ status: "error", error: "Read-only API key cannot modify contacts" });
  }

  const phone = String(payload.phone || "").trim();
  const norm  = normalizePhone(phone);
  const action = String(payload.action || "").trim().toLowerCase();

  const sheet = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET_NAME);
  const rows = sheet.getDataRange().getValues();

  // কন্টাক্ট ডিলিট সাপোর্ট
  if (action === "delete") {
    if (!norm) {
      return jsonOut({ status: "error", error: "Phone is required for delete" });
    }
    for (let i = rows.length - 1; i >= 1; i--) {
      if (normalizePhone(rows[i][0]) === norm) {
        sheet.deleteRow(i + 1);
        return jsonOut({ status: "ok", action: "deleted" });
      }
    }
    return jsonOut({ status: "error", error: "Number not found" });
  }

  const name  = String(payload.name || "").trim();
  const note  = String(payload.note || "").trim();
  const tag   = String(payload.tag || "").trim();

  if (!norm || !name) {
    return jsonOut({ status: "error", error: "Phone and Name are required" });
  }

  const now = new Date().toISOString();

  for (let i = 1; i < rows.length; i++) {
    if (normalizePhone(rows[i][0]) === norm) {
      sheet.getRange(i + 1, 1, 1, 5).setValues([[phone, name, note, tag, now]]);
      return jsonOut({ status: "ok", action: "updated" });
    }
  }

  sheet.appendRow([phone, name, note, tag, now]);
  return jsonOut({ status: "ok", action: "created" });
}
