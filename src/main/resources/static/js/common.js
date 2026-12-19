// Shared helpers used by every page.

/** Indian money format: 123456 -> ₹1,23,456 */
function money(value) {
    const n = Number(value || 0);
    return "₹" + n.toLocaleString("en-IN", { maximumFractionDigits: 2 });
}

/** Small popup notification (toast) — green for success, red for error. */
function toast(text, type) {
    let box = document.getElementById("toastBox");
    if (!box) {
        box = document.createElement("div");
        box.id = "toastBox";
        document.body.appendChild(box);
    }
    const el = document.createElement("div");
    el.className = "toast " + (type || "success");
    el.textContent = text;
    box.appendChild(el);
    setTimeout(() => { el.classList.add("hide"); setTimeout(() => el.remove(), 320); }, 3200);
}

const DEMO_MESSAGE = "Demo Mode: Only Owner or Staff can make changes.";

/** Call the Spring Boot API. Throws an Error with the server's message on failure. */
async function api(url, options) {
    const method = ((options && options.method) || "GET").toUpperCase();
    // Demo account is view-only: stop writes here with a clear message
    // (the server blocks them too, this just makes the message instant).
    if (currentMe && currentMe.role === "DEMO" && method !== "GET")
        throw new Error(DEMO_MESSAGE);
    const res = await fetch(url, options);
    if (res.status === 401) { window.location.href = "/"; throw new Error("Please login first"); }
    const data = await res.json().catch(() => ({}));
    if (res.status === 403 && currentMe && currentMe.role === "DEMO")
        throw new Error(DEMO_MESSAGE);
    if (!res.ok) throw new Error(data.error || "Something went wrong");
    return data;
}

function jsonOptions(method, body) {
    return { method, headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) };
}

function loadingHtml(text) {
    return `<div class="loading"><div class="spinner"></div>${text || "Loading..."}</div>`;
}

function emptyHtml(icon, text) {
    return `<div class="empty"><div class="big-icon">${icon}</div><p>${text}</p></div>`;
}

/** Avatar circle: profile photo if set, otherwise the first letter. */
function avatarHtml(name, photoUrl, sizeClass) {
    const initial = escapeHtml((name || "?").trim().charAt(0).toUpperCase() || "?");
    const photo = safeImageUrl(photoUrl);
    const img = photo
        ? `<img src="${escapeHtml(photo)}" alt="" onerror="this.remove()">` : "";
    return `<div class="avatar ${sizeClass || "small-av"}">${initial}${img}</div>`;
}

let currentMe = null;

/**
 * Creator tag (only one ever shows):
 * Maniraj's Owner login -> "brc group 🏗️"; everyone else
 * (Arun, Staff, Demo, login page) -> "aruverse 🌎".
 */
function creatorTagText(email) {
    return String(email || "").trim().toLowerCase() === "maniraj@gmail.com"
        ? "brc group 🏗️"
        : "aruverse 🌎";
}

/**
 * Show/update the single small creator tag in the top corner:
 * inside the top bar (right end, in flow so it never covers the
 * profile/menu), or fixed top-right on the login page.
 * Called again by loadHeader once the top bar exists.
 */
function renderCreatorTag(email) {
    const topbar = document.querySelector(".topbar");
    const isLogin = document.querySelector(".login-wrap .panel");
    if (!topbar && !isLogin) return; // top bar not built yet
    let tag = document.getElementById("creatorTag");
    if (!tag) {
        tag = document.createElement("div");
        tag.id = "creatorTag";
        tag.className = "creator-tag no-print";
    }
    const host = topbar || document.body;
    if (tag.parentElement !== host) host.appendChild(tag);
    tag.textContent = creatorTagText(email);
}

