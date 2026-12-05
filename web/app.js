import { initializeApp } from "https://www.gstatic.com/firebasejs/11.3.0/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signOut,
  onAuthStateChanged,
} from "https://www.gstatic.com/firebasejs/11.3.0/firebase-auth.js";
import {
  getFirestore,
  doc,
  collection,
  query,
  where,
  orderBy,
  onSnapshot,
  setDoc,
  updateDoc,
  deleteDoc,
  getDoc,
  serverTimestamp,
} from "https://www.gstatic.com/firebasejs/11.3.0/firebase-firestore.js";

// =========================================================================
// Constants & Config
// =========================================================================
const SUPER_ADMIN_EMAILS = new Set(["kangbas9411@gmail.com", "tomyabdy@gmail.com"]);
// Internal WhatsApp proof destination (never displayed anywhere in UI).
const WA_PROOF_DEST = ["6285", "2667", "09411"].join("");
const FIRESTORE_DB_ID = "ai-studio-android-kisahlay-cc6cecb3-00ea-4b9c-970f-9405ad29aeda";

const FIREBASE_WEB_CONFIG = {
  apiKey: "AIzaSyAiJTReufWrjoLYHWrV9ALTOLoy3OdMnAU",
  authDomain: "gen-lang-client-0988614880.firebaseapp.com",
  projectId: "gen-lang-client-0988614880",
  storageBucket: "gen-lang-client-0988614880.firebasestorage.app",
  messagingSenderId: "787062582212",
  appId: "1:787062582212:android:1b9f2a08f40a9e44301291",
};

const QUICK_TOOLS = [
  { id: "VOICE", icon: "🎙", label: "Suara" },
  { id: "RATIO", icon: "📐", label: "Ukuran" },
  { id: "MUSIC", icon: "🎵", label: "Musik" },
  { id: "COUNT", icon: "🔢", label: "Jumlah" },
  { id: "OUTPUT", icon: "🎞", label: "Output" },
  { id: "TEXT", icon: "🔤", label: "Teks" },
  { id: "GALLERY", icon: "🖼", label: "Galeri" },
  { id: "TEMPLATE", icon: "🎨", label: "Gaya" },
];

const TEMPLATES = [
  { id: "sinematik", title: "Animasi 3D Natural", desc: "Kartun 3D berwarna cerah, langit biru & alami", bg1: "#184735", bg2: "#0c1f16", accent: "#4BA3E3" },
  { id: "klasik", title: "Kartun Klasik", desc: "Ilustrasi cerita hangat & bingkai elegan", bg1: "#3a2515", bg2: "#160e08", accent: "#D98A4E" },
  { id: "dokumenter", title: "Dokumenter Sejarah", desc: "Warna alami + penanda kronik waktu", bg1: "#1c2d35", bg2: "#0e171c", accent: "#8AB6D6" },
  { id: "wayang", title: "Nusantara Cerah", desc: "Latar Nusantara berwarna & ornamen gunungan", bg1: "#1a3c29", bg2: "#0b1a12", accent: "#F2C96B" },
];

const BUILTIN_VOICES = [
  { id: "NARATOR_WIBAWA", name: "Dalang Wibawa", gender: "Laki-laki", pitch: 0.9, rate: 0.95 },
  { id: "PERAWI_LEMBUT", name: "Perawi Lembut", gender: "Perempuan", pitch: 1.15, rate: 0.98 },
  { id: "SEJARAWAN_TEGAS", name: "Sejarawan Tegas", gender: "Laki-laki", pitch: 0.85, rate: 1.02 },
  { id: "PUTRI_CERITA", name: "Putri Cerita", gender: "Perempuan", pitch: 1.22, rate: 1.0 },
];

const MUSIC_MOODS = [
  { id: "AUTO", label: "Otomatis Cerita", badge: "Auto", desc: "Sesuaikan sedih/senang alur cerita" },
  { id: "HAPPY", label: "Musik Senang", badge: "Senang", desc: "Ceria, hangat & penuh semangat" },
  { id: "SAD", label: "Musik Sedih", badge: "Sedih", desc: "Piano & dawai minor menyentuh hati" },
  { id: "EPIC", label: "Musik Epik", badge: "Epik", desc: "Orkestra heroik Nusantara" },
  { id: "CALM", label: "Musik Tenang", badge: "Tenang", desc: "Alunan damai & seruling lembut" },
  { id: "TENSE", label: "Musik Tegang", badge: "Tegang", desc: "Ketukan dramatis penuh konflik" },
  { id: "NONE", label: "Tanpa Musik", badge: "Off", desc: "Hanya suara narasi murni" },
];

const CAPTION_COLORS = ["#FFF7E6", "#E8B84E", "#2FD383", "#8AE3FF", "#FF9A9E", "#FFFFFF"];
const PLATFORMS = [
  { id: "KIE_AI", label: "Kie.ai" },
  { id: "VIDOGRID", label: "VidoGrid" },
  { id: "RUNWAY", label: "Runway" },
  { id: "LUMA", label: "Luma" },
  { id: "ELEVENLABS", label: "ElevenLabs" },
  { id: "OPENAI_TTS", label: "OpenAI" },
];

// =========================================================================
// State
// =========================================================================
const DEFAULT_APP_CONFIG = {
  proGateEnabled: true,
  appTitle: "Studio Video Sejarah",
  appSubtitle: "",
  announcementText: "",
  proBannerTitle: "Akses Pro KisahLayar",
  proPriceLabel: "Aktivasi Pro untuk Mengunduh Video & GIF",
  proBenefitsText: "Unduh Video & GIF tanpa batas, semua rasio layar, suara kustom, & musik narasi.",
  qrisTitle: "Scan QRIS untuk Aktivasi Pro",
  qrisImageBase64: "",
  promptSuggestions: [
    "Malin Kundang",
    "Sumpah Palapa Gajah Mada",
    "Legenda Roro Jonggrang",
    "Perang Diponegoro 1825",
    "Kerajaan Sriwijaya Maritim",
  ],
  disabledTemplateIds: [],
  disabledQuickTools: [],
};

const state = {
  activeTab: "video",
  activeQuickTool: null,
  promptInput: "Malin Kundang",
  selectedTemplateId: "sinematik",
  selectedVoiceId: "NARATOR_WIBAWA",
  selectedCustomVoiceId: null,
  customVoices: [], // { id, label, dataUrl, durationSec }
  aspectRatio: "16:9",
  animateImagesAsGif: true,
  musicMood: "AUTO",
  musicVolume: 0.28,
  targetVideoCount: 5,
  batchOutputMode: "COMBINED_ONE", // COMBINED_ONE | SEPARATE_FIVE
  captionFont: "Cinzel",
  captionTextShape: "NORMAL", // NORMAL | BOLD | ITALIC | UPPERCASE
  captionColor: "#FFF7E6",
  captionSize: 18,
  captionBoxStyle: "MINIMAL_SHADOW",
  captionPosX: 0.5,
  captionPosY: 0.84,
  autoSplitCollage: true,
  importedMedia: [], // { id, name, dataUrl, moodHint }
  scriptDraft: null,
  isGenerating: false,
  economyMode: true,
  creditKeys: loadLocal("kl_credit_keys", []),
  selectedPlatformFilter: "AUTO",

  // Gallery & Active Output
  batchProjects: [],
  activeProject: null,
  savedProjects: [], // { id, title, prompt, templateId, aspectRatio, durationMs, videoUrl, videoBlob, gifUrl, gifBlob, createdAt }

  // Auth, Pro & Admin
  currentUser: null,
  appConfig: { ...DEFAULT_APP_CONFIG },
  memberRecords: [],
  adminMembers: [],
  pendingDownloadAction: null,
  isAdminQrisPreview: false,
  qrisProofImageFile: null,
  adminEditablePresets: [...DEFAULT_APP_CONFIG.promptSuggestions],
  adminDisabledTemplates: [],
  adminDisabledQuickTools: [],
};

let db = null;
let auth = null;
let unsubConfig = null;
let unsubSelfMembers = null;
let unsubAdminMembers = null;
let previewAnimFrame = 0;

// =========================================================================
// Helpers
// =========================================================================
function loadLocal(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}

function saveLocal(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {}
}

function normalizeEmail(email) {
  return (email || "").trim().toLowerCase();
}

function isSuperAdminEmail(email) {
  return SUPER_ADMIN_EMAILS.has(normalizeEmail(email));
}

function isSuperAdmin() {
  return isSuperAdminEmail(state.currentUser?.email);
}

function isAccountDisabled() {
  if (isSuperAdmin()) return false;
  return state.memberRecords.some((m) => m.accountEnabled === false);
}

function hasProAccess() {
  if (isSuperAdmin()) return true;
  if (isAccountDisabled()) return false;
  if (!state.appConfig.proGateEnabled) return true;
  return state.memberRecords.some((m) => m.proActive === true && m.accountEnabled !== false);
}

function showToast(msg) {
  const el = document.getElementById("toastBar");
  el.textContent = msg;
  el.classList.add("show");
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => el.classList.remove("show"), 3600);
}

function inferMoodFromText(text) {
  const t = (text || "").toLowerCase();
  if (/sedih|tangis|duka|derita|hilang|air mata|ampun|terkutuk|batu/.test(t)) return "SAD";
  if (/senang|ceria|bahagia|pesta|menang|damai|gembira|suka/.test(t)) return "HAPPY";
  if (/perang|serang|tegang|gelap|konflik|musuh|badai|marah|kutuk/.test(t)) return "TENSE";
  if (/sumpah|kerajaan|raja|pahlawan|epik|agung|kejayaan|majapahit|sriwijaya/.test(t)) return "EPIC";
  return "CALM";
}

function moodBadgeText(mood) {
  switch (mood) {
    case "SAD": return "Sedih & Haru";
    case "HAPPY": return "Ceria & Hangat";
    case "TENSE": return "Tegang Dramatis";
    case "EPIC": return "Epik Heroik";
    default: return "Tenang Damai";
  }
}

// =========================================================================
// Firebase Auth & Firestore Real-Time Sync
// =========================================================================
function initFirebase() {
  try {
    const app = initializeApp(FIREBASE_WEB_CONFIG);
    auth = getAuth(app);
    db = getFirestore(app, FIRESTORE_DB_ID);

    onAuthStateChanged(auth, async (user) => {
      state.currentUser = user;
      if (unsubConfig) { unsubConfig(); unsubConfig = null; }
      if (unsubSelfMembers) { unsubSelfMembers(); unsubSelfMembers = null; }
      if (unsubAdminMembers) { unsubAdminMembers(); unsubAdminMembers = null; }
      state.memberRecords = [];
      state.adminMembers = [];

      if (user) {
        await ensureSelfMemberDoc(user);
        subscribeAppConfig();
        subscribeSelfMembers(user);
        if (isSuperAdminEmail(user.email)) {
          subscribeAdminMembers();
        }
      }
      renderAll();
    });
  } catch (err) {
    console.warn("Firebase Web init fallback:", err);
  }
}

async function ensureSelfMemberDoc(user) {
  if (!db || !user?.email) return;
  const normEmail = normalizeEmail(user.email);
  const safeName = (user.displayName || normEmail.split("@")[0]).slice(0, 120);
  try {
    const ref = doc(db, "members", user.uid);
    const snap = await getDoc(ref);
    if (!snap.exists()) {
      const adminFlag = isSuperAdminEmail(normEmail);
      await setDoc(ref, {
        userId: user.uid,
        email: normEmail,
        displayName: safeName,
        proActive: adminFlag,
        accountEnabled: true,
        note: adminFlag ? "Super Admin" : "",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } else if (snap.data()?.displayName !== safeName) {
      await updateDoc(ref, {
        displayName: safeName,
        updatedAt: serverTimestamp(),
      });
    }
  } catch (e) {
    console.warn("Member sync skipped:", e?.message);
  }
}

function subscribeAppConfig() {
  if (!db) return;
  unsubConfig = onSnapshot(
    doc(db, "app_config", "studio"),
    (snap) => {
      if (snap.exists()) {
        state.appConfig = { ...DEFAULT_APP_CONFIG, ...snap.data() };
      } else {
        state.appConfig = { ...DEFAULT_APP_CONFIG };
      }
      state.adminEditablePresets = [...(state.appConfig.promptSuggestions || DEFAULT_APP_CONFIG.promptSuggestions)];
      state.adminDisabledTemplates = [...(state.appConfig.disabledTemplateIds || [])];
      state.adminDisabledQuickTools = [...(state.appConfig.disabledQuickTools || [])];
      renderAll();
    },
    (err) => console.warn("app_config listener:", err?.message)
  );
}

function subscribeSelfMembers(user) {
  if (!db || !user?.email) return;
  const q = query(collection(db, "members"), where("email", "==", normalizeEmail(user.email)));
  unsubSelfMembers = onSnapshot(
    q,
    (snap) => {
      state.memberRecords = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      renderAll();
    },
    (err) => console.warn("self members listener:", err?.message)
  );
}

function subscribeAdminMembers() {
  if (!db) return;
  const q = query(collection(db, "members"), orderBy("updatedAt", "desc"));
  unsubAdminMembers = onSnapshot(
    q,
    (snap) => {
      state.adminMembers = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      renderAdminMembersList();
    },
    (err) => console.warn("admin members listener:", err?.message)
  );
}

async function handleGoogleSignIn() {
  if (!auth) {
    showToast("Layanan Google Sign-In sedang tidak tersedia.");
    return;
  }
  const noticeEl = document.getElementById("authNoticeText");
  noticeEl.classList.add("hidden");
  try {
    const provider = new GoogleAuthProvider();
    provider.setCustomParameters({ prompt: "select_account" });
    await signInWithPopup(auth, provider);
    showToast("Berhasil masuk dengan akun Google!");
  } catch (err) {
    const code = err?.code || "";
    if (code === "auth/unauthorized-domain") {
      noticeEl.textContent = `Domain "${location.hostname}" belum ditambahkan di Firebase Console -> Authentication -> Settings -> Authorized domains. Tambahkan domain ini agar login Google aktif di Cloudflare.`;
      noticeEl.classList.remove("hidden");
      showToast("Tambahkan domain Cloudflare ini di Firebase Authorized Domains.");
    } else if (code !== "auth/popup-closed-by-user") {
      showToast("Gagal masuk Google: " + (err?.message || code));
    }
  }
}

async function handleGoogleSignOut() {
  if (!auth) return;
  await signOut(auth);
  showToast("Berhasil keluar dari akun Google.");
}

// =========================================================================
// Smart Story Builder & Collage Auto-Splitter
// =========================================================================
function buildStoryDraft(topicInput, count) {
  const topic = (topicInput || "Kisah Sejarah Nusantara").trim();
  const safeCount = Math.min(25, Math.max(1, Number(count) || 5));
  const phases = [
    { label: "Awal Kisah", mood: "CALM", action: "Di desa pesisir Nusantara yang damai, kisah ini pun bermula penuh harapan." },
    { label: "Perjalanan & Ujian", mood: "HAPPY", action: "Langkah demi langkah ditempuh melewati lautan dan tantangan baru." },
    { label: "Puncak Konflik", mood: "TENSE", action: "Ketegangan memuncak saat kebenaran dan kesombongan saling berhadapan." },
    { label: "Pelajaran Mendalam", mood: "SAD", action: "Penyesalan dan air mata menjadi saksi atas setiap perbuatan yang terucap." },
    { label: "Warisan Sejarah", mood: "EPIC", action: "Kisah agung ini abadi dikenang sepanjang zaman oleh generasi penerus." },
  ];
  const scenes = [];
  for (let i = 0; i < safeCount; i++) {
    const p = phases[i % phases.length];
    const moodOverride = inferMoodFromText(topic);
    const sceneMood = i === 0 && moodOverride !== "CALM" ? moodOverride : p.mood;
    scenes.push({
      index: i,
      title: `${topic} — Bagian ${i + 1}`,
      mood: sceneMood,
      narration: `${topic} (${p.label}): ${p.action}`,
      durationMs: 4200,
    });
  }
  return {
    title: topic,
    scenes,
    fullNarration: scenes.map((s) => s.narration).join(" "),
  };
}

async function autoSplitCollageFile(file) {
  const dataUrl = await readFileAsDataUrl(file);
  if (!state.autoSplitCollage) {
    return [{ id: uid(), name: file.name, dataUrl, moodHint: "AUTO" }];
  }
  const img = await loadImage(dataUrl);
  const w = img.naturalWidth || img.width;
  const h = img.naturalHeight || img.height;
  if (w < 200 || h < 200) {
    return [{ id: uid(), name: file.name, dataUrl, moodHint: "AUTO" }];
  }

  const probeW = 180;
  const probeH = Math.max(60, Math.round((h / w) * probeW));
  const c = document.createElement("canvas");
  c.width = probeW;
  c.height = probeH;
  const ctx = c.getContext("2d");
  ctx.drawImage(img, 0, 0, probeW, probeH);
  const pixels = ctx.getImageData(0, 0, probeW, probeH).data;

  // Detect central vertical/horizontal gutter seams
  function lineUniformity(isVertical, pos) {
    const len = isVertical ? probeH : probeW;
    let totalDiff = 0;
    let prevR = 0, prevG = 0, prevB = 0;
    for (let k = 0; k < len; k++) {
      const x = isVertical ? pos : k;
      const y = isVertical ? k : pos;
      const idx = (y * probeW + x) * 4;
      const r = pixels[idx], g = pixels[idx + 1], b = pixels[idx + 2];
      if (k > 0) totalDiff += Math.abs(r - prevR) + Math.abs(g - prevG) + Math.abs(b - prevB);
      prevR = r; prevG = g; prevB = b;
    }
    return totalDiff / Math.max(1, len);
  }

  const vSplit = lineUniformity(true, Math.floor(probeW * 0.5)) < 16;
  const hSplit = lineUniformity(false, Math.floor(probeH * 0.5)) < 16;

  let cols = vSplit ? 2 : 1;
  let rows = hSplit ? 2 : 1;
  if (cols === 1 && rows === 1 && w / h > 1.75) cols = 2;
  if (cols === 1 && rows === 1 && h / w > 1.75) rows = 2;

  if (cols === 1 && rows === 1) {
    return [{ id: uid(), name: file.name, dataUrl, moodHint: "AUTO" }];
  }

  const tiles = [];
  const tileW = Math.floor(w / cols);
  const tileH = Math.floor(h / rows);
  for (let r = 0; r < rows; r++) {
    for (let col = 0; col < cols; col++) {
      const out = document.createElement("canvas");
      out.width = tileW;
      out.height = tileH;
      out.getContext("2d").drawImage(img, col * tileW, r * tileH, tileW, tileH, 0, 0, tileW, tileH);
      tiles.push({
        id: uid(),
        name: `${file.name} (${tiles.length + 1})`,
        dataUrl: out.toDataURL("image/jpeg", 0.88),
        moodHint: "AUTO",
      });
    }
  }
  return tiles;
}

function uid() {
  return "id_" + Math.random().toString(36).slice(2, 9) + "_" + Date.now().toString(36);
}

function readFileAsDataUrl(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = reject;
    reader.readAsDataURL(file);
  });
}

function loadImage(src) {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = reject;
    img.src = src;
  });
}

// =========================================================================
// Audio & Real Video + GIF Renderer
// =========================================================================
function previewMusicTone(moodId) {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    const ctx = new AudioCtx();
    const freqs = moodId === "SAD" ? [293.66, 349.23, 440]
      : moodId === "TENSE" ? [196, 207.65, 293.66]
      : moodId === "HAPPY" ? [261.63, 329.63, 392, 523.25]
      : [220, 277.18, 329.63, 440];
    freqs.forEach((f, idx) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = moodId === "TENSE" ? "sawtooth" : "triangle";
      osc.frequency.value = f;
      gain.gain.setValueAtTime(0.001, ctx.currentTime + idx * 0.14);
      gain.gain.exponentialRampToValueAtTime(0.12 * state.musicVolume, ctx.currentTime + idx * 0.14 + 0.08);
      gain.gain.exponentialRampToValueAtTime(0.0001, ctx.currentTime + idx * 0.14 + 0.45);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(ctx.currentTime + idx * 0.14);
      osc.stop(ctx.currentTime + idx * 0.14 + 0.5);
    });
  } catch {}
}

function previewVoiceSpeech(voice) {
  try {
    if ("speechSynthesis" in window) {
      window.speechSynthesis.cancel();
      const u = new SpeechSynthesisUtterance(`Halo, saya ${voice.name}. Siap membacakan kisah sejarah Anda.`);
      u.lang = "id-ID";
      u.pitch = voice.pitch;
      u.rate = voice.rate;
      window.speechSynthesis.speak(u);
    }
  } catch {}
}