/** Draw the sidebar user box + top-bar user (photo avatar, click = My Profile). */
function renderHeaderUser(me) {
    currentMe = me;
    renderCreatorTag(me && me.email);
    const userBox = document.getElementById("userBox");
    if (userBox) userBox.innerHTML =
        `<div class="user-row profile-click" title="My Profile" onclick="openProfileModal()">${avatarHtml(me.name, me.photoUrl, "")}
         <div><div style="color:#fff;font-weight:700">${escapeHtml(me.name)}</div>
         <div style="color:#e8d5ae;font-size:12.5px">${me.role}</div></div></div>
         <button class="secondary small" onclick="logout()">Logout</button>`;
    const topUser = document.querySelector(".top-user");
    if (topUser) topUser.innerHTML =
        `${avatarHtml(me.name, me.photoUrl)}
           <div><div class="tname">${escapeHtml(me.name)}</div><div class="trole">${me.role}</div></div>`;
}

/** Fill the sidebar user box, mark the current page link active, hide Owner-only links for Staff. */
async function loadHeader() {
    const me = await api("/api/me");
    renderHeaderUser(me);
    // Premium dark glass top bar: search pill, Live pill, user avatar + name.
    const content = document.querySelector(".content");
    if (content && !document.querySelector(".topbar")) {
        const bar = document.createElement("div");
        bar.className = "topbar no-print";
        bar.innerHTML =
            `<div class="search-pill"><span class="s-icon">🔍</span>
               <input id="globalSearch" placeholder="Search products..."><span class="kbd">⌘ F</span></div>
             <span class="live-pill"><span class="dot-live"></span>Live system</span>
             <div class="spacer"></div>
             <div class="top-user profile-click" title="My Profile" onclick="openProfileModal()"></div>`;
        content.prepend(bar);
        renderHeaderUser(me);
        renderThemeToggle();
        bar.querySelector("#globalSearch").addEventListener("keydown", (e) => {
            if (e.key === "Enter" && e.target.value.trim())
                window.location.href = "/products.html?q=" + encodeURIComponent(e.target.value.trim());
        });
    }
    document.querySelectorAll(".sidebar nav a").forEach(a => {
        if (a.getAttribute("href") === window.location.pathname) a.classList.add("active");
    });
    if (me.role !== "OWNER") {
        document.querySelectorAll(".owner-only").forEach(el => el.style.display = "none");
    }
    if (me.role === "DEMO" && content && !document.querySelector(".demo-banner")) {
        const banner = document.createElement("div");
        banner.className = "demo-banner no-print";
        banner.textContent = "Demo Mode — view only";
        const topbar = content.querySelector(".topbar");
        if (topbar) topbar.after(banner); else content.prepend(banner);
    }
    return me;
}

/* ---- My Profile: click your avatar/name to add your own photo ---- */
function ensureProfileModal() {
    if (document.getElementById("profileModal")) return;
    const overlay = document.createElement("div");
    overlay.className = "modal-overlay";
    overlay.id = "profileModal";
    overlay.innerHTML = `
      <div class="modal-card profile-card">
        <h2>My Profile</h2>
        <div class="profile-preview" id="profilePreview"></div>
        <div class="profile-name" id="profileName"></div>
        <div class="muted" id="profileMeta"></div>
        <input id="profilePhotoFile" type="file" accept="image/*" style="display:none">
        <div class="modal-actions">
          <button type="button" id="profileUploadBtn">📷 Upload Photo</button>
          <button type="button" class="secondary" id="profileRemoveBtn">Remove Photo</button>
        </div>
        <div class="modal-actions">
          <button type="button" class="secondary" onclick="closeModal('profileModal')">Close</button>
        </div>
        <p class="muted" style="margin-top:12px">Your photo shows on your account avatar. JPG, PNG, GIF, WEBP or BMP, up to 5 MB.</p>
      </div>`;
    document.body.appendChild(overlay);
    overlay.querySelector("#profileUploadBtn").addEventListener("click", () =>
        overlay.querySelector("#profilePhotoFile").click());
    overlay.querySelector("#profilePhotoFile").addEventListener("change", uploadProfilePhoto);
    overlay.querySelector("#profileRemoveBtn").addEventListener("click", removeProfilePhoto);
}