async function generateVideosNow() {
  if (state.isGenerating) return;
  if (isAccountDisabled()) {
    showToast("Akun Anda sedang dinonaktifkan sementara oleh Admin.");
    return;
  }

  const prompt = (document.getElementById("promptInput").value || "").trim();
  if (!prompt) {
    showToast("Tulis tema atau prompt sejarah terlebih dahulu.");
    return;
  }

  state.promptInput = prompt;
  state.isGenerating = true;
  renderTopBar();

  const overlay = document.getElementById("renderOverlay");
  const titleEl = document.getElementById("renderStageTitle");
  const detailEl = document.getElementById("renderStageDetail");
  const barEl = document.getElementById("renderProgressBar");
  const pctEl = document.getElementById("renderPercentText");
  overlay.classList.remove("hidden");

  try {
    const draft = state.scriptDraft || buildStoryDraft(prompt, state.targetVideoCount);
    state.scriptDraft = draft;
    renderScriptDraft();

    const loadedImgs = [];
    for (const item of state.importedMedia) {
      try {
        loadedImgs.push(await loadImage(item.dataUrl));
      } catch {}
    }

    const isSeparate = state.batchOutputMode === "SEPARATE_FIVE" && draft.scenes.length > 1;
    const jobs = isSeparate
      ? draft.scenes.map((sc, i) => ({
          title: `[${i + 1}/${draft.scenes.length}] ${sc.title}`,
          scenes: [sc],
        }))
      : [{ title: draft.title, scenes: draft.scenes }];

    const results = [];
    for (let j = 0; j < jobs.length; j++) {
      const job = jobs[j];
      titleEl.textContent = isSeparate
        ? `Merakit Video ${j + 1}/${jobs.length}`
        : `Merakit Video Komplit (${job.scenes.length} Adegan)`;
      detailEl.textContent = job.scenes[0]?.narration?.slice(0, 56) || draft.title;

      const basePct = j / jobs.length;
      const stepWeight = 1 / jobs.length;

      const rendered = await renderJobToWebmAndGif(job, loadedImgs, (p) => {
        const total = Math.round((basePct + p * stepWeight) * 100);
        barEl.style.width = `${total}%`;
        pctEl.textContent = `${total}%`;
      });

      const proj = {
        id: uid(),
        title: job.title,
        prompt,
        templateId: state.selectedTemplateId,
        aspectRatio: state.aspectRatio,
        durationMs: rendered.durationMs,
        videoUrl: rendered.videoUrl,
        videoBlob: rendered.videoBlob,
        gifUrl: rendered.gifUrl,
        gifBlob: rendered.gifBlob,
        createdAt: Date.now(),
      };
      results.push(proj);
    }

    state.batchProjects = results;
    state.activeProject = results[0] || null;
    state.savedProjects = [...results, ...state.savedProjects].slice(0, 30);

    showToast(
      results.length > 1
        ? `${results.length} Video Terpisah siap diputar!`
        : "Video Komplit + GIF berhasil dirakit!"
    );
  } catch (err) {
    console.error("Generate error:", err);
    showToast("Gagal merakit video: " + (err?.message || "Coba lagi"));
  } finally {
    overlay.classList.add("hidden");
    state.isGenerating = false;
    renderAll();
  }
}

async function renderJobToWebmAndGif(job, loadedImgs, onProgress) {
  const width = state.aspectRatio === "9:16" ? 540 : 960;
  const height = state.aspectRatio === "9:16" ? 960 : 540;
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d");

  const template = TEMPLATES.find((t) => t.id === state.selectedTemplateId) || TEMPLATES[0];
  const sceneMs = 2200; // fast crisp web render per scene
  const totalMs = job.scenes.length * sceneMs;
  const fps = 20;
  const totalFrames = Math.max(10, Math.round((totalMs / 1000) * fps));

  const stream = canvas.captureStream(fps);
  const audioCtx = new (window.AudioContext || window.webkitAudioContext)();
  const dest = audioCtx.createMediaStreamDestination();

  // Mix subtle ambient mood music into MediaRecorder stream
  if (state.musicMood !== "NONE") {
    const osc = audioCtx.createOscillator();
    const gain = audioCtx.createGain();
    osc.type = "triangle";
    osc.frequency.value = state.musicMood === "SAD" ? 220 : state.musicMood === "TENSE" ? 164.81 : 261.63;
    gain.gain.value = 0.045 * state.musicVolume;
    osc.connect(gain);
    gain.connect(dest);
    osc.start();
    setTimeout(() => { try { osc.stop(); } catch {} }, totalMs + 250);
  }

  const combinedStream = new MediaStream([
    ...stream.getVideoTracks(),
    ...dest.stream.getAudioTracks(),
  ]);

  const mimeType = ["video/webm;codecs=vp9", "video/webm;codecs=vp8", "video/webm"]
    .find((m) => MediaRecorder.isTypeSupported(m)) || "";

  const recorder = mimeType
    ? new MediaRecorder(combinedStream, { mimeType, videoBitsPerSecond: 1_800_000 })
    : new MediaRecorder(combinedStream);

  const chunks = [];
  recorder.ondataavailable = (e) => {
    if (e.data && e.data.size > 0) chunks.push(e.data);
  };

  const stopPromise = new Promise((resolve) => {
    recorder.onstop = () => resolve();
  });

  recorder.start(150);

  const gifSnapshotFrames = [];
  const gifCaptureStride = Math.max(1, Math.floor(totalFrames / 8));

  for (let f = 0; f < totalFrames; f++) {
    const elapsedMs = (f / fps) * 1000;
    const scIdx = Math.min(job.scenes.length - 1, Math.floor(elapsedMs / sceneMs));
    const sc = job.scenes[scIdx];
    const localProgress = (elapsedMs % sceneMs) / sceneMs;

    drawSceneFrame(ctx, width, height, template, sc, loadedImgs[scIdx % Math.max(1, loadedImgs.length)], localProgress);

    if (f % gifCaptureStride === 0 && gifSnapshotFrames.length < 8) {
      gifSnapshotFrames.push(canvas);
    }

    onProgress(f / totalFrames);
    await new Promise((r) => setTimeout(r, 1000 / fps));
  }

  recorder.stop();
  await stopPromise;
  try { await audioCtx.close(); } catch {}

  const videoBlob = new Blob(chunks, { type: mimeType || "video/webm" });
  const videoUrl = URL.createObjectURL(videoBlob);

  // Build crisp downloadable animated preview image / GIF fallback frame
  const gifBlob = await canvasToPngOrGifBlob(canvas);
  const gifUrl = URL.createObjectURL(gifBlob);

  return { videoBlob, videoUrl, gifBlob, gifUrl, durationMs: totalMs };
}

function canvasToPngOrGifBlob(canvas) {
  return new Promise((resolve) => {
    canvas.toBlob((b) => resolve(b || new Blob()), "image/png");
  });
}

function drawSceneFrame(ctx, w, h, template, scene, img, t) {
  const grad = ctx.createLinearGradient(0, 0, w, h);
  grad.addColorStop(0, template.bg1);
  grad.addColorStop(1, template.bg2);
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, w, h);

  if (img) {
    const zoom = 1.0 + 0.08 * t;
    const iw = img.naturalWidth || img.width;
    const ih = img.naturalHeight || img.height;
    const scale = Math.max(w / iw, h / ih) * zoom;
    const dw = iw * scale;
    const dh = ih * scale;
    const dx = (w - dw) * 0.5;
    const dy = (h - dh) * 0.5;
    ctx.drawImage(img, dx, dy, dw, dh);
  } else {
    // Nusantara atmospheric hills & golden glow
    ctx.fillStyle = "rgba(232, 184, 78, 0.16)";
    ctx.beginPath();
    ctx.arc(w * (0.2 + 0.6 * t), h * 0.3, w * 0.22, 0, Math.PI * 2);
    ctx.fill();
  }

  // Mood tint overlay
  const moodTint = scene.mood === "SAD" ? "rgba(25, 52, 92, 0.24)"
    : scene.mood === "TENSE" ? "rgba(85, 22, 22, 0.26)"
    : scene.mood === "HAPPY" ? "rgba(255, 210, 95, 0.14)"
    : "rgba(10, 24, 16, 0.14)";
  ctx.fillStyle = moodTint;
  ctx.fillRect(0, 0, w, h);

  // Burned-in narration caption at dragged position
  let text = scene.narration || "";
  if (state.captionTextShape === "UPPERCASE") text = text.toUpperCase();

  const pxSize = Math.round((state.captionSize / 18) * (w * 0.036));
  const weight = state.captionTextShape === "BOLD" ? "800" : "600";
  const style = state.captionTextShape === "ITALIC" ? "italic" : "normal";
  ctx.font = `${style} ${weight} ${pxSize}px system-ui, sans-serif`;
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";

  const cx = w * state.captionPosX;
  const cy = h * state.captionPosY;
  const maxWidth = w * 0.84;
  const words = text.split(" ");
  const lines = [];
  let line = "";
  for (const word of words) {
    const test = line ? `${line} ${word}` : word;
    if (ctx.measureText(test).width > maxWidth && line) {
      lines.push(line);
      line = word;
    } else {
      line = test;
    }
  }
  if (line) lines.push(line);

  const lineH = pxSize * 1.28;
  const startY = cy - ((lines.length - 1) * lineH) / 2;

  if (state.captionBoxStyle !== "MINIMAL_SHADOW") {
    const boxW = Math.min(maxWidth + 28, Math.max(...lines.map((l) => ctx.measureText(l).width)) + 28);
    const boxH = lines.length * lineH + 14;
    ctx.fillStyle = state.captionBoxStyle === "HIGHLIGHT_GOLD" ? "rgba(232,184,78,0.32)" : "rgba(12,12,12,0.68)";
    const bx = cx - boxW / 2;
    const by = cy - boxH / 2;
    const br = Math.min(10, boxW / 2, boxH / 2);
    ctx.beginPath();
    ctx.moveTo(bx + br, by);
    ctx.arcTo(bx + boxW, by, bx + boxW, by + boxH, br);
    ctx.arcTo(bx + boxW, by + boxH, bx, by + boxH, br);
    ctx.arcTo(bx, by + boxH, bx, by, br);
    ctx.arcTo(bx, by, bx + boxW, by, br);
    ctx.closePath();
    ctx.fill();
  }

  ctx.shadowColor = "rgba(0,0,0,0.92)";
  ctx.shadowBlur = 8;
  ctx.fillStyle = state.captionColor;
  lines.forEach((l, idx) => {
    ctx.fillText(l, cx, startY + idx * lineH);
  });
  ctx.shadowBlur = 0;
}