function refreshProfileModal() {
    const me = currentMe;
    if (!me) return;
    document.getElementById("profilePreview").innerHTML =
        avatarHtml(me.name, me.photoUrl, "profile-av");
    document.getElementById("profileName").textContent = me.name || "";
    document.getElementById("profileMeta").textContent =
        (me.email || "") + " • " + (me.role || "");
    document.getElementById("profileRemoveBtn").style.display =
        me.photoUrl ? "" : "none";
}

function openProfileModal() {
    ensureProfileModal();
    refreshProfileModal();
    openModal("profileModal");
}
window.openProfileModal = openProfileModal;
// Backup: any avatar/name click opens My Profile even if inline handler is missed.
document.addEventListener("click", (e) => {
    if (e.target.closest && e.target.closest(".profile-click")) openProfileModal();
});

async function uploadProfilePhoto(event) {
    const file = event.target.files[0];
    event.target.value = "";
    if (!file) return;
    if (!/^image\/(jpeg|png|gif|webp|bmp)$/.test(file.type)) {
        toast("Only photo files are allowed (JPG, PNG, GIF, WEBP or BMP)", "error");
        return;
    }
    if (file.size > 5 * 1024 * 1024) {
        toast("Photo is too big. Please choose a photo under 5 MB", "error");
        return;
    }
    // Instant preview while the photo uploads.
    const previewUrl = URL.createObjectURL(file);
    document.getElementById("profilePreview").innerHTML =
        avatarHtml(currentMe.name, previewUrl, "profile-av");
    try {
        const formData = new FormData();
        formData.append("photo", file);
        const me = await api("/api/users/me/photo", { method: "POST", body: formData });
        renderHeaderUser(me);
        refreshProfileModal();
        toast("Profile photo updated ✅");
    } catch (err) {
        refreshProfileModal();
        toast(err.message, "error");
    } finally {
        URL.revokeObjectURL(previewUrl);
    }
}

async function removeProfilePhoto() {
    try {
        const me = await api("/api/users/me/photo", { method: "DELETE" });
        renderHeaderUser(me);
        refreshProfileModal();
        toast("Profile photo removed");
    } catch (err) { toast(err.message, "error"); }
}

async function logout() {
    await fetch("/api/logout", { method: "POST" });
    window.location.href = "/";
}