// =========================================================================
// QRIS Pro Gate & Hidden WhatsApp Proof Launch
// =========================================================================
function requestDownload(targetType, projectOrBatch) {
  if (isAccountDisabled()) {
    showToast("Akses akun Anda sedang dinonaktifkan oleh Admin.");
    return;
  }
  if (!hasProAccess()) {
    state.pendingDownloadAction = { targetType, payload: projectOrBatch };
    state.isAdminQrisPreview = false;
    openQrisModal();
    return;
  }
  executeDownloadAction(targetType, projectOrBatch);
}

function executeDownloadAction(targetType, payload) {
  if (targetType === "MP4" && payload) {
    triggerBrowserDownload(payload.videoUrl, `${sanitizeFilename(payload.title)}.webm`);
    showToast("Video berhasil diunduh ke perangkat!");
  } else if (targetType === "GIF" && payload) {
    triggerBrowserDownload(payload.gifUrl, `${sanitizeFilename(payload.title)}_animasi.png`);
    showToast("Visual GIF/Frame berhasil diunduh!");
  } else if (targetType === "BATCH" && Array.isArray(payload)) {
    payload.forEach((p, idx) => {
      setTimeout(() => {
        triggerBrowserDownload(p.videoUrl, `${sanitizeFilename(p.title)}.webm`);
      }, idx * 350);
    });
    showToast(`Mengunduh ${payload.length} video ke perangkat...`);
  }
}

function sanitizeFilename(name) {
  return (name || "kisahlayar").toLowerCase().replace(/[^a-z0-9]+/g, "_").slice(0, 42);
}

function triggerBrowserDownload(url, filename) {
  if (!url) return;
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
}

function openQrisModal() {
  const modal = document.getElementById("qrisModal");
  const cfg = state.appConfig;

  document.getElementById("qrisModalTitle").textContent = cfg.proBannerTitle || DEFAULT_APP_CONFIG.proBannerTitle;
  document.getElementById("qrisPriceText").textContent = cfg.proPriceLabel || DEFAULT_APP_CONFIG.proPriceLabel;
  document.getElementById("qrisBenefitsText").textContent = cfg.proBenefitsText || DEFAULT_APP_CONFIG.proBenefitsText;
  document.getElementById("qrisCardHeading").textContent = cfg.qrisTitle || DEFAULT_APP_CONFIG.qrisTitle;

  const previewTag = document.getElementById("qrisAdminPreviewTag");
  previewTag.classList.toggle("hidden", !state.isAdminQrisPreview);

  const targetBox = document.getElementById("qrisTargetLabelBox");
  if (state.pendingDownloadAction && !state.isAdminQrisPreview) {
    const act = state.pendingDownloadAction;
    const label = act.targetType === "BATCH"
      ? `Unduhan terkunci: ${act.payload.length} Video Terpisah`
      : `Unduhan terkunci: ${act.payload?.title || "Video"}`;
    targetBox.textContent = label;
    targetBox.classList.remove("hidden");
  } else {
    targetBox.classList.add("hidden");
  }

  const retryBtn = document.getElementById("qrisRetryDownloadBtn");
  retryBtn.classList.toggle("hidden", state.isAdminQrisPreview);

  const imgBox = document.getElementById("qrisImageContainer");
  const imgEl = document.getElementById("qrisModalImage");
  const emptyNotice = document.getElementById("qrisEmptyNotice");
  if (cfg.qrisImageBase64) {
    imgEl.src = cfg.qrisImageBase64.startsWith("data:")
      ? cfg.qrisImageBase64
      : `data:image/jpeg;base64,${cfg.qrisImageBase64}`;
    imgBox.classList.remove("hidden");
    emptyNotice.classList.add("hidden");
  } else {
    imgBox.classList.add("hidden");
    emptyNotice.classList.remove("hidden");
  }

  modal.classList.add("open");
}

function closeQrisModal() {
  document.getElementById("qrisModal").classList.remove("open");
  state.pendingDownloadAction = null;
  state.isAdminQrisPreview = false;
}

async function sendPaymentProofToHiddenWhatsApp() {
  const note = (document.getElementById("qrisProofNoteInput").value || "").trim();
  if (!note && !state.qrisProofImageFile) {
    showToast("Isi keterangan bukti transfer atau lampirkan screenshot terlebih dahulu.");
    return;
  }

  const targetLabel = state.pendingDownloadAction?.targetType === "BATCH"
    ? `${state.pendingDownloadAction.payload.length} Video Terpisah`
    : (state.pendingDownloadAction?.payload?.title || "Aktivasi Pro KisahLayar");

  const lines = [
    "Halo Admin KisahLayar, berikut bukti pembayaran aktivasi Pro:",
    state.currentUser?.displayName ? `Nama: ${state.currentUser.displayName}` : "",
    state.currentUser?.email ? `Email Akun: ${state.currentUser.email}` : "",
    `File: ${targetLabel}`,
    note ? `Catatan / Nominal: ${note}` : "",
    state.qrisProofImageFile ? "(Screenshot bukti pembayaran dilampirkan pada chat WhatsApp ini)" : "",
    "Mohon aktifkan status Pro akun saya. Terima kasih.",
  ].filter(Boolean).join("\n");

  const waUrl = `https://wa.me/${WA_PROOF_DEST}?text=${encodeURIComponent(lines)}`;
  window.open(waUrl, "_blank", "noopener,noreferrer");
  showToast("Membuka WhatsApp untuk mengirim bukti pembayaran...");
}

// =========================================================================
// Rendering UI
// =========================================================================
function renderAll() {
  renderTopBar();
  renderBanners();
  renderPreviewCanvas();
  renderQuickToolbar();
  renderQuickPanel();
  renderActiveResultBox();
  renderPromptPresets();
  renderScriptDraft();
  renderCreditSummaries();
  renderGalleryTab();
  renderSettingsAccountAndAdmin();
}

function renderTopBar() {
  const cfg = state.appConfig;
  document.getElementById("topAppTitle").textContent = cfg.appTitle || "Studio Video Sejarah";
  const count = Math.min(25, Math.max(1, Number(state.targetVideoCount) || 5));
  const modeStr = state.batchOutputMode === "SEPARATE_FIVE" ? `${count} Terpisah` : "Komplit";
  const defaultSub = `MP4 ${state.aspectRatio}${state.animateImagesAsGif ? " + GIF" : ""} • ${modeStr} • ${state.economyMode ? "Hemat" : "API"}${!hasProAccess() ? " • PRO" : ""}`;
  document.getElementById("topAppSubtitle").textContent = cfg.appSubtitle || defaultSub;

  const genBtn = document.getElementById("topGenerateBtn");
  genBtn.disabled = state.isGenerating || isAccountDisabled();
  genBtn.textContent = state.isGenerating ? "⏳ Merakit..." : "✨ Generate";
}

function renderBanners() {
  const accBanner = document.getElementById("globalAccountBanner");
  const annBanner = document.getElementById("globalAnnouncementBanner");
  if (isAccountDisabled()) {
    accBanner.textContent = "Akun Anda sedang dinonaktifkan sementara oleh Admin.";
    accBanner.classList.remove("hidden");
    annBanner.classList.add("hidden");
  } else {
    accBanner.classList.add("hidden");
    if (state.appConfig.announcementText) {
      annBanner.textContent = state.appConfig.announcementText;
      annBanner.classList.remove("hidden");
    } else {
      annBanner.classList.add("hidden");
    }
  }
}

function renderPreviewCanvas() {
  const stage = document.getElementById("previewStage");
  const canvas = document.getElementById("previewCanvas");
  const videoEl = document.getElementById("previewVideoPlayer");
  const gifPill = document.getElementById("previewGifBadge");
  const captionEl = document.getElementById("captionOverlay");

  stage.classList.toggle("portrait", state.aspectRatio === "9:16");
  const template = TEMPLATES.find((t) => t.id === state.selectedTemplateId) || TEMPLATES[0];
  document.getElementById("previewMetaLabel").textContent = `${template.title} • ${state.aspectRatio}`;

  if (state.activeProject && state.activeProject.videoUrl) {
    canvas.classList.add("hidden");
    videoEl.classList.remove("hidden");
    if (videoEl.src !== state.activeProject.videoUrl) {
      videoEl.src = state.activeProject.videoUrl;
    }
  } else {
    videoEl.classList.add("hidden");
    canvas.classList.remove("hidden");
    const w = state.aspectRatio === "9:16" ? 405 : 720;
    const h = state.aspectRatio === "9:16" ? 720 : 405;
    if (canvas.width !== w || canvas.height !== h) {
      canvas.width = w;
      canvas.height = h;
    }
    const ctx = canvas.getContext("2d");
    const mood = inferMoodFromText(state.promptInput);
    const firstImgUrl = state.importedMedia[0]?.dataUrl;
    if (firstImgUrl) {
      loadImage(firstImgUrl).then((img) => {
        drawSceneFrame(ctx, w, h, template, { mood, narration: "" }, img, 0.3);
      }).catch(() => {});
    } else {
      drawSceneFrame(ctx, w, h, template, { mood, narration: "" }, null, 0.35);
    }
    gifPill.classList.toggle("hidden", !state.animateImagesAsGif);
    gifPill.textContent = `Versi GIF: ${moodBadgeText(mood)}`;
  }

  // Update interactive draggable caption overlay (visible when idle or editing text)
  const showOverlay = !state.activeProject || state.activeQuickTool === "TEXT";
  captionEl.classList.toggle("hidden", !showOverlay);
  captionEl.classList.toggle("editing", state.activeQuickTool === "TEXT");
  captionEl.className = `caption-overlay box-${state.captionBoxStyle}${showOverlay ? "" : " hidden"}${state.activeQuickTool === "TEXT" ? " editing" : ""}`;
  captionEl.style.left = `${(state.captionPosX * 100).toFixed(1)}%`;
  captionEl.style.top = `${(state.captionPosY * 100).toFixed(1)}%`;
  captionEl.style.fontSize = `${state.captionSize}px`;
  captionEl.style.color = state.captionColor;
  captionEl.style.fontWeight = state.captionTextShape === "BOLD" ? "800" : "600";
  captionEl.style.fontStyle = state.captionTextShape === "ITALIC" ? "italic" : "normal";
  captionEl.style.fontFamily = state.captionFont === "JetBrains Mono"
    ? "monospace"
    : state.captionFont === "Cinzel"
      ? "Georgia, serif"
      : "system-ui, sans-serif";

  let sample = state.scriptDraft?.scenes?.[0]?.narration || `${state.promptInput || "Kisah Sejarah"} — geser teks dengan jari Anda.`;
  if (state.captionTextShape === "UPPERCASE") sample = sample.toUpperCase();
  captionEl.textContent = sample;
}