function escapeHtml(text) {
    return String(text ?? "").replace(/[&<>"']/g, c =>
        ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

/** Only web/data/blob image links are used as photos; anything else falls back. */
function safeImageUrl(url) {
    const u = String(url || "").trim();
    return /^(https?:\/\/|data:image\/|blob:|\/)/i.test(u) ? u : "";
}

function photoHash(text) {
    let hash = 0;
    const s = String(text || "");
    for (let i = 0; i < s.length; i++) hash = (hash * 31 + s.charCodeAt(i)) % 100000;
    return hash;
}

function escapeXml(text) {
    return String(text ?? "").replace(/[<>&"']/g, c =>
        ({ "<": "&lt;", ">": "&gt;", "&": "&amp;", '"': "&quot;", "'": "&apos;" }[c]));
}

/**
 * Premium local placeholder (SVG data URI): golden brown gradient, big
 * product initial and product name. Always works, even offline, and is
 * what shows until/unless a real auto photo is found.
 */
function placeholderPhotoUrl(p) {
    const name = String((p && p.name) || "Product").trim() || "Product";
    const initial = escapeXml(name.charAt(0).toUpperCase());
    const palettes = [
        ["#5a3d1a", "#b8860b", "#f2c14e"], ["#2e1f0f", "#8a5a00", "#e0b95c"],
        ["#4a3214", "#d4a017", "#7a9a3d"], ["#3a2812", "#b87333", "#f7d774"],
        ["#2e1f0f", "#8a6428", "#c9a24d"]
    ];
    const [dark, mid, accent] = palettes[photoHash(name) % palettes.length];
    const words = name.split(/\s+/);
    const lines = [];
    let line = "";
    for (const w of words) {
        if ((line + " " + w).trim().length > 18 && line) { lines.push(line); line = w; }
        else line = (line + " " + w).trim();
        if (lines.length === 2) break;
    }
    if (line && lines.length < 2) lines.push(line);
    const nameSvg = lines.map((l, i) =>
        `<text x="200" y="${238 + i * 26}" text-anchor="middle" font-family="Arial,sans-serif" font-size="21" font-weight="700" fill="#ffffff">${escapeXml(l)}</text>`).join("");
    const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300" viewBox="0 0 400 300">`
        + `<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">`
        + `<stop offset="0" stop-color="${dark}"/><stop offset="0.6" stop-color="${mid}"/><stop offset="1" stop-color="${accent}"/>`
        + `</linearGradient></defs>`
        + `<rect width="400" height="300" fill="url(#g)"/>`
        + `<circle cx="345" cy="45" r="80" fill="#ffffff" opacity="0.10"/>`
        + `<circle cx="45" cy="265" r="65" fill="#ffffff" opacity="0.08"/>`
        + `<circle cx="200" cy="118" r="62" fill="#ffffff" opacity="0.16"/>`
        + `<text x="200" y="152" text-anchor="middle" font-family="Arial,sans-serif" font-size="88" font-weight="800" fill="#ffffff">${initial}</text>`
        + nameSvg + `</svg>`;
    return "data:image/svg+xml;charset=utf-8," + encodeURIComponent(svg);
}

/* ---- Auto photo from Wikimedia Commons (free, no key, no limit image) ---- */
const autoPhotoCache = new Map(); // key -> Promise<string url or "">

function autoPhotoKey(p) {
    return "sp-photo-v1:" + String((p && p.id) || "") + "|"
        + String((p && p.name) || "").trim().toLowerCase();
}

function cleanPhotoSearchName(name) {
    return String(name || "")
        .replace(/\b\d+(\.\d+)?\s*(kg|g|gm|ml|l|litre|liter|pcs|pc|pack|w|watt)\b/gi, " ")
        .replace(/\s+/g, " ").trim();
}

/** Pick the first suitable jpg/png thumbnail from a Commons API reply. */
function pickCommonsPhoto(data, searchName) {
    const pages = data && data.query && data.query.pages
        ? Object.values(data.query.pages) : [];
    pages.sort((a, b) => (a.index || 99) - (b.index || 99));
    const bad = /logo|icon|map|diagram|chart|flag|coat of arms|symbol|seal|signature/i;
    const words = cleanPhotoSearchName(searchName).toLowerCase()
        .split(/\s+/).filter(w => w.length > 2);
    let firstUsable = "";
    for (const page of pages) {
        const info = page && page.imageinfo && page.imageinfo[0];
        const thumb = info && (info.thumburl || info.url);
        if (!thumb || !/\.(jpe?g|png|webp)(\?|$)/i.test(thumb)) continue;
        if (bad.test(page.title || "")) continue;
        if (!firstUsable) firstUsable = thumb;
        const title = String(page.title || "").toLowerCase();
        if (words.some(w => title.includes(w))) return thumb;
    }
    return firstUsable;
}

async function fetchCommonsPhoto(searchName) {
    const url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search"
        + "&gsrsearch=" + encodeURIComponent(searchName)
        + "&gsrnamespace=6&gsrlimit=10&prop=imageinfo&iiprop=url&iiurlwidth=400"
        + "&format=json&origin=*";
    const res = await fetch(url);
    if (!res.ok) throw new Error("Commons search failed");
    return pickCommonsPhoto(await res.json(), searchName);
}

/** Resolve an auto photo URL for a product ("" = keep the placeholder). */
function resolveAutoPhoto(p) {
    const key = autoPhotoKey(p);
    if (autoPhotoCache.has(key)) return autoPhotoCache.get(key);
    const promise = (async () => {
        try {
            const saved = window.localStorage.getItem(key);
            if (saved !== null) return saved;
        } catch (e) { /* storage unavailable: memory cache still works */ }
        let found = "";
        try {
            const full = String((p && p.name) || "").trim();
            const clean = cleanPhotoSearchName(full);
            found = await fetchCommonsPhoto(clean || full);
            if (!found && clean && clean !== full) found = await fetchCommonsPhoto(full);
            if (!found && p && p.category)
                found = await fetchCommonsPhoto(clean + " " + p.category);
        } catch (e) { found = ""; }
        try { window.localStorage.setItem(key, found); } catch (e) { /* ignore */ }
        return found;
    })();
    autoPhotoCache.set(key, promise);
    return promise;
}

/** Swap placeholder <img data-auto-photo> elements for real photos when found. */
function upgradeAutoPhotos() {
    document.querySelectorAll("img[data-auto-photo]").forEach(img => {
        const key = img.getAttribute("data-auto-photo");
        img.removeAttribute("data-auto-photo");
        const product = { id: img.getAttribute("data-product-id") || "",
                          name: img.getAttribute("data-product-name") || "",
                          category: img.getAttribute("data-product-category") || "" };
        resolveAutoPhoto(product).then(url => {
            if (url && img.isConnected) img.src = url;
        }).catch(() => { /* placeholder stays */ });
        void key;
    });
}
let autoPhotoScanQueued = false;
function queueAutoPhotoScan() {
    if (autoPhotoScanQueued) return;
    autoPhotoScanQueued = true;
    setTimeout(() => { autoPhotoScanQueued = false; upgradeAutoPhotos(); }, 0);
}

/**
 * Product photo: uploaded photo / manual Photo URL wins. Otherwise a
 * premium SVG placeholder shows instantly and a real Wikimedia Commons
 * photo replaces it when found (cached, so it loads once). If any image
 * fails to load, it falls back to the placeholder — never a broken icon.
 * sizeClass: "" = billing card photo, "thumb" = small inventory thumbnail.
 */
function productPhotoHtml(p, sizeClass) {
    const initial = escapeHtml((p.name || "?").trim().charAt(0).toUpperCase() || "?");
    const manual = safeImageUrl(p.imageUrl);
    const placeholder = placeholderPhotoUrl(p);
    const fallback = `onerror="this.onerror=null;this.src=this.getAttribute('data-fallback')"`;
    let img;
    if (manual) {
        img = `<img src="${escapeHtml(manual)}" data-fallback="${escapeHtml(placeholder)}" alt="" loading="lazy" ${fallback}>`;
    } else {
        img = `<img src="${escapeHtml(placeholder)}" data-fallback="${escapeHtml(placeholder)}" alt="" loading="lazy" ${fallback}`
            + ` data-auto-photo="1" data-product-id="${escapeHtml(p.id || "")}"`
            + ` data-product-name="${escapeHtml(p.name || "")}"`
            + ` data-product-category="${escapeHtml(p.category || "")}">`;
        queueAutoPhotoScan();
    }
    return `<div class="product-photo ${sizeClass || ""}"><span>${initial}</span>${img}</div>`;
}

/** Display label for a payment type (code value UDHAAR stays in the API). */
function paymentTypeLabel(type) {
    return ({ CASH: "Cash", UPI: "UPI", UDHAAR: "Credit", PARTIAL: "Partial" })[type] || type;
}

/** Stock status badge: In Stock (green) / Low Stock (orange) / Out of Stock (red). */
function stockBadge(p) {
    if (p.stockQuantity === 0) return `<span class="badge out">Out of Stock</span>`;
    if (p.lowStock) return `<span class="badge low">Low Stock</span>`;
    return `<span class="badge in">In Stock</span>`;
}

/** Modal helpers: openModal("addCustomerModal") / closeModal("addCustomerModal"). */
function openModal(id) { document.getElementById(id).classList.add("open"); }
function closeModal(id) { document.getElementById(id).classList.remove("open"); }
document.addEventListener("click", (e) => {
    // Click on the dark area outside the card closes the modal.
    if (e.target.classList && e.target.classList.contains("modal-overlay")) {
        e.target.classList.remove("open");
        if (typeof onModalClosed === "function") onModalClosed(e.target.id);
    }
});


/* ---- Dark / White theme setting ----
   White = current golden glass look (default, unchanged).
   Dark  = dark brown/black-gold glass version.
   Choice is saved in localStorage and applied on every page
   (the <head> script sets it before CSS loads, so no flash). */
function currentTheme() {
    return document.documentElement.dataset.theme === "dark" ? "dark" : "white";
}
function applyTheme(theme) {
    document.documentElement.dataset.theme = theme === "dark" ? "dark" : "white";
    try { localStorage.setItem("stockpilot-theme", document.documentElement.dataset.theme); }
    catch (e) { /* private mode: theme still applies for this page */ }
    renderThemeToggle();
    // Sales graph labels follow the theme without a page reload.
    if (typeof drawChart === "function" && window.__chartDays) drawChart(window.__chartDays);
}
function toggleTheme() {
    applyTheme(currentTheme() === "dark" ? "white" : "dark");
}
/** Settings button: in the top bar on app pages, top-left corner on login. */
function renderThemeToggle() {
    let btn = document.getElementById("themeToggleBtn");
    if (!btn) {
        btn = document.createElement("button");
        btn.id = "themeToggleBtn";
        btn.type = "button";
        btn.className = "theme-toggle no-print";
        btn.title = "Settings: Dark / White theme";
        btn.addEventListener("click", toggleTheme);
    }
    const dark = currentTheme() === "dark";
    btn.textContent = dark ? "☀️ White" : "🌙 Dark";
    btn.setAttribute("aria-label", dark ? "Switch to White theme" : "Switch to Dark theme");
    const topbar = document.querySelector(".topbar");
    const host = topbar || document.body;
    if (btn.parentElement !== host) {
        if (topbar) {
            const tag = document.getElementById("creatorTag");
            if (tag && tag.parentElement === topbar) topbar.insertBefore(btn, tag);
            else topbar.appendChild(btn);
        } else {
            host.appendChild(btn);
        }
    }
}
renderThemeToggle();

// Login page (nobody logged in yet): default aruverse tag.
if (document.querySelector(".login-wrap .panel")) renderCreatorTag("");

// ---- Installable app (PWA) ----
let deferredInstallPrompt = null;

function showInstallButton() {
    if (document.getElementById("installAppBtn")) return;
    if (window.matchMedia("(display-mode: standalone)").matches) return; // already installed
    const btn = document.createElement("button");
    btn.id = "installAppBtn";
    btn.type = "button";
    btn.className = "install-app-btn no-print";
    btn.textContent = "📲 Install App";
    btn.addEventListener("click", async () => {
        if (!deferredInstallPrompt) return;
        deferredInstallPrompt.prompt();
        const choice = await deferredInstallPrompt.userChoice.catch(() => null);
        if (choice && choice.outcome === "accepted") toast("StockPilot app installed!");
        deferredInstallPrompt = null;
        btn.remove();
    });
    const sidebar = document.querySelector(".sidebar");
    const loginPanel = document.querySelector(".login-wrap .panel");
    if (sidebar) {
        const userBox = document.getElementById("userBox");
        if (userBox) sidebar.insertBefore(btn, userBox); else sidebar.appendChild(btn);
    } else if (loginPanel) {
        loginPanel.appendChild(btn);
    } else {
        document.body.appendChild(btn);
    }
}

window.addEventListener("beforeinstallprompt", (e) => {
    e.preventDefault();
    deferredInstallPrompt = e;
    showInstallButton();
});
window.addEventListener("appinstalled", () => {
    deferredInstallPrompt = null;
    const btn = document.getElementById("installAppBtn");
    if (btn) btn.remove();
});

if ("serviceWorker" in navigator) {
    window.addEventListener("load", () => {
        navigator.serviceWorker.register("/sw.js").then(r => r.update()).catch(() => { /* app still works without it */ });
    });
}