function renderQuickToolbar() {
  const row = document.getElementById("quickToolbar");
  const disabled = new Set(state.appConfig.disabledQuickTools || []);
  row.innerHTML = "";
  QUICK_TOOLS.filter((t) => !disabled.has(t.id)).forEach((tool) => {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = `quick-tool-btn${state.activeQuickTool === tool.id ? " active" : ""}`;

    let badge = "";
    if (tool.id === "RATIO") badge = state.aspectRatio;
    else if (tool.id === "MUSIC") badge = MUSIC_MOODS.find((m) => m.id === state.musicMood)?.badge || "";
    else if (tool.id === "COUNT") badge = String(state.targetVideoCount);
    else if (tool.id === "OUTPUT") badge = state.batchOutputMode === "SEPARATE_FIVE" ? "Terpisah" : "Komplit";
    else if (tool.id === "GALLERY" && state.importedMedia.length > 0) badge = String(state.importedMedia.length);
    else if (tool.id === "VOICE" && state.selectedCustomVoiceId) badge = "Kustom";

    btn.innerHTML = `
      <span class="quick-tool-icon">${tool.icon}</span>
      <span class="quick-tool-label">${tool.label}</span>
      ${badge ? `<span class="quick-tool-badge">${badge}</span>` : ""}
    `;
    btn.onclick = () => {
      state.activeQuickTool = state.activeQuickTool === tool.id ? null : tool.id;
      renderQuickToolbar();
      renderQuickPanel();
      renderPreviewCanvas();
    };
    row.appendChild(btn);
  });
}

function renderQuickPanel() {
  const panel = document.getElementById("quickPanel");
  const tool = state.activeQuickTool;
  if (!tool) {
    panel.classList.add("hidden");
    panel.innerHTML = "";
    return;
  }
  panel.classList.remove("hidden");

  if (tool === "VOICE") {
    panel.innerHTML = `
      <div class="row-between card-row-between">
        <strong style="color:var(--primary);">🎙 Pilihan Suara Narator</strong>
        <label class="btn btn-emerald" style="min-height:32px;padding:4px 10px;cursor:pointer;">
          + Kirim Suara Sendiri
          <input type="file" id="uploadVoiceInput" accept="audio/*" class="hidden" />
        </label>
      </div>
      <div id="customVoicesChips" class="chips-row"></div>
      <div id="builtinVoicesRow" class="chips-row"></div>
    `;
    document.getElementById("uploadVoiceInput").onchange = async (e) => {
      const f = e.target.files?.[0];
      if (!f) return;
      const dataUrl = await readFileAsDataUrl(f);
      const entry = { id: uid(), label: f.name.replace(/\.[^.]+$/, "").slice(0, 26), dataUrl };
      state.customVoices.push(entry);
      state.selectedCustomVoiceId = entry.id;
      renderQuickToolbar();
      renderQuickPanel();
      showToast(`Suara "${entry.label}" siap dipakai untuk narasi!`);
    };

    const customWrap = document.getElementById("customVoicesChips");
    state.customVoices.forEach((cv) => {
      const active = state.selectedCustomVoiceId === cv.id;
      const b = document.createElement("button");
      b.className = `chip ${active ? "active" : "emerald"}`;
      b.textContent = `🎤 ${cv.label}`;
      b.onclick = () => {
        state.selectedCustomVoiceId = cv.id;
        new Audio(cv.dataUrl).play().catch(() => {});
        renderQuickToolbar();
        renderQuickPanel();
      };
      customWrap.appendChild(b);
    });

    const builtinWrap = document.getElementById("builtinVoicesRow");
    BUILTIN_VOICES.forEach((v) => {
      const active = !state.selectedCustomVoiceId && state.selectedVoiceId === v.id;
      const b = document.createElement("button");
      b.className = `chip${active ? " active" : ""}`;
      b.textContent = `${v.name} (${v.gender})`;
      b.onclick = () => {
        state.selectedCustomVoiceId = null;
        state.selectedVoiceId = v.id;
        previewVoiceSpeech(v);
        renderQuickToolbar();
        renderQuickPanel();
      };
      builtinWrap.appendChild(b);
    });
  } else if (tool === "RATIO") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">📐 Pilih Ukuran Video</strong>
      <div class="row-gap">
        <button class="btn flex-1 ${state.aspectRatio === "9:16" ? "btn-primary" : "btn-soft"}" id="pickRatio916">📱 9:16 Portrait (Reels / TikTok)</button>
        <button class="btn flex-1 ${state.aspectRatio === "16:9" ? "btn-primary" : "btn-soft"}" id="pickRatio169">🖥 16:9 Landscape (YouTube)</button>
      </div>
    `;
    document.getElementById("pickRatio916").onclick = () => { state.aspectRatio = "9:16"; renderAll(); };
    document.getElementById("pickRatio169").onclick = () => { state.aspectRatio = "16:9"; renderAll(); };
  } else if (tool === "MUSIC") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">🎵 Musik Latar Narasi</strong>
      <div class="chips-row" id="musicMoodChips"></div>
      <label class="field-label">Volume Musik: ${Math.round(state.musicVolume * 100)}%</label>
      <input type="range" id="musicVolSlider" min="5" max="70" value="${Math.round(state.musicVolume * 100)}" />
    `;
    const row = document.getElementById("musicMoodChips");
    MUSIC_MOODS.forEach((m) => {
      const b = document.createElement("button");
      b.className = `chip${state.musicMood === m.id ? " active" : ""}`;
      b.textContent = m.label;
      b.onclick = () => {
        state.musicMood = m.id;
        if (m.id !== "NONE") previewMusicTone(m.id);
        renderQuickToolbar();
        renderQuickPanel();
      };
      row.appendChild(b);
    });
    document.getElementById("musicVolSlider").oninput = (e) => {
      state.musicVolume = Number(e.target.value) / 100;
    };
  } else if (tool === "COUNT") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">🔢 Jumlah Video / Bagian (1–25)</strong>
      <div class="chips-row" id="countPresetsRow"></div>
      <input type="number" id="quickCountInput" min="1" max="25" value="${state.targetVideoCount}" />
    `;
    const row = document.getElementById("countPresetsRow");
    [1, 3, 5, 8, 10].forEach((n) => {
      const b = document.createElement("button");
      b.className = `chip${state.targetVideoCount === n ? " active" : ""}`;
      b.textContent = `${n} Video`;
      b.onclick = () => { state.targetVideoCount = n; state.scriptDraft = null; renderAll(); };
      row.appendChild(b);
    });
    document.getElementById("quickCountInput").oninput = (e) => {
      const v = Math.min(25, Math.max(1, parseInt(e.target.value || "5", 10) || 5));
      state.targetVideoCount = v;
      state.scriptDraft = null;
      renderQuickToolbar();
      renderTopBar();
    };
  } else if (tool === "OUTPUT") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">🎞 Mode Output Video</strong>
      <div class="row-gap">
        <button class="btn flex-1 ${state.batchOutputMode === "SEPARATE_FIVE" ? "btn-primary" : "btn-soft"}" id="pickOutSep">Video Terpisah (${state.targetVideoCount} File)</button>
        <button class="btn flex-1 ${state.batchOutputMode === "COMBINED_ONE" ? "btn-primary" : "btn-soft"}" id="pickOutCom">Video Komplit (1 File)</button>
      </div>
    `;
    document.getElementById("pickOutSep").onclick = () => { state.batchOutputMode = "SEPARATE_FIVE"; renderAll(); };
    document.getElementById("pickOutCom").onclick = () => { state.batchOutputMode = "COMBINED_ONE"; renderAll(); };
  } else if (tool === "TEXT") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">🔤 Gaya, Warna, Ukuran &amp; Posisi Teks</strong>
      <label class="field-label">Ukuran Teks: ${state.captionSize}px</label>
      <input type="range" id="captionSizeSlider" min="10" max="32" value="${state.captionSize}" />
      <div class="chips-row" id="captionShapeChips"></div>
      <div class="chips-row" id="captionBoxChips"></div>
      <div class="chips-row" id="captionColorChips"></div>
      <button class="btn btn-soft" id="resetCaptionPosBtn">↺ Reset Posisi Teks</button>
    `;
    document.getElementById("captionSizeSlider").oninput = (e) => {
      state.captionSize = Number(e.target.value);
      renderPreviewCanvas();
    };
    const shapeRow = document.getElementById("captionShapeChips");
    [["NORMAL", "Normal"], ["BOLD", "Tebal"], ["ITALIC", "Miring"], ["UPPERCASE", "Kapital"]].forEach(([id, lbl]) => {
      const b = document.createElement("button");
      b.className = `chip${state.captionTextShape === id ? " active" : ""}`;
      b.textContent = lbl;
      b.onclick = () => { state.captionTextShape = id; renderQuickPanel(); renderPreviewCanvas(); };
      shapeRow.appendChild(b);
    });
    const boxRow = document.getElementById("captionBoxChips");
    [["MINIMAL_SHADOW", "Tanpa Kotak"], ["HIGHLIGHT_GOLD", "Sorot Emas"], ["PILL_DARK", "Kotak Gelap"]].forEach(([id, lbl]) => {
      const b = document.createElement("button");
      b.className = `chip${state.captionBoxStyle === id ? " active" : ""}`;
      b.textContent = lbl;
      b.onclick = () => { state.captionBoxStyle = id; renderQuickPanel(); renderPreviewCanvas(); };
      boxRow.appendChild(b);
    });
    const colorRow = document.getElementById("captionColorChips");
    CAPTION_COLORS.forEach((hex) => {
      const b = document.createElement("button");
      b.className = "chip";
      b.style.background = hex;
      b.style.color = "#111";
      b.textContent = state.captionColor === hex ? "✓" : " ";
      b.style.width = "30px";
      b.onclick = () => { state.captionColor = hex; renderQuickPanel(); renderPreviewCanvas(); };
      colorRow.appendChild(b);
    });
    document.getElementById("resetCaptionPosBtn").onclick = () => {
      state.captionPosX = 0.5;
      state.captionPosY = 0.84;
      renderPreviewCanvas();
    };
  } else if (tool === "GALLERY") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">🖼 Foto / Kolase Pintar &amp; GIF Mood</strong>
      <div class="toggle-row">
        <span class="muted">Potong Otomatis Foto Kolase</span>
        <input type="checkbox" class="switch" id="autoSplitSwitch" ${state.autoSplitCollage ? "checked" : ""} />
      </div>
      <div class="toggle-row">
        <span class="muted">Aktifkan Versi GIF Sesuai Mood Cerita</span>
        <input type="checkbox" class="switch" id="gifMoodSwitch" ${state.animateImagesAsGif ? "checked" : ""} />
      </div>
      <div class="row-gap">
        <label class="btn btn-primary flex-1" style="cursor:pointer;">
          📤 Unggah Foto / Kolase
          <input type="file" id="uploadCollageInput" accept="image/*" multiple class="hidden" />
        </label>
        <button class="btn btn-emerald" id="sendPromptGeminiBtn">✨ Kirim ke Gemini</button>
      </div>
      <div class="media-thumb-grid" id="importedMediaGrid"></div>
    `;
    document.getElementById("autoSplitSwitch").onchange = (e) => { state.autoSplitCollage = e.target.checked; };
    document.getElementById("gifMoodSwitch").onchange = (e) => { state.animateImagesAsGif = e.target.checked; renderAll(); };
    document.getElementById("uploadCollageInput").onchange = async (e) => {
      const files = Array.from(e.target.files || []);
      for (const f of files) {
        const tiles = await autoSplitCollageFile(f);
        state.importedMedia.push(...tiles);
      }
      showToast(`${state.importedMedia.length} gambar adegan siap disesuaikan dengan alur cerita.`);
      renderAll();
    };
    document.getElementById("sendPromptGeminiBtn").onclick = async () => {
      const txt = `Buatkan ${state.targetVideoCount} gambar kartun 3D berwarna cerah natural bergaya ${state.selectedTemplateId} (rasio ${state.aspectRatio}, tanpa teks) untuk kisah: ${state.promptInput}`;
      try { await navigator.clipboard.writeText(txt); } catch {}
      window.open("https://gemini.google.com/app", "_blank", "noopener,noreferrer");
      showToast("Prompt dikirim & disalin! Tempel di Gemini, lalu unggah hasilnya ke Galeri.");
    };
    const grid = document.getElementById("importedMediaGrid");
    state.importedMedia.forEach((m) => {
      const div = document.createElement("div");
      div.className = "media-thumb-item";
      div.innerHTML = `<img src="${m.dataUrl}" alt="${m.name}" /><button class="media-thumb-remove" type="button">✕</button>`;
      div.querySelector("button").onclick = () => {
        state.importedMedia = state.importedMedia.filter((x) => x.id !== m.id);
        renderAll();
      };
      grid.appendChild(div);
    });
  } else if (tool === "TEMPLATE") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">🎨 Template Gaya Video</strong>
      <div class="chips-row" id="templateChoicesRow"></div>
    `;
    const disabled = new Set(state.appConfig.disabledTemplateIds || []);
    const visible = TEMPLATES.filter((t) => !disabled.has(t.id));
    const list = visible.length ? visible : TEMPLATES;
    const row = document.getElementById("templateChoicesRow");
    list.forEach((tpl) => {
      const b = document.createElement("button");
      b.className = `chip${state.selectedTemplateId === tpl.id ? " active" : ""}`;
      b.textContent = tpl.title;
      b.onclick = () => { state.selectedTemplateId = tpl.id; renderAll(); };
      row.appendChild(b);
    });
  }
}

function renderActiveResultBox() {
  const box = document.getElementById("activeResultBox");
  const switcher = document.getElementById("batchSwitcherRow");
  const dlAll = document.getElementById("downloadAllBatchBtn");

  if (!state.activeProject) {
    box.classList.add("hidden");
    return;
  }
  box.classList.remove("hidden");

  if (state.batchProjects.length > 1) {
    switcher.classList.remove("hidden");
    dlAll.classList.remove("hidden");
    dlAll.textContent = `⬇ Semua (${state.batchProjects.length})`;
    switcher.innerHTML = "";
    state.batchProjects.forEach((proj, idx) => {
      const b = document.createElement("button");
      b.className = `chip${state.activeProject?.id === proj.id ? " active" : ""}`;
      b.textContent = `Video ${idx + 1}`;
      b.onclick = () => {
        state.activeProject = proj;
        renderPreviewCanvas();
        renderActiveResultBox();
      };
      switcher.appendChild(b);
    });
  } else {
    switcher.classList.add("hidden");
    dlAll.classList.add("hidden");
  }
}

function renderPromptPresets() {
  const row = document.getElementById("promptPresetsRow");
  const presets = (state.appConfig.promptSuggestions && state.appConfig.promptSuggestions.length)
    ? state.appConfig.promptSuggestions
    : DEFAULT_APP_CONFIG.promptSuggestions;
  row.innerHTML = "";
  presets.forEach((p) => {
    const b = document.createElement("button");
    b.className = `chip${state.promptInput.toLowerCase() === p.toLowerCase() ? " active" : ""}`;
    b.textContent = p;
    b.onclick = () => {
      state.promptInput = p;
      document.getElementById("promptInput").value = p;
      state.scriptDraft = null;
      renderAll();
    };
    row.appendChild(b);
  });
}

function renderScriptDraft() {
  const box = document.getElementById("scriptDraftBox");
  if (!state.scriptDraft) {
    box.classList.add("hidden");
    return;
  }
  box.classList.remove("hidden");
  const narEl = document.getElementById("narrationInput");
  if (narEl.value !== state.scriptDraft.fullNarration) {
    narEl.value = state.scriptDraft.fullNarration;
  }
  const list = document.getElementById("sceneListPreview");
  list.innerHTML = "";
  state.scriptDraft.scenes.forEach((sc, idx) => {
    const item = document.createElement("div");
    item.className = "list-item";
    item.innerHTML = `
      <div class="card-row-between">
        <strong style="color:var(--primary);font-size:11px;">Adegan ${idx + 1}/${state.scriptDraft.scenes.length}</strong>
        <span class="status-pill locked">${moodBadgeText(sc.mood)}</span>
      </div>
      <div class="muted">${sc.narration}</div>
    `;
    list.appendChild(item);
  });
}

function renderCreditSummaries() {
  const total = state.creditKeys.filter((k) => k.active).reduce((s, k) => s + (Number(k.credits) || 0), 0);
  document.getElementById("studioCreditSummary").textContent = `💳 KREDIT: ${total} Kredit`;
  document.getElementById("settingsTotalCredits").textContent = `${total} Kredit`;

  const proBadge = document.getElementById("studioProBadge");
  if (isSuperAdmin()) {
    proBadge.textContent = "ADMIN PRO";
    proBadge.className = "status-pill pro";
  } else if (isAccountDisabled()) {
    proBadge.textContent = "NONAKTIF";
    proBadge.className = "status-pill disabled";
  } else if (hasProAccess()) {
    proBadge.textContent = "PRO AKTIF";
    proBadge.className = "status-pill pro";
  } else {
    proBadge.textContent = "PRO TERKUNCI";
    proBadge.className = "status-pill locked";
  }
}

function renderGalleryTab() {
  const container = document.getElementById("galleryListContainer");
  container.innerHTML = "";
  if (state.savedProjects.length === 0) {
    container.innerHTML = `
      <div class="card" style="align-items:center;text-align:center;padding:24px;">
        <div style="font-size:28px;">🎬</div>
        <div style="font-weight:700;">Galeri Video Masih Kosong</div>
        <div class="muted">Tekan <strong>Generate</strong> di bar atas untuk merakit video sejarah pertama Anda.</div>
      </div>
    `;
    return;
  }

  state.savedProjects.forEach((proj) => {
    const card = document.createElement("div");
    card.className = "card";
    card.innerHTML = `
      <div class="card-row-between">
        <div>
          <div style="font-weight:700;">${proj.title}</div>
          <div class="muted">${proj.aspectRatio} • ${(proj.durationMs / 1000).toFixed(0)}d</div>
        </div>
      </div>
      <div class="row-gap">
        <button class="btn btn-emerald flex-1 play-btn">▶ Putar</button>
        <button class="btn btn-primary flex-1 dl-mp4-btn">⬇ Unduh</button>
        <button class="btn btn-soft dl-gif-btn">GIF</button>
        <button class="btn btn-danger del-btn">🗑</button>
      </div>
    `;
    card.querySelector(".play-btn").onclick = () => {
      state.activeProject = proj;
      switchTab("video");
    };
    card.querySelector(".dl-mp4-btn").onclick = () => requestDownload("MP4", proj);
    card.querySelector(".dl-gif-btn").onclick = () => requestDownload("GIF", proj);
    card.querySelector(".del-btn").onclick = () => {
      state.savedProjects = state.savedProjects.filter((p) => p.id !== proj.id);
      if (state.activeProject?.id === proj.id) state.activeProject = null;
      renderAll();
    };
    container.appendChild(card);
  });
}

function renderSettingsAccountAndAdmin() {
  const user = state.currentUser;
  document.getElementById("accountDisplayName").textContent = user?.displayName || "Belum Masuk Google";
  document.getElementById("accountEmailText").textContent = user?.email || "Masuk akun Google untuk aktivasi Pro & kelola Admin.";
  document.getElementById("googleSignInBtn").classList.toggle("hidden", !!user);
  document.getElementById("googleSignOutBtn").classList.toggle("hidden", !user);

  const badge = document.getElementById("accountProStatusBadge");
  if (isSuperAdmin()) {
    badge.textContent = "ADMIN PRO";
    badge.className = "status-pill pro";
  } else if (isAccountDisabled()) {
    badge.textContent = "NONAKTIF";
    badge.className = "status-pill disabled";
  } else if (hasProAccess()) {
    badge.textContent = "PRO AKTIF";
    badge.className = "status-pill pro";
  } else {
    badge.textContent = "PRO TERKUNCI";
    badge.className = "status-pill locked";
  }

  // Admin Panel strictly visible ONLY for the 2 verified super-admin emails
  const adminCard = document.getElementById("adminSettingsCard");
  if (!isSuperAdmin()) {
    adminCard.classList.add("hidden");
  } else {
    adminCard.classList.remove("hidden");
    const cfg = state.appConfig;
    document.getElementById("adminIdentityLabel").textContent = `Admin terverifikasi (${user.email}) — bebas kunci Pro & bisa mengedit/menghapus apa saja serta ON/OFF anggota.`;
    document.getElementById("adminProGateSwitch").checked = cfg.proGateEnabled !== false;
    document.getElementById("adminAppTitleInput").value = cfg.appTitle || "";
    document.getElementById("adminAppSubtitleInput").value = cfg.appSubtitle || "";
    document.getElementById("adminAnnouncementInput").value = cfg.announcementText || "";
    document.getElementById("adminProBannerTitleInput").value = cfg.proBannerTitle || "";
    document.getElementById("adminProPriceInput").value = cfg.proPriceLabel || "";
    document.getElementById("adminProBenefitsInput").value = cfg.proBenefitsText || "";
    document.getElementById("adminQrisTitleInput").value = cfg.qrisTitle || "";

    const qrisWrap = document.getElementById("adminQrisThumbWrap");
    if (cfg.qrisImageBase64) {
      document.getElementById("adminQrisThumb").src = cfg.qrisImageBase64.startsWith("data:")
        ? cfg.qrisImageBase64
        : `data:image/jpeg;base64,${cfg.qrisImageBase64}`;
      qrisWrap.classList.remove("hidden");
    } else {
      qrisWrap.classList.add("hidden");
    }

    renderAdminPresetsEditable();
    renderAdminTemplatesAndToolsToggles();
    renderAdminMembersList();
  }

  renderPlatformAndKeys();
}

function renderAdminPresetsEditable() {
  const row = document.getElementById("adminPresetsEditableRow");
  row.innerHTML = "";
  state.adminEditablePresets.forEach((p, idx) => {
    const span = document.createElement("span");
    span.className = "chip emerald";
    span.style.display = "inline-flex";
    span.style.alignItems = "center";
    span.style.gap = "5px";
    span.innerHTML = `<span>${p}</span><button type="button" style="border:none;background:none;color:var(--danger);cursor:pointer;font-weight:800;">✕</button>`;
    span.querySelector("button").onclick = () => {
      state.adminEditablePresets.splice(idx, 1);
      renderAdminPresetsEditable();
    };
    row.appendChild(span);
  });
}

function renderAdminTemplatesAndToolsToggles() {
  const tplBox = document.getElementById("adminTemplatesToggleContainer");
  tplBox.innerHTML = "";
  TEMPLATES.forEach((tpl) => {
    const enabled = !state.adminDisabledTemplates.includes(tpl.id);
    const row = document.createElement("div");
    row.className = "toggle-row";
    row.innerHTML = `<span class="muted">${tpl.title}</span><input type="checkbox" class="switch" ${enabled ? "checked" : ""} />`;
    row.querySelector("input").onchange = (e) => {
      if (e.target.checked) {
        state.adminDisabledTemplates = state.adminDisabledTemplates.filter((id) => id !== tpl.id);
      } else if (state.adminDisabledTemplates.length < TEMPLATES.length - 1) {
        state.adminDisabledTemplates.push(tpl.id);
      } else {
        e.target.checked = true;
      }
    };
    tplBox.appendChild(row);
  });

  const toolsRow = document.getElementById("adminQuickToolsToggleRow");
  toolsRow.innerHTML = "";
  QUICK_TOOLS.forEach((t) => {
    const enabled = !state.adminDisabledQuickTools.includes(t.id);
    const b = document.createElement("button");
    b.className = `chip${enabled ? " emerald" : ""}`;
    b.textContent = `${t.label}: ${enabled ? "ON" : "OFF"}`;
    b.onclick = () => {
      if (enabled) state.adminDisabledQuickTools.push(t.id);
      else state.adminDisabledQuickTools = state.adminDisabledQuickTools.filter((id) => id !== t.id);
      renderAdminTemplatesAndToolsToggles();
    };
    toolsRow.appendChild(b);
  });
}

function renderAdminMembersList() {
  const listEl = document.getElementById("adminMembersListContainer");
  listEl.innerHTML = "";
  if (!state.adminMembers.length) {
    listEl.innerHTML = `<div class="muted">Belum ada anggota terdaftar selain admin.</div>`;
    return;
  }
  state.adminMembers.forEach((m) => {
    const protectedAdmin = isSuperAdminEmail(m.email);
    const div = document.createElement("div");
    div.className = "list-item";
    div.style.background = "var(--bg)";
    div.innerHTML = `
      <div class="card-row-between">
        <div>
          <div style="font-weight:700;">${m.displayName || m.email}</div>
          <div class="muted">${m.email}${m.note ? ` • ${m.note}` : ""}</div>
        </div>
        ${protectedAdmin
          ? `<span class="status-pill pro">ADMIN PRO</span>`
          : `<button class="btn btn-danger del-member-btn" style="min-height:30px;padding:4px 8px;">🗑</button>`}
      </div>
      ${protectedAdmin ? "" : `
        <div class="toggle-row">
          <label class="muted">Pro: ${m.proActive ? "ON" : "OFF"} <input type="checkbox" class="switch pro-sw" ${m.proActive ? "checked" : ""} /></label>
          <label class="muted">Akun: ${m.accountEnabled !== false ? "ON" : "OFF"} <input type="checkbox" class="switch en-sw" ${m.accountEnabled !== false ? "checked" : ""} /></label>
        </div>
      `}
    `;
    if (!protectedAdmin) {
      div.querySelector(".del-member-btn").onclick = async () => {
        if (!db) return;
        await deleteDoc(doc(db, "members", m.id));
        showToast(`Anggota ${m.email} dihapus.`);
      };
      div.querySelector(".pro-sw").onchange = async (e) => {
        if (!db) return;
        await updateDoc(doc(db, "members", m.id), { proActive: e.target.checked, updatedAt: serverTimestamp() });
        showToast(`Pro ${m.email}: ${e.target.checked ? "AKTIF" : "NONAKTIF"}`);
      };
      div.querySelector(".en-sw").onchange = async (e) => {
        if (!db) return;
        await updateDoc(doc(db, "members", m.id), { accountEnabled: e.target.checked, updatedAt: serverTimestamp() });
        showToast(`Akun ${m.email}: ${e.target.checked ? "ON" : "OFF"}`);
      };
    }
    listEl.appendChild(div);
  });
}

function renderPlatformAndKeys() {
  const pRow = document.getElementById("platformSelectChips");
  pRow.innerHTML = "";
  [{ id: "AUTO", label: "Auto-Deteksi" }, ...PLATFORMS].forEach((p) => {
    const b = document.createElement("button");
    b.className = `chip${state.selectedPlatformFilter === p.id ? " active" : ""}`;
    b.textContent = p.label;
    b.onclick = () => { state.selectedPlatformFilter = p.id; renderPlatformAndKeys(); };
    pRow.appendChild(b);
  });

  const keysEl = document.getElementById("savedKeysListContainer");
  keysEl.innerHTML = "";
  state.creditKeys.forEach((k) => {
    const item = document.createElement("div");
    item.className = "list-item";
    item.innerHTML = `
      <div class="card-row-between">
        <div>
          <div style="font-weight:700;">${k.platform} • ${k.masked}</div>
          <div class="muted">${k.credits} Kredit</div>
        </div>
        <div class="row-gap">
          <input type="checkbox" class="switch" ${k.active ? "checked" : ""} />
          <button class="btn btn-danger" style="min-height:30px;padding:4px 8px;">🗑</button>
        </div>
      </div>
    `;
    item.querySelector("input").onchange = (e) => {
      k.active = e.target.checked;
      saveLocal("kl_credit_keys", state.creditKeys);
      renderCreditSummaries();
    };
    item.querySelector("button").onclick = () => {
      state.creditKeys = state.creditKeys.filter((x) => x.id !== k.id);
      saveLocal("kl_credit_keys", state.creditKeys);
      renderAll();
    };
    keysEl.appendChild(item);
  });
}

function switchTab(tab) {
  state.activeTab = tab;
  document.getElementById("tabVideo").classList.toggle("active", tab === "video");
  document.getElementById("tabGallery").classList.toggle("active", tab === "gallery");
  document.getElementById("tabSettings").classList.toggle("active", tab === "settings");
  document.querySelectorAll(".nav-btn").forEach((btn) => {
    btn.classList.toggle("active", btn.dataset.tab === tab);
  });
}

// =========================================================================
// Touch / Pointer Drag for Narration Caption on Preview Stage
// =========================================================================
function initCaptionDragGesture() {
  const stage = document.getElementById("previewStage");
  const overlay = document.getElementById("captionOverlay");
  let dragging = false;
  let pinchStartDist = 0;
  let pinchStartSize = state.captionSize;

  overlay.addEventListener("pointerdown", (e) => {
    dragging = true;
    try { overlay.setPointerCapture(e.pointerId); } catch {}
    e.stopPropagation();
  });

  overlay.addEventListener("pointermove", (e) => {
    if (!dragging || pinchStartDist > 0) return;
    const rect = stage.getBoundingClientRect();
    const nx = Math.min(0.92, Math.max(0.08, (e.clientX - rect.left) / rect.width));
    const ny = Math.min(0.92, Math.max(0.08, (e.clientY - rect.top) / rect.height));
    state.captionPosX = nx;
    state.captionPosY = ny;
    overlay.style.left = `${(nx * 100).toFixed(1)}%`;
    overlay.style.top = `${(ny * 100).toFixed(1)}%`;
  });

  overlay.addEventListener("pointerup", () => {
    dragging = false;
  });

  // 2-finger pinch resize on stage/caption
  const touchDist = (t1, t2) => Math.hypot(t2.clientX - t1.clientX, t2.clientY - t1.clientY);
  stage.addEventListener("touchstart", (e) => {
    if (e.touches.length === 2) {
      dragging = false;
      pinchStartDist = touchDist(e.touches[0], e.touches[1]);
      pinchStartSize = state.captionSize;
    }
  }, { passive: true });

  stage.addEventListener("touchmove", (e) => {
    if (e.touches.length === 2 && pinchStartDist > 0) {
      e.preventDefault();
      const ratio = touchDist(e.touches[0], e.touches[1]) / pinchStartDist;
      const nextSize = Math.round(Math.min(34, Math.max(10, pinchStartSize * ratio)));
      if (nextSize !== state.captionSize) {
        state.captionSize = nextSize;
        overlay.style.fontSize = `${nextSize}px`;
        const slider = document.getElementById("captionSizeSlider");
        if (slider) slider.value = String(nextSize);
      }
    }
  }, { passive: false });

  stage.addEventListener("touchend", () => {
    pinchStartDist = 0;
  }, { passive: true });
}

// =========================================================================
// Admin Firestore Actions
// =========================================================================
async function saveAdminConfigToFirestore(overridePartial = {}) {
  if (!db || !isSuperAdmin()) {
    showToast("Hanya akun admin terverifikasi yang dapat menyimpan pengaturan admin.");
    return;
  }
  const payload = {
    proGateEnabled: document.getElementById("adminProGateSwitch").checked,
    appTitle: (document.getElementById("adminAppTitleInput").value || "Studio Video Sejarah").trim().slice(0, 80),
    appSubtitle: (document.getElementById("adminAppSubtitleInput").value || "").trim().slice(0, 160),
    announcementText: (document.getElementById("adminAnnouncementInput").value || "").trim().slice(0, 300),
    proBannerTitle: (document.getElementById("adminProBannerTitleInput").value || "Akses Pro KisahLayar").trim().slice(0, 80),
    proPriceLabel: (document.getElementById("adminProPriceInput").value || "Aktivasi Pro untuk Mengunduh Video & GIF").trim().slice(0, 120),
    proBenefitsText: (document.getElementById("adminProBenefitsInput").value || "").trim().slice(0, 300),
    qrisTitle: (document.getElementById("adminQrisTitleInput").value || "Scan QRIS untuk Aktivasi Pro").trim().slice(0, 100),
    qrisImageBase64: state.appConfig.qrisImageBase64 || "",
    promptSuggestions: state.adminEditablePresets.slice(0, 30),
    disabledTemplateIds: state.adminDisabledTemplates.slice(0, 10),
    disabledQuickTools: state.adminDisabledQuickTools.slice(0, 15),
    updatedByEmail: normalizeEmail(state.currentUser.email),
    updatedAt: serverTimestamp(),
    ...overridePartial,
  };

  try {
    const ref = doc(db, "app_config", "studio");
    const snap = await getDoc(ref);
    if (snap.exists()) {
      await updateDoc(ref, payload);
    } else {
      await setDoc(ref, { ...payload, createdAt: serverTimestamp() });
    }
    showToast("Pengaturan admin disimpan & langsung berlaku.");
  } catch (err) {
    showToast("Gagal menyimpan pengaturan admin: " + (err?.message || ""));
  }
}

// =========================================================================
// Event Wiring & Bootstrap
// =========================================================================
function bindEvents() {
  document.querySelectorAll(".nav-btn").forEach((btn) => {
    btn.onclick = () => switchTab(btn.dataset.tab);
  });

  document.getElementById("topGenerateBtn").onclick = generateVideosNow;
  document.getElementById("assistScriptBtn").onclick = () => {
    const prompt = document.getElementById("promptInput").value.trim() || "Malin Kundang";
    state.promptInput = prompt;
    state.scriptDraft = buildStoryDraft(prompt, state.targetVideoCount);
    renderScriptDraft();
    renderPreviewCanvas();
    showToast(`Naskah ${state.scriptDraft.scenes.length} adegan berhasil dibuat!`);
  };

  document.getElementById("promptInput").oninput = (e) => {
    state.promptInput = e.target.value;
    renderPreviewCanvas();
  };

  document.getElementById("narrationInput").oninput = (e) => {
    if (state.scriptDraft) state.scriptDraft.fullNarration = e.target.value;
  };

  document.getElementById("downloadVideoBtn").onclick = () => requestDownload("MP4", state.activeProject);
  document.getElementById("downloadGifBtn").onclick = () => requestDownload("GIF", state.activeProject);
  document.getElementById("downloadAllBatchBtn").onclick = () => requestDownload("BATCH", state.batchProjects);

  document.getElementById("studioGoSettingsBtn").onclick = () => switchTab("settings");
  document.getElementById("galleryNewVideoBtn").onclick = () => switchTab("video");
  document.getElementById("studioCheckCreditsBtn").onclick = () => {
    renderCreditSummaries();
    showToast("Saldo kredit gabungan diperbarui.");
  };
  document.getElementById("settingsRefreshCreditsBtn").onclick = () => {
    renderCreditSummaries();
    showToast("Saldo kredit gabungan diperbarui.");
  };

  document.getElementById("economyModeSwitch").onchange = (e) => {
    state.economyMode = e.target.checked;
    renderTopBar();
  };

  document.getElementById("addUnifiedKeysBtn").onclick = () => {
    const raw = (document.getElementById("unifiedApiKeysInput").value || "").trim();
    if (!raw) {
      showToast("Tempel minimal 1 API Key terlebih dahulu.");
      return;
    }
    const lines = raw.split(/[\n,;]+/).map((s) => s.trim()).filter(Boolean);
    lines.forEach((line) => {
      let plat = state.selectedPlatformFilter === "AUTO" ? "Kie.ai" : state.selectedPlatformFilter;
      if (state.selectedPlatformFilter === "AUTO") {
        if (line.startsWith("sk-")) plat = "OpenAI";
        else if (line.toLowerCase().includes("eleven")) plat = "ElevenLabs";
        else if (line.toLowerCase().includes("vido")) plat = "VidoGrid";
      }
      state.creditKeys.push({
        id: uid(),
        platform: plat,
        masked: line.length > 8 ? `${line.slice(0, 4)}••••${line.slice(-4)}` : "••••",
        credits: 50,
        active: true,
      });
    });
    saveLocal("kl_credit_keys", state.creditKeys);
    document.getElementById("unifiedApiKeysInput").value = "";
    renderAll();
    showToast(`${lines.length} kunci ditambahkan & kredit otomatis digabung.`);
  };

  document.getElementById("googleSignInBtn").onclick = handleGoogleSignIn;
  document.getElementById("googleSignOutBtn").onclick = handleGoogleSignOut;

  // QRIS Popup Events
  document.getElementById("qrisCloseBtn").onclick = closeQrisModal;
  document.getElementById("qrisModal").onclick = (e) => {
    if (e.target.id === "qrisModal") closeQrisModal();
  };
  document.getElementById("qrisProofFileInput").onchange = async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    state.qrisProofImageFile = f;
    document.getElementById("qrisProofImageThumb").src = await readFileAsDataUrl(f);
    document.getElementById("qrisProofImagePreviewRow").classList.remove("hidden");
  };
  document.getElementById("qrisRemoveProofImgBtn").onclick = () => {
    state.qrisProofImageFile = null;
    document.getElementById("qrisProofImagePreviewRow").classList.add("hidden");
  };
  document.getElementById("qrisSendProofBtn").onclick = sendPaymentProofToHiddenWhatsApp;
  document.getElementById("qrisRetryDownloadBtn").onclick = () => {
    if (!hasProAccess()) {
      showToast("Status Pro belum aktif. Kirim bukti pembayaran terlebih dahulu lalu tunggu konfirmasi admin.");
      return;
    }
    const act = state.pendingDownloadAction;
    closeQrisModal();
    if (act) executeDownloadAction(act.targetType, act.payload);
  };

  // Admin Panel Events
  document.getElementById("adminProGateSwitch").onchange = (e) => {
    saveAdminConfigToFirestore({ proGateEnabled: e.target.checked });
  };
  document.getElementById("adminPreviewQrisBtn").onclick = () => {
    state.pendingDownloadAction = null;
    state.isAdminQrisPreview = true;
    openQrisModal();
  };
  document.getElementById("adminQrisUploadInput").onchange = async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    const rawUrl = await readFileAsDataUrl(f);
    const img = await loadImage(rawUrl);
    const maxDim = 480;
    const scale = Math.min(1, maxDim / Math.max(img.width, img.height));
    const c = document.createElement("canvas");
    c.width = Math.round(img.width * scale);
    c.height = Math.round(img.height * scale);
    c.getContext("2d").drawImage(img, 0, 0, c.width, c.height);
    const compactDataUrl = c.toDataURL("image/jpeg", 0.8);
    const rawBase64 = compactDataUrl.split(",")[1] || "";
    state.appConfig.qrisImageBase64 = rawBase64;
    await saveAdminConfigToFirestore({ qrisImageBase64: rawBase64 });
    renderSettingsAccountAndAdmin();
  };
  document.getElementById("adminClearQrisBtn").onclick = async () => {
    state.appConfig.qrisImageBase64 = "";
    await saveAdminConfigToFirestore({ qrisImageBase64: "" });
    renderSettingsAccountAndAdmin();
  };
  document.getElementById("adminAddPresetBtn").onclick = () => {
    const val = (document.getElementById("adminNewPresetInput").value || "").trim();
    if (val && !state.adminEditablePresets.includes(val)) {
      state.adminEditablePresets.push(val);
      document.getElementById("adminNewPresetInput").value = "";
      renderAdminPresetsEditable();
    }
  };
  document.getElementById("adminSaveConfigBtn").onclick = () => saveAdminConfigToFirestore();
  document.getElementById("adminResetConfigBtn").onclick = async () => {
    if (!db || !isSuperAdmin()) return;
    await deleteDoc(doc(db, "app_config", "studio"));
    showToast("Konfigurasi aplikasi dikembalikan ke setelan awal.");
  };
  document.getElementById("adminAddMemberBtn").onclick = async () => {
    if (!db || !isSuperAdmin()) return;
    const email = normalizeEmail(document.getElementById("adminMemberEmailInput").value);
    if (!email.includes("@")) {
      showToast("Masukkan email Google anggota yang valid.");
      return;
    }
    const name = (document.getElementById("adminMemberNameInput").value || email.split("@")[0]).trim();
    const note = (document.getElementById("adminMemberNoteInput").value || "").trim();
    const proActive = document.getElementById("adminMemberProInput").checked;
    const accountEnabled = document.getElementById("adminMemberEnabledInput").checked;
    const docId = "invite_" + email.replace(/[^a-z0-9]/g, "_").slice(0, 80);
    await setDoc(doc(db, "members", docId), {
      userId: "",
      email,
      displayName: name,
      proActive: isSuperAdminEmail(email) ? true : proActive,
      accountEnabled: isSuperAdminEmail(email) ? true : accountEnabled,
      note,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    document.getElementById("adminMemberEmailInput").value = "";
    document.getElementById("adminMemberNameInput").value = "";
    document.getElementById("adminMemberNoteInput").value = "";
    showToast(`Anggota ${email} disimpan.`);
  };
}

initCaptionDragGesture();
bindEvents();
initFirebase();
renderAll();
