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
  { id: "NARATOR_WIBAWA", name: "Dalang Wibawa", gender: "Laki-laki", preferMale: true, pitch: 0.72, rate: 0.92 },
  { id: "PERAWI_LEMBUT", name: "Perawi Lembut", gender: "Perempuan", preferMale: false, pitch: 1.24, rate: 0.96 },
  { id: "SEJARAWAN_TEGAS", name: "Sejarawan Tegas", gender: "Laki-laki", preferMale: true, pitch: 0.66, rate: 1.03 },
  { id: "PUTRI_CERITA", name: "Putri Cerita", gender: "Perempuan", preferMale: false, pitch: 1.38, rate: 1.02 },
];

const BUNDLED_CUSTOM_VOICES = [
  { id: "bundled_suaraku_utama", label: "Suara Kang Bas (Utama)", dataUrl: "./assets/voices/suaraku_utama.mp3", preferMale: true, pitch: 0.80, rate: 0.97, medianF0Hz: 150, fallbackElevenId: "TxGEqnHWrfWFTfGW9XjX", bundled: true },
  { id: "bundled_suaramu_hangat", label: "Suara Kang Bas (Hangat)", dataUrl: "./assets/voices/suaramu_hangat.mp3", preferMale: true, pitch: 0.86, rate: 0.94, medianF0Hz: 132, fallbackElevenId: "ErXwobaYiN019PkySvjV", bundled: true },
  { id: "bundled_suarami_mantap", label: "Suara Kang Bas (Mantap)", dataUrl: "./assets/voices/suarami_mantap.mp3", preferMale: true, pitch: 0.72, rate: 0.99, medianF0Hz: 122, fallbackElevenId: "pNInz6obpgDQGcFmaJgB", bundled: true },
  { id: "bundled_susrasu_wibawa", label: "Suara Kang Bas (Wibawa)", dataUrl: "./assets/voices/susrasu_wibawa.mp3", preferMale: true, pitch: 0.66, rate: 0.91, medianF0Hz: 118, fallbackElevenId: "onwK4e9ZLuTAKqWW03F9", bundled: true },
  { id: "bundled_suara_sambutan", label: "Suara Sambutan Kang Bas", dataUrl: "./assets/voices/suara_sambutan.mp3", preferMale: false, pitch: 1.24, rate: 0.97, medianF0Hz: 239, fallbackElevenId: "21m00Tcm4TlvDq8ikWAM", bundled: true },
  { id: "bundled_perawi_griyo", label: "Perawi Griyo Kang Bas", dataUrl: "./assets/voices/perawi_griyo.mp3", preferMale: false, pitch: 1.20, rate: 0.95, medianF0Hz: 213, fallbackElevenId: "ThT5KcBeYPX3keUQqHPh", bundled: true },
  { id: "bundled_salma_1", label: "Salma 1 (Ramah)", dataUrl: "./assets/voices/salma_1.mp3", preferMale: false, pitch: 1.38, rate: 1.0, medianF0Hz: 280, fallbackElevenId: "EXAVITQu4vr4xnSDxMaL", bundled: true },
  { id: "bundled_salma_2", label: "Salma 2 (Ceria)", dataUrl: "./assets/voices/salma_2.mp3", preferMale: false, pitch: 1.46, rate: 1.05, medianF0Hz: 281, fallbackElevenId: "jBpfuIE2acCO8z3wKNLl", bundled: true },
  { id: "bundled_salma_3", label: "Salma 3 (Lembut)", dataUrl: "./assets/voices/salma_3.mp3", preferMale: false, pitch: 1.32, rate: 0.93, medianF0Hz: 280, fallbackElevenId: "MF3mGyEYCl7XYWbV9V6O", bundled: true },
  { id: "bundled_suaraku_studio_1", label: "Suaraku Studio 1", dataUrl: "./assets/voices/suaraku_studio_1.wav", preferMale: true, pitch: 0.76, rate: 0.98, medianF0Hz: 125, fallbackElevenId: "yoZ06aMxZJJ28mfd3POQ", bundled: true },
  { id: "bundled_suaraku_studio_2", label: "Suaraku Studio 2", dataUrl: "./assets/voices/suaraku_studio_2.wav", preferMale: true, pitch: 0.82, rate: 0.96, medianF0Hz: 128, fallbackElevenId: "VR6AewLTigWG4xSOukaG", bundled: true },
  { id: "bundled_suaraku_studio_3", label: "Suaraku Studio 3", dataUrl: "./assets/voices/suaraku_studio_3.wav", preferMale: true, pitch: 0.70, rate: 0.93, medianF0Hz: 124, fallbackElevenId: "ODq5zmih8GrVes37Dizd", bundled: true },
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

const CAPTION_COLORS = [
  { hex: "#FFF7E6", label: "Gading" },
  { hex: "#FFFFFF", label: "Putih" },
  { hex: "#000000", label: "Hitam" },
  { hex: "#222222", label: "Abu Gelap" },
  { hex: "#FFD54F", label: "Emas" },
  { hex: "#FF8A65", label: "Senja" },
  { hex: "#FF5252", label: "Merah" },
  { hex: "#FF80AB", label: "Coral" },
  { hex: "#2FD383", label: "Hijau" },
  { hex: "#4FC3F7", label: "Biru" },
  { hex: "#B388FF", label: "Ungu" },
];
const CLONED_ELEVEN_KEY_STORE = "kl_cloned_eleven_ids";
const SAVED_CAPTION_STYLE = loadLocal("kl_caption_style", {});
const SAVED_CLONED_ELEVEN_IDS = loadLocal(CLONED_ELEVEN_KEY_STORE, {});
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
  proGateEnabled: false,
  appTitle: "Studio Video Sejarah",
  appSubtitle: "",
  announcementText: "",
  proBannerTitle: "Akses Gratis KisahLayar",
  proPriceLabel: "Semua fitur sementara gratis untuk pengguna login",
  proBenefitsText: "Unduh Video & GIF tanpa batas, semua rasio layar, suara kustom, & musik narasi.",
  qrisTitle: "Akses Studio Gratis",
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

const SAVED_UPLOADED_VOICES = loadLocal("kl_uploaded_custom_voices", []);

const state = {
  activeTab: "video",
  activeQuickTool: null,
  promptInput: "Malin Kundang",
  selectedTemplateId: "sinematik",
  selectedVoiceId: loadLocal("kl_selected_voice_id", "NARATOR_WIBAWA"),
  selectedCustomVoiceId: loadLocal("kl_selected_custom_voice_id", "bundled_suaraku_utama"),
  customVoices: [
    ...(Array.isArray(SAVED_UPLOADED_VOICES) ? SAVED_UPLOADED_VOICES.filter((v) => v && v.id && v.dataUrl && !v.bundled) : []),
    ...BUNDLED_CUSTOM_VOICES.map((v) => ({
      ...v,
      elevenLabsVoiceId: SAVED_CLONED_ELEVEN_IDS[v.id] || v.elevenLabsVoiceId || null,
    })),
  ], // { id, label, dataUrl, preferMale, pitch, rate, medianF0Hz, fallbackElevenId }
  aspectRatio: "16:9",
  animateImagesAsGif: true,
  musicMood: "AUTO",
  musicVolume: 0.28,
  targetVideoCount: 5,
  batchOutputMode: "COMBINED_ONE", // COMBINED_ONE | SEPARATE_FIVE
  captionFont: SAVED_CAPTION_STYLE.font || "Cinzel",
  captionTextShape: SAVED_CAPTION_STYLE.textShape || "NORMAL", // NORMAL | BOLD | ITALIC | UPPERCASE
  captionColor: SAVED_CAPTION_STYLE.color || "#FFF7E6",
  captionSize: Math.min(32, Math.max(10, Number(SAVED_CAPTION_STYLE.size) || 18)),
  captionBoxStyle: SAVED_CAPTION_STYLE.boxStyle || "MINIMAL_SHADOW",
  captionPosX: Math.min(0.98, Math.max(0.02, Number(SAVED_CAPTION_STYLE.posX ?? 0.5))),
  captionPosY: Math.min(0.98, Math.max(0.02, Number(SAVED_CAPTION_STYLE.posY ?? 0.84))),
  autoSplitCollage: true,
  importedMedia: [], // { id, name, dataUrl, moodHint }
  parsedPromptParts: [], // { index, text, mood, isSelected }
  lastParsedPromptRaw: "",
  previewPanelIdx: 0,
  scriptDraft: null,
  isGenerating: false,
  economyMode: true,
  creditKeys: loadLocal("kl_credit_keys", []),
  lastTtsDiagMessage: "",
  selectedPlatformFilter: "AUTO",

  // Gallery & Active Output
  batchProjects: [],
  activeProject: null,
  savedProjects: [], // { id, title, prompt, templateId, aspectRatio, durationMs, videoUrl, videoBlob, gifUrl, gifBlob, createdAt }

  // Auth & Admin
  currentUser: null,
  appConfig: { ...DEFAULT_APP_CONFIG, ...loadLocal("kl_cached_app_config", {}) },
  memberRecords: [],
  adminMembers: [],
  adminEditablePresets: [...DEFAULT_APP_CONFIG.promptSuggestions],
  adminDisabledTemplates: [],
  adminDisabledQuickTools: [],
};

let db = null;
let auth = null;
let unsubConfig = null;
let unsubSelfMembers = null;
let unsubAdminMembers = null;
let unsubUserVideos = null;
let previewAnimFrame = 0;
let previewDrawSeq = 0;
let cachedSpeechVoices = [];
let activeResumeUserId = null;

function getAspectDimensions(ratio) {
  switch (ratio) {
    case "9:16":
      return { stageClass: "portrait", previewW: 405, previewH: 720, renderW: 540, renderH: 960 };
    case "4:5":
      return { stageClass: "fb-feed", previewW: 480, previewH: 600, renderW: 720, renderH: 900 };
    case "1:1":
      return { stageClass: "square", previewW: 480, previewH: 480, renderW: 720, renderH: 720 };
    default:
      return { stageClass: "", previewW: 720, previewH: 405, renderW: 960, renderH: 540 };
  }
}

// =========================================================================
// IndexedDB Persistence (Account-Scoped Projects, Blobs & Resumable Jobs)
// =========================================================================
function openKisahWebDb() {
  return new Promise((resolve, reject) => {
    if (!("indexedDB" in window)) {
      reject(new Error("IndexedDB unavailable"));
      return;
    }
    const req = indexedDB.open("KisahLayarWebDB", 1);
    req.onupgradeneeded = () => {
      const idb = req.result;
      if (!idb.objectStoreNames.contains("projects")) {
        const pStore = idb.createObjectStore("projects", { keyPath: "id" });
        pStore.createIndex("byUser", "userId", { unique: false });
      }
      if (!idb.objectStoreNames.contains("jobs")) {
        const jStore = idb.createObjectStore("jobs", { keyPath: "jobId" });
        jStore.createIndex("byUser", "userId", { unique: false });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error || new Error("IndexedDB open error"));
  });
}

async function idbSaveProject(userId, proj) {
  if (!userId || !proj?.id) return;
  try {
    const idb = await openKisahWebDb();
    await new Promise((resolve, reject) => {
      const tx = idb.transaction("projects", "readwrite");
      const store = tx.objectStore("projects");
      const cleanRecord = {
        id: proj.id,
        userId,
        firestoreDocId: proj.firestoreDocId || proj.id,
        title: proj.title || "Kisah Sejarah",
        prompt: proj.prompt || "",
        templateId: proj.templateId || "sinematik",
        aspectRatio: proj.aspectRatio || "16:9",
        durationMs: Number(proj.durationMs) || 8000,
        sceneMs: Number(proj.sceneMs) || 4000,
        sceneDurationsMs: Array.isArray(proj.sceneDurationsMs) ? proj.sceneDurationsMs : [],
        scenes: Array.isArray(proj.scenes) ? proj.scenes : [],
        voiceProfile: proj.voiceProfile
          ? {
              isCustom: !!proj.voiceProfile.isCustom,
              id: proj.voiceProfile.id || "",
              label: proj.voiceProfile.label || "Narator",
              dataUrl: proj.voiceProfile.dataUrl || null,
              preferMale: proj.voiceProfile.preferMale !== false,
              pitch: Number(proj.voiceProfile.pitch) || 1.0,
              rate: Number(proj.voiceProfile.rate) || 0.98,
              medianF0Hz: Number(proj.voiceProfile.medianF0Hz) || 145,
              elevenLabsVoiceId: proj.voiceProfile.elevenLabsVoiceId || null,
            }
          : null,
        hasBakedVoiceAudio: !!proj.hasBakedVoiceAudio,
        videoBlob: proj.videoBlob instanceof Blob ? proj.videoBlob : null,
        gifBlob: proj.gifBlob instanceof Blob ? proj.gifBlob : null,
        createdAt: Number(proj.createdAt) || Date.now(),
      };
      store.put(cleanRecord);
      tx.oncomplete = () => {
        idb.close();
        resolve();
      };
      tx.onerror = () => {
        idb.close();
        reject(tx.error);
      };
    });
  } catch (e) {
    console.warn("idbSaveProject failed:", e?.message);
  }
}

async function idbLoadProjectsForUser(userId) {
  if (!userId) return [];
  try {
    const idb = await openKisahWebDb();
    return await new Promise((resolve) => {
      const tx = idb.transaction("projects", "readonly");
      const idx = tx.objectStore("projects").index("byUser");
      const req = idx.getAll(userId);
      req.onsuccess = () => {
        idb.close();
        const rows = (req.result || []).sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
        const hydrated = rows.map((row) => ({
          ...row,
          videoUrl: row.videoBlob instanceof Blob ? URL.createObjectURL(row.videoBlob) : (row.videoUrl || ""),
          gifUrl: row.gifBlob instanceof Blob ? URL.createObjectURL(row.gifBlob) : (row.gifUrl || ""),
        }));
        resolve(hydrated);
      };
      req.onerror = () => {
        idb.close();
        resolve([]);
      };
    });
  } catch {
    return [];
  }
}

async function idbDeleteProject(id) {
  if (!id) return;
  try {
    const idb = await openKisahWebDb();
    await new Promise((resolve) => {
      const tx = idb.transaction("projects", "readwrite");
      tx.objectStore("projects").delete(id);
      tx.oncomplete = () => {
        idb.close();
        resolve();
      };
      tx.onerror = () => {
        idb.close();
        resolve();
      };
    });
  } catch {}
}

async function idbSaveJob(jobRecord) {
  if (!jobRecord?.jobId || !jobRecord?.userId) return;
  try {
    const idb = await openKisahWebDb();
    await new Promise((resolve) => {
      const tx = idb.transaction("jobs", "readwrite");
      tx.objectStore("jobs").put({ ...jobRecord, updatedAt: Date.now() });
      tx.oncomplete = () => {
        idb.close();
        resolve();
      };
      tx.onerror = () => {
        idb.close();
        resolve();
      };
    });
  } catch {}
}

async function idbLoadPendingJobsForUser(userId) {
  if (!userId) return [];
  try {
    const idb = await openKisahWebDb();
    return await new Promise((resolve) => {
      const tx = idb.transaction("jobs", "readonly");
      const idx = tx.objectStore("jobs").index("byUser");
      const req = idx.getAll(userId);
      req.onsuccess = () => {
        idb.close();
        const rows = (req.result || [])
          .filter((j) => j.status === "RUNNING")
          .sort((a, b) => (a.createdAt || 0) - (b.createdAt || 0));
        resolve(rows);
      };
      req.onerror = () => {
        idb.close();
        resolve([]);
      };
    });
  } catch {
    return [];
  }
}

async function idbDeleteJob(jobId) {
  if (!jobId) return;
  try {
    const idb = await openKisahWebDb();
    await new Promise((resolve) => {
      const tx = idb.transaction("jobs", "readwrite");
      tx.objectStore("jobs").delete(jobId);
      tx.oncomplete = () => {
        idb.close();
        resolve();
      };
      tx.onerror = () => {
        idb.close();
        resolve();
      };
    });
  } catch {}
}

function refreshSpeechVoicesCache() {
  try {
    if ("speechSynthesis" in window) {
      const list = window.speechSynthesis.getVoices() || [];
      if (list.length) cachedSpeechVoices = list;
    }
  } catch {}
}

function createOrResumeAudioContext() {
  const AudioCtx = window.AudioContext || window.webkitAudioContext;
  if (!AudioCtx) return null;
  const ctx = new AudioCtx();
  try { ctx.resume(); } catch {}
  return ctx;
}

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
  return !isAccountDisabled();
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
      const prevUid = state.currentUser?.uid || null;
      state.currentUser = user;
      if (unsubConfig) { unsubConfig(); unsubConfig = null; }
      if (unsubSelfMembers) { unsubSelfMembers(); unsubSelfMembers = null; }
      if (unsubAdminMembers) { unsubAdminMembers(); unsubAdminMembers = null; }
      if (unsubUserVideos) { unsubUserVideos(); unsubUserVideos = null; }
      state.memberRecords = [];
      state.adminMembers = [];

      if (!user) {
        activeResumeUserId = null;
        state.savedProjects = [];
        state.batchProjects = [];
        state.activeProject = null;
        renderAll();
        return;
      }

      if (prevUid !== user.uid) {
        state.savedProjects = [];
        state.batchProjects = [];
        state.activeProject = null;
      }

      await ensureSelfMemberDoc(user);
      subscribeAppConfig();
      subscribeSelfMembers(user);
      subscribeUserVideos(user);
      if (isSuperAdminEmail(user.email)) {
        subscribeAdminMembers();
      }

      // Restore cached local videos & resume any pending generation job for this account
      const localSaved = await idbLoadProjectsForUser(user.uid);
      if (localSaved.length) {
        mergeSavedProjects(localSaved);
        if (!state.activeProject) {
          state.activeProject = localSaved.find((p) => !!p.videoUrl) || localSaved[0] || null;
        }
      }
      renderAll();
      if (activeResumeUserId !== user.uid) {
        activeResumeUserId = user.uid;
        resumePendingJobsForUser(user.uid);
      }
    });
  } catch (err) {
    console.warn("Firebase Web init fallback:", err);
  }
}

function mergeSavedProjects(incomingList) {
  const byId = new Map();
  [...state.savedProjects, ...incomingList].forEach((p) => {
    if (!p?.id) return;
    const prev = byId.get(p.id);
    if (!prev) {
      byId.set(p.id, p);
    } else {
      byId.set(p.id, {
        ...p,
        ...prev,
        videoUrl: prev.videoUrl || p.videoUrl || "",
        videoBlob: prev.videoBlob || p.videoBlob || null,
        gifUrl: prev.gifUrl || p.gifUrl || "",
        gifBlob: prev.gifBlob || p.gifBlob || null,
        scenes: (prev.scenes && prev.scenes.length) ? prev.scenes : (p.scenes || []),
        voiceProfile: prev.voiceProfile || p.voiceProfile || null,
        createdAt: Math.max(Number(prev.createdAt) || 0, Number(p.createdAt) || 0) || Date.now(),
      });
    }
  });
  state.savedProjects = Array.from(byId.values())
    .sort((a, b) => (Number(b.createdAt) || 0) - (Number(a.createdAt) || 0))
    .slice(0, 40);
}

async function saveProjectToFirestore(userId, proj) {
  if (!db || !userId || !proj?.id) return;
  try {
    const safeDocId = String(proj.firestoreDocId || proj.id).replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 120);
    const validFonts = new Set(["Cinzel", "Plus Jakarta Sans", "JetBrains Mono"]);
    const validTemplates = new Set(["sinematik", "klasik", "dokumenter", "wayang"]);
    const validBoxes = new Set(["PILL_DARK", "HIGHLIGHT_GOLD", "MINIMAL_SHADOW"]);
    const scenes = Array.isArray(proj.scenes) ? proj.scenes : [];
    const durs = Array.isArray(proj.sceneDurationsMs) && proj.sceneDurationsMs.length === scenes.length
      ? proj.sceneDurationsMs
      : scenes.map((s) => Number(s.durationMs) || 4000);

    let cursorMs = 0;
    const subtitles = [];
    for (let i = 0; i < scenes.length && subtitles.length < 30; i++) {
      const dur = Math.max(500, Math.round(Number(durs[i]) || 4000));
      const txt = String(scenes[i]?.narration || proj.title || "Narasi sejarah.").trim().slice(0, 300) || "Narasi sejarah.";
      subtitles.push({
        startMs: cursorMs,
        endMs: cursorMs + dur,
        text: txt,
      });
      cursorMs += dur;
    }

    const narrationScript = (scenes.map((s) => s.narration).filter(Boolean).join("\n\n") || proj.prompt || proj.title || "Narasi sejarah.")
      .trim()
      .slice(0, 4000) || "Narasi sejarah.";

    const pos = state.captionPosY < 0.34 ? "TOP" : state.captionPosY > 0.66 ? "BOTTOM" : "CENTER";
    const safeColor = /^#[0-9A-Fa-f]{6,8}$/.test(state.captionColor || "") ? state.captionColor : "#FFF7E6";

    const payload = {
      userId,
      title: String(proj.title || "Kisah Sejarah").trim().slice(0, 150) || "Kisah Sejarah",
      prompt: String(proj.prompt || proj.title || "Kisah Sejarah").trim().slice(0, 500) || "Kisah Sejarah",
      eraLabel: `${proj.aspectRatio || "16:9"} • Web Studio`.slice(0, 80),
      templateId: validTemplates.has(proj.templateId) ? proj.templateId : "sinematik",
      narrationScript,
      subtitles,
      captionFont: validFonts.has(state.captionFont) ? state.captionFont : "Cinzel",
      captionPosition: pos,
      captionSizeSp: Math.min(36, Math.max(12, Math.round(Number(state.captionSize) || 18))),
      captionColorHex: safeColor,
      captionBoxStyle: validBoxes.has(state.captionBoxStyle) ? state.captionBoxStyle : "MINIMAL_SHADOW",
      durationMs: Math.min(600000, Math.max(1000, Math.round(Number(proj.durationMs) || 8000))),
      localFileName: `web_${safeDocId}.webm`.slice(0, 140),
      generationSource: state.economyMode ? "fallback_hemat" : "gemini_ai",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    };

    const ref = doc(db, "users", userId, "videos", safeDocId);
    const snap = await getDoc(ref);
    if (!snap.exists()) {
      await setDoc(ref, payload);
    } else {
      const { userId: _u, createdAt: _c, ...updateFields } = payload;
      await updateDoc(ref, updateFields);
    }
    proj.firestoreDocId = safeDocId;
  } catch (err) {
    console.warn("saveProjectToFirestore skipped:", err?.message);
  }
}

function subscribeUserVideos(user) {
  if (!db || !user?.uid) return;
  const q = query(
    collection(db, "users", user.uid, "videos"),
    orderBy("createdAt", "desc")
  );
  unsubUserVideos = onSnapshot(
    q,
    (snap) => {
      const cloudProjects = snap.docs.map((d) => {
        const data = d.data() || {};
        const subs = Array.isArray(data.subtitles) ? data.subtitles : [];
        const reconstructedScenes = subs.length
          ? subs.map((s, idx) => ({
              title: `Adegan ${idx + 1}`,
              narration: String(s.text || ""),
              mood: inferMoodFromText(s.text || ""),
              durationMs: Math.max(1000, (Number(s.endMs) || 4000) - (Number(s.startMs) || 0)),
            }))
          : (data.narrationScript || "")
              .split(/\n{2,}/)
              .filter(Boolean)
              .map((line, idx) => ({
                title: `Adegan ${idx + 1}`,
                narration: line,
                mood: inferMoodFromText(line),
                durationMs: 4000,
              }));
        const ratioMatch = String(data.eraLabel || "").match(/(16:9|9:16|4:5|1:1)/);
        const createdMs = typeof data.createdAt?.toMillis === "function"
          ? data.createdAt.toMillis()
          : Date.now();
        return {
          id: d.id,
          firestoreDocId: d.id,
          userId: user.uid,
          title: data.title || "Kisah Sejarah",
          prompt: data.prompt || "",
          templateId: data.templateId || "sinematik",
          aspectRatio: ratioMatch ? ratioMatch[1] : "16:9",
          durationMs: Number(data.durationMs) || 8000,
          scenes: reconstructedScenes,
          sceneDurationsMs: reconstructedScenes.map((s) => s.durationMs),
          voiceProfile: getActiveVoiceProfile(),
          videoUrl: "",
          videoBlob: null,
          gifUrl: "",
          gifBlob: null,
          createdAt: createdMs,
          syncedFromCloud: true,
        };
      });
      mergeSavedProjects(cloudProjects);
      renderGalleryTab();
    },
    (err) => console.warn("user videos listener:", err?.message)
  );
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
        saveLocal("kl_cached_app_config", state.appConfig);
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
  const noticeEl = document.getElementById("authNoticeText");
  const gateNoticeEl = document.getElementById("gateAuthNoticeText");

  if (noticeEl) noticeEl.classList.add("hidden");
  if (gateNoticeEl) gateNoticeEl.classList.add("hidden");

  if (!auth) {
    showToast("Layanan Google Sign-In sedang tidak tersedia.");
    return;
  }
  try {
    const provider = new GoogleAuthProvider();
    provider.setCustomParameters({ prompt: "select_account" });
    await signInWithPopup(auth, provider);
    showToast("Berhasil masuk dengan akun Google!");
  } catch (err) {
    const code = err?.code || "";
    if (code === "auth/popup-blocked") {
      const msg = "Popup login diblokir browser. Izinkan popup untuk masuk dengan Google.";
      if (noticeEl) {
        noticeEl.textContent = msg;
        noticeEl.classList.remove("hidden");
      }
      if (gateNoticeEl) {
        gateNoticeEl.textContent = msg;
        gateNoticeEl.classList.remove("hidden");
      }
      showToast(msg);
    } else if (code !== "auth/popup-closed-by-user") {
      const errMsg = "Gagal masuk Google: " + (err?.message || code);
      if (noticeEl) {
        noticeEl.textContent = errMsg;
        noticeEl.classList.remove("hidden");
      }
      if (gateNoticeEl) {
        gateNoticeEl.textContent = errMsg;
        gateNoticeEl.classList.remove("hidden");
      }
      showToast(errMsg);
    }
  }
}

async function handleGoogleSignOut() {
  if (!auth) return;
  await signOut(auth);
  showToast("Berhasil keluar dari akun Google.");
}

// =========================================================================
// Smart Multi-Prompt Auto-Splitter, Story Builder & Collage Auto-Splitter
// =========================================================================
function cleanPromptHeadline(text, index) {
  const cleaned = String(text || "")
    .replace(/^[#*\s"']+/, "")
    .replace(/[*]+$/, "")
    .trim();
  if (!cleaned) return `Adegan ${index + 1}`;
  const beforeSep = cleaned.split(/[:.\n—–]/)[0].trim();
  const base = beforeSep.length >= 6 && beforeSep.length <= 44 ? beforeSep : cleaned;
  const words = base.split(/\s+/).filter(Boolean).slice(0, 5).join(" ");
  return (words || `Adegan ${index + 1}`).slice(0, 40);
}

function finalizeParsedSegmentsJs(rawChunks) {
  return rawChunks
    .map((c) => String(c || "").replace(/^\*{1,2}|\*{1,2}$/g, "").replace(/\s+/g, " ").trim())
    .filter((c) => c.length >= 6)
    .map((text, idx) => ({
      index: idx,
      text,
      mood: typeof inferMoodFromText === "function" ? inferMoodFromText(text) : "CALM",
      isSelected: true,
    }));
}

function parseMultiPromptSegments(rawInput) {
  const normalized = String(rawInput || "").replace(/\r\n/g, "\n").replace(/\r/g, "\n").trim();
  if (!normalized) return [];

  const lines = normalized.split("\n");
  const labeledLineRe = /^\s*(?:[#*•>\-\s]*)?(?:\*{1,2})?(?:prompt|bagian|adegan|panel|scene|part|episode|video|segmen|clip)\s*#?\s*\d+\b(?:\s*\*{1,2})?(?:\s*[:.)\-–—]\s*|\s*$)?(.*)$/i;
  const inlineLabeledRe = /(?:^|\s)(?:\*{1,2})?(?:prompt|bagian|adegan|panel|scene|part|episode|video|segmen|clip)\s*#?\s*\d+(?:\s*\*{1,2})?\s*[:)\-–—]\s*/gi;
  const numberedLineRe = /^\s*(?:[#*•>\-\s]*)?(?:\*{1,2})?(\d{1,2})(?:\*{1,2})?\s*[.):\-–—]\s*(?:\*{1,2})?(.+)$/;
  const inlineNumberedRe = /(?:^|\s)(?:\*{1,2})?(\d{1,2})\.\s+(?=[A-Za-z0-9"'(*])/g;
  const dividerLineRe = /^\s*([-=*_])\1{2,}\s*$/;
  const bulletLineRe = /^\s*(?:[-*•])\s+(.+)$/;

  // 1A. Labeled multi-line headers (e.g. Prompt 1:, **Bagian 2:**, Scene 3 -)
  {
    const chunks = [];
    let current = null;
    let markerCount = 0;
    for (const line of lines) {
      const trimmed = line.trim();
      const m = line.match(labeledLineRe);
      if (m) {
        markerCount++;
        if (current && current.trim()) chunks.push(current.trim());
        const rest = (m[1] || "").replace(/^\*+\s*/, "").trim();
        current = rest;
      } else if (current !== null && trimmed) {
        current = current ? `${current} ${trimmed}` : trimmed;
      }
    }
    if (current && current.trim()) chunks.push(current.trim());
    if (markerCount >= 2 && chunks.length >= 2) {
      return finalizeParsedSegmentsJs(chunks);
    }
  }

  // 1B. Inline labeled markers in unbroken paragraph (e.g. "Prompt 1: ... Prompt 2: ... Prompt 3: ...")
  {
    const matches = Array.from(normalized.matchAll(inlineLabeledRe));
    if (matches.length >= 2) {
      const chunks = [];
      for (let i = 0; i < matches.length; i++) {
        const start = (matches[i].index || 0) + matches[i][0].length;
        const end = i + 1 < matches.length ? (matches[i + 1].index || normalized.length) : normalized.length;
        if (end > start) {
          const slice = normalized
            .slice(start, end)
            .replace(/^\*+|\*+$/g, "")
            .replace(/\s+/g, " ")
            .trim();
          if (slice.length >= 6) chunks.push(slice);
        }
      }
      if (chunks.length >= 2) {
        return finalizeParsedSegmentsJs(chunks);
      }
    }
  }

  // 2A. Numbered list per line (1. ..., 2) ..., **3.** ...)
  {
    const chunks = [];
    let current = null;
    let itemCount = 0;
    for (const line of lines) {
      const trimmed = line.trim();
      const m = line.match(numberedLineRe);
      const num = m ? parseInt(m[1], 10) : NaN;
      if (m && num >= 1) {
        itemCount++;
        if (current && current.trim()) chunks.push(current.trim());
        current = (m[2] || "").replace(/^\*+\s*/, "").trim();
      } else if (current !== null && trimmed) {
        current = current ? `${current} ${trimmed}` : trimmed;
      }
    }
    if (current && current.trim()) chunks.push(current.trim());
    if (itemCount >= 2 && chunks.length >= 2) {
      return finalizeParsedSegmentsJs(chunks);
    }
  }

  // 2B. Inline sequential numbered prompts (e.g. "1. Pertama... 2. Kedua... 3. Ketiga...")
  {
    const matches = Array.from(normalized.matchAll(inlineNumberedRe));
    const seqMatches = [];
    let expected = 1;
    for (const m of matches) {
      const n = parseInt(m[1], 10);
      if (n === expected) {
        seqMatches.push(m);
        expected++;
      }
    }
    if (seqMatches.length >= 2) {
      const chunks = [];
      for (let i = 0; i < seqMatches.length; i++) {
        const start = (seqMatches[i].index || 0) + seqMatches[i][0].length;
        const end = i + 1 < seqMatches.length ? (seqMatches[i + 1].index || normalized.length) : normalized.length;
        if (end > start) {
          const slice = normalized.slice(start, end).replace(/\s+/g, " ").trim();
          if (slice.length >= 10) chunks.push(slice);
        }
      }
      if (chunks.length >= 2) {
        return finalizeParsedSegmentsJs(chunks);
      }
    }
  }

  // 3. Explicit divider lines (---, ===, ***)
  if (lines.some((l) => dividerLineRe.test(l))) {
    const chunks = [];
    let buf = [];
    for (const line of lines) {
      if (dividerLineRe.test(line)) {
        const s = buf.join(" ").replace(/\s+/g, " ").trim();
        if (s.length >= 8) chunks.push(s);
        buf = [];
      } else if (line.trim()) {
        buf.push(line.trim());
      }
    }
    const tail = buf.join(" ").replace(/\s+/g, " ").trim();
    if (tail.length >= 8) chunks.push(tail);
    if (chunks.length >= 2) {
      return finalizeParsedSegmentsJs(chunks);
    }
  }

  // 4. Bullet list (- ..., * ..., • ...)
  {
    const chunks = [];
    let current = null;
    let bulletCount = 0;
    for (const line of lines) {
      const m = line.match(bulletLineRe);
      if (m) {
        bulletCount++;
        if (current && current.trim().length >= 10) chunks.push(current.trim());
        current = (m[1] || "").trim();
      } else if (current !== null && line.trim()) {
        current = `${current} ${line.trim()}`;
      }
    }
    if (current && current.trim().length >= 10) chunks.push(current.trim());
    if (bulletCount >= 2 && chunks.length >= 2) {
      return finalizeParsedSegmentsJs(chunks);
    }
  }

  // 5. Blank-line separated multi-paragraph prompts
  {
    const paragraphs = normalized
      .split(/\n\s*\n+/)
      .map((p) => p.replace(/\s+/g, " ").trim())
      .filter((p) => p.length >= 15);
    if (paragraphs.length >= 2) {
      return finalizeParsedSegmentsJs(paragraphs);
    }
  }

  // 6. Distinct single-newline prompts
  {
    const nonEmpty = lines.map((l) => l.trim()).filter(Boolean);
    const minLen = nonEmpty.length >= 3 ? 20 : 28;
    const ok =
      nonEmpty.length >= 2 &&
      nonEmpty.every((l) => l.length >= minLen && /^[A-Z0-9"']/.test(l));
    if (ok) {
      return finalizeParsedSegmentsJs(nonEmpty);
    }
  }

  return [];
}

function syncMultiPromptFromInput(rawText) {
  const rawStr = String(rawText || "").trim();
  if (rawStr === state.lastParsedPromptRaw) return;
  state.lastParsedPromptRaw = rawStr;
  const parsed = parseMultiPromptSegments(rawStr);
  state.parsedPromptParts = parsed;
  if (parsed.length >= 2) {
    state.targetVideoCount = Math.max(1, parsed.length);
  }
  renderMultiPromptBox();
  renderQuickToolbar();
  renderTopBar();
}

function renderMultiPromptBox() {
  const box = document.getElementById("multiPromptDetectedBox");
  if (!box) return;
  const parts = state.parsedPromptParts || [];
  if (parts.length < 2) {
    box.classList.add("hidden");
    return;
  }
  box.classList.remove("hidden");
  const selected = parts.filter((p) => p.isSelected);
  document.getElementById("multiPromptDetectedTitle").textContent =
    `✂ ${parts.length} Prompt Terpotong Otomatis → ${selected.length} Bagian Aktif`;
  document.getElementById("multiPromptDetectedSubtitle").textContent =
    `Tekan Generate untuk langsung membuat Bagian 1–${selected.length} berurutan.`;

  const selAllBtn = document.getElementById("selectAllMultiPromptBtn");
  if (selAllBtn) {
    selAllBtn.classList.toggle("hidden", selected.length >= parts.length);
  }

  const chipsRow = document.getElementById("multiPromptChipsRow");
  chipsRow.innerHTML = "";
  parts.forEach((seg, idx) => {
    const chip = document.createElement("button");
    chip.type = "button";
    chip.className = `chip${seg.isSelected ? " active" : ""}`;
    chip.textContent = `${seg.isSelected ? "✓ " : ""}Bagian ${idx + 1}`;
    chip.onclick = () => {
      if (state.isGenerating) return;
      const activeCount = state.parsedPromptParts.filter((p) => p.isSelected).length;
      if (seg.isSelected && activeCount <= 1) {
        showToast("Minimal 1 bagian prompt harus tetap dipilih.");
        return;
      }
      seg.isSelected = !seg.isSelected;
      const nextCount = state.parsedPromptParts.filter((p) => p.isSelected).length;
      state.targetVideoCount = Math.max(1, nextCount);
      state.scriptDraft = null;
      renderMultiPromptBox();
      renderQuickToolbar();
      renderTopBar();
      renderPreviewCanvas();
    };
    chipsRow.appendChild(chip);
  });

  const previewList = document.getElementById("multiPromptPreviewList");
  previewList.innerHTML = "";
  selected.forEach((seg, orderIdx) => {
    const item = document.createElement("div");
    item.className = "list-item";
    item.style.padding = "6px 8px";
    const snippet = seg.text.length > 130 ? `${seg.text.slice(0, 130)}…` : seg.text;
    item.innerHTML = `
      <div style="display:flex;gap:6px;align-items:flex-start;">
        <strong style="color:var(--primary);font-size:10.5px;white-space:nowrap;">Bagian ${orderIdx + 1}</strong>
        <span class="muted" style="font-size:10.5px;line-height:1.35;">${escapeHtml(snippet)}</span>
      </div>
    `;
    previewList.appendChild(item);
  });
}

function escapeHtml(str) {
  return String(str || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function isMultiSentenceOrLongNarration(rawText) {
  const clean = String(rawText || "").replace(/\s+/g, " ").trim();
  if (!clean) return false;
  const sentences = clean.split(/(?<=[.!?])\s+/).filter((s) => s.trim().length > 4);
  const words = clean.split(/\s+/).filter(Boolean);
  const paragraphs = String(rawText || "").trim().split(/\n\s*\n+/).filter((p) => p.trim().length > 6);
  return sentences.length >= 2 || paragraphs.length >= 2 || words.length >= 16;
}

function groupUnitsChronologically(units, targetCount) {
  if (!units.length || targetCount <= 1) return [units.join(" ").trim()];
  if (units.length <= targetCount) {
    const out = units.map((u) => u.trim());
    while (out.length < targetCount) {
      // Split longest bucket so every panel gets its own phrase
      let maxIdx = 0;
      for (let i = 1; i < out.length; i++) {
        if (out[i].length > out[maxIdx].length) maxIdx = i;
      }
      const words = out[maxIdx].split(/\s+/).filter(Boolean);
      if (words.length >= 4) {
        const mid = Math.ceil(words.length / 2);
        const left = words.slice(0, mid).join(" ");
        const right = words.slice(mid).join(" ");
        out.splice(maxIdx, 1, left, right);
      } else {
        out.push(out[out.length - 1]);
      }
    }
    return out.slice(0, targetCount);
  }
  const totalChars = units.reduce((sum, u) => sum + u.length, 0);
  const result = [];
  let cursor = 0;
  let consumedChars = 0;
  for (let b = 0; b < targetCount; b++) {
    const remainingBuckets = targetCount - b;
    const remainingUnits = units.length - cursor;
    if (remainingBuckets === 1) {
      result.push(units.slice(cursor).join(" ").trim());
      break;
    }
    const targetCharsPerBucket = Math.max(1, (totalChars - consumedChars) / remainingBuckets);
    const bucket = [];
    let bucketLen = 0;
    while (cursor < units.length && (units.length - cursor) >= remainingBuckets) {
      const next = units[cursor];
      if (bucket.length > 0 && bucketLen + next.length > targetCharsPerBucket * 1.15) break;
      bucket.push(next);
      bucketLen += next.length + 1;
      consumedChars += next.length;
      cursor++;
      if (bucketLen >= targetCharsPerBucket) break;
    }
    if (!bucket.length && cursor < units.length) {
      bucket.push(units[cursor]);
      consumedChars += units[cursor].length;
      cursor++;
    }
    result.push(bucket.join(" ").trim());
  }
  return result;
}

function splitNarrationToCount(rawText, targetCount) {
  const safeCount = Math.max(1, Number(targetCount) || 1);
  const cleaned = String(rawText || "").replace(/\r\n/g, "\n").replace(/\r/g, "\n").trim();
  if (!cleaned) return Array.from({ length: safeCount }, (_, i) => `Adegan ${i + 1}`);
  if (safeCount === 1) return [cleaned.replace(/\s+/g, " ").trim()];

  const paragraphs = cleaned.split(/\n\s*\n+/).map((p) => p.replace(/\s+/g, " ").trim()).filter(Boolean);
  if (paragraphs.length >= safeCount) {
    return groupUnitsChronologically(paragraphs, safeCount);
  }

  const singleLine = cleaned.replace(/\s+/g, " ").trim();
  const sentences = singleLine.split(/(?<=[.!?])\s+/).map((s) => s.trim()).filter(Boolean);
  if (sentences.length >= safeCount) {
    return groupUnitsChronologically(sentences, safeCount);
  }

  const clauses = singleLine.split(/(?<=[,;:.!?])\s+/).map((s) => s.trim()).filter(Boolean);
  if (clauses.length >= safeCount) {
    return groupUnitsChronologically(clauses, safeCount);
  }

  const words = singleLine.split(/\s+/).filter(Boolean);
  if (words.length <= safeCount) {
    return words.map((w, i) => w || `Adegan ${i + 1}`).concat(
      Array.from({ length: Math.max(0, safeCount - words.length) }, (_, k) => words[k % Math.max(1, words.length)] || singleLine)
    ).slice(0, safeCount);
  }

  const out = [];
  for (let i = 0; i < safeCount; i++) {
    const start = Math.floor((i * words.length) / safeCount);
    const end = Math.floor(((i + 1) * words.length) / safeCount);
    out.push(words.slice(start, Math.max(start + 1, end)).join(" "));
  }
  return out;
}

function buildStoryDraft(topicInput, count) {
  const parts = state.parsedPromptParts || [];
  if (parts.length >= 2) {
    const selected = parts.filter((p) => p.isSelected);
    const activeParts = selected.length ? selected : parts;
    const firstTitle = cleanPromptHeadline(activeParts[0]?.text, 0);
    const scenes = activeParts.map((seg, i) => {
      const words = seg.text.split(/\s+/).filter(Boolean).length;
      const durMs = Math.min(12000, Math.max(4000, Math.round((words / 2.35) * 1000)));
      return {
        index: i,
        title: `Bagian ${i + 1}: ${cleanPromptHeadline(seg.text, i)}`,
        mood: typeof inferMoodFromText === "function" ? inferMoodFromText(seg.text) : seg.mood,
        narration: seg.text,
        durationMs: durMs,
      };
    });
    return {
      title: firstTitle || `Kisah ${scenes.length} Bagian`,
      scenes,
      fullNarration: scenes.map((s) => s.narration).join(" "),
    };
  }

  const topic = (topicInput || "Kisah Sejarah Nusantara").trim();
  const safeCount = Math.max(1, Number(count) || (state.importedMedia.length >= 2 ? state.importedMedia.length : 5));

  if (isMultiSentenceOrLongNarration(topic)) {
    const segments = splitNarrationToCount(topic, safeCount);
    const scenes = segments.map((segText, i) => {
      const words = segText.split(/\s+/).filter(Boolean).length;
      const durMs = Math.min(12000, Math.max(3800, Math.round((words / 2.35) * 1000)));
      return {
        index: i,
        title: `Panel ${i + 1}: ${cleanPromptHeadline(segText, i)}`,
        mood: inferMoodFromText(segText),
        narration: segText,
        durationMs: durMs,
      };
    });
    return {
      title: cleanPromptHeadline(topic, 0) || "Kisah Sejarah",
      scenes,
      fullNarration: scenes.map((s) => s.narration).join(" "),
    };
  }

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

function resolvePreviewSlides() {
  const media = state.importedMedia || [];
  const draftScenes = state.scriptDraft?.scenes || [];
  if (draftScenes.length) {
    const total = media.length >= 2 && media.length > draftScenes.length ? media.length : draftScenes.length;
    return Array.from({ length: total }, (_, i) => {
      const sc = draftScenes[i % draftScenes.length];
      return {
        imageUrl: media.length ? media[i % media.length].dataUrl : null,
        narration: sc.narration,
        mood: sc.mood || inferMoodFromText(sc.narration),
      };
    });
  }

  const selectedParts = (state.parsedPromptParts || []).filter((p) => p.isSelected);
  if (selectedParts.length >= 2) {
    const total = media.length >= 2 ? Math.max(media.length, selectedParts.length) : selectedParts.length;
    return Array.from({ length: total }, (_, i) => {
      const seg = selectedParts[i % selectedParts.length];
      return {
        imageUrl: media.length ? media[i % media.length].dataUrl : null,
        narration: seg.text,
        mood: seg.mood || inferMoodFromText(seg.text),
      };
    });
  }

  const rawPrompt = (state.promptInput || "").trim();
  if (isMultiSentenceOrLongNarration(rawPrompt)) {
    const count = media.length >= 2 ? media.length : Math.max(1, Number(state.targetVideoCount) || 5);
    const chunks = splitNarrationToCount(rawPrompt, count);
    return chunks.map((txt, i) => ({
      imageUrl: media.length ? media[i % media.length].dataUrl : null,
      narration: txt,
      mood: inferMoodFromText(txt),
    }));
  }

  if (media.length >= 2) {
    const previewDraft = buildStoryDraft(rawPrompt, media.length);
    return media.map((m, i) => ({
      imageUrl: m.dataUrl,
      narration: previewDraft.scenes[i % previewDraft.scenes.length]?.narration || `${rawPrompt || "Kisah Sejarah"} — Panel ${i + 1}`,
      mood: previewDraft.scenes[i % previewDraft.scenes.length]?.mood || inferMoodFromText(rawPrompt),
    }));
  }

  return [{
    imageUrl: media[0]?.dataUrl || null,
    narration: `${rawPrompt || "Kisah Sejarah"} — geser teks dengan jari Anda.`,
    mood: inferMoodFromText(rawPrompt),
  }];
}

async function autoSplitCollageFile(file) {
  const dataUrl = await readFileAsDataUrl(file);
  if (!state.autoSplitCollage) {
    return [{ id: uid(), name: file.name, dataUrl, moodHint: "AUTO", fromCollage: false }];
  }
  const img = await loadImage(dataUrl);
  const w = img.naturalWidth || img.width;
  const h = img.naturalHeight || img.height;
  if (w < 180 || h < 180) {
    return [{ id: uid(), name: file.name, dataUrl, moodHint: "AUTO", fromCollage: false }];
  }

  // High-res downscale (up to 640px) so 1-3px borders remain crisp
  const sampleMax = 640;
  const scale = Math.min(1, sampleMax / Math.max(w, h));
  const sw = Math.max(48, Math.round(w * scale));
  const sh = Math.max(48, Math.round(h * scale));
  const c = document.createElement("canvas");
  c.width = sw;
  c.height = sh;
  const ctx = c.getContext("2d");
  ctx.drawImage(img, 0, 0, sw, sh);
  const pixels = ctx.getImageData(0, 0, sw, sh).data;

  function pxRgb(x, y) {
    const idx = (y * sw + x) * 4;
    return [pixels[idx], pixels[idx + 1], pixels[idx + 2]];
  }

  function hasTextureBothSides(rect, bandStart, bandEnd, horizontal) {
    function variance(pStart, pEnd) {
      const cStart = horizontal ? rect.left : rect.top;
      const cEnd = horizontal ? rect.right : rect.bottom;
      const step = Math.max(1, Math.floor((cEnd - cStart) / 36));
      let sum = 0, sumSq = 0, n = 0;
      for (let p = pStart; p <= pEnd; p += 2) {
        for (let cr = cStart; cr < cEnd; cr += step) {
          const [r, g, b] = horizontal ? pxRgb(cr, p) : pxRgb(p, cr);
          const lum = 0.299 * r + 0.587 * g + 0.114 * b;
          sum += lum;
          sumSq += lum * lum;
          n++;
        }
      }
      if (n < 4) return 0;
      const mean = sum / n;
      return sumSq / n - mean * mean;
    }
    const minP = horizontal ? rect.top : rect.left;
    const maxP = (horizontal ? rect.bottom : rect.right) - 1;
    const b0 = Math.max(minP, bandStart - 14);
    const b1 = Math.max(b0, bandStart - 3);
    const a0 = Math.min(maxP, bandEnd + 3);
    const a1 = Math.min(maxP, bandEnd + 14);
    return variance(b0, b1) > 32 && variance(a0, a1) > 32;
  }

  function findUniformBands(rect, horizontal, minSeg) {
    const pStart = horizontal ? rect.top : rect.left;
    const pEnd = horizontal ? rect.bottom : rect.right;
    const cStart = horizontal ? rect.left : rect.top;
    const cEnd = horizontal ? rect.right : rect.bottom;
    const pLen = pEnd - pStart;
    const cLen = Math.max(1, cEnd - cStart);
    if (pLen < minSeg * 2) return [];

    const uniform = new Array(pLen).fill(false);
    const pad = Math.floor(cLen * 0.03);
    const step = Math.max(1, Math.floor(cLen / 72));
    for (let i = 0; i < pLen; i++) {
      const coord = pStart + i;
      let sumR = 0, sumG = 0, sumB = 0, cnt = 0;
      for (let cr = cStart + pad; cr < cEnd - pad; cr += step) {
        const [r, g, b] = horizontal ? pxRgb(cr, coord) : pxRgb(coord, cr);
        sumR += r; sumG += g; sumB += b; cnt++;
      }
      if (!cnt) continue;
      const mR = sumR / cnt, mG = sumG / cnt, mB = sumB / cnt;
      let diffSum = 0, outliers = 0;
      for (let cr = cStart + pad; cr < cEnd - pad; cr += step) {
        const [r, g, b] = horizontal ? pxRgb(cr, coord) : pxRgb(coord, cr);
        const dist = Math.abs(r - mR) + Math.abs(g - mG) + Math.abs(b - mB);
        diffSum += dist;
        if (dist > 44) outliers++;
      }
      if (diffSum / cnt < 25 && outliers / cnt < 0.12) {
        uniform[i] = true;
      }
    }

    const bands = [];
    let inBand = false, bStart = 0;
    for (let i = 0; i < pLen; i++) {
      if (uniform[i] && !inBand) { inBand = true; bStart = i; }
      else if (!uniform[i] && inBand) { inBand = false; bands.push([pStart + bStart, pStart + i - 1]); }
    }
    if (inBand) bands.push([pStart + bStart, pEnd - 1]);

    const maxBandW = Math.max(18, Math.floor(pLen * 0.10));
    return bands.filter(([bs, be]) => (
      (be - bs + 1) <= maxBandW &&
      (bs - pStart) >= minSeg &&
      (pEnd - 1 - be) >= minSeg &&
      hasTextureBothSides(rect, bs, be, horizontal)
    ));
  }

  function sliceRect(rect, cuts, horizontal, minSeg) {
    const out = [];
    let cursor = horizontal ? rect.top : rect.left;
    const end = horizontal ? rect.bottom : rect.right;
    for (const [bs, be] of cuts) {
      if (bs - cursor >= minSeg) {
        out.push(horizontal
          ? { left: rect.left, top: cursor, right: rect.right, bottom: bs }
          : { left: cursor, top: rect.top, right: bs, bottom: rect.bottom });
      }
      cursor = be + 1;
    }
    if (end - cursor >= minSeg) {
      out.push(horizontal
        ? { left: rect.left, top: cursor, right: rect.right, bottom: end }
        : { left: cursor, top: rect.top, right: end, bottom: rect.bottom });
    }
    return out;
  }

  function splitRecursively(rect, depth) {
    if (depth >= 4) return [rect];
    const minW = Math.max(28, Math.floor(sw * 0.12));
    const minH = Math.max(28, Math.floor(sh * 0.12));
    const rw = rect.right - rect.left;
    const rh = rect.bottom - rect.top;
    if (rw < minW * 2 && rh < minH * 2) return [rect];

    if (rh >= minH * 2) {
      const hCuts = findUniformBands(rect, true, minH);
      if (hCuts.length) {
        const subs = sliceRect(rect, hCuts, true, minH);
        if (subs.length >= 2) return subs.flatMap((sr) => splitRecursively(sr, depth + 1));
      }
    }
    if (rw >= minW * 2) {
      const vCuts = findUniformBands(rect, false, minW);
      if (vCuts.length) {
        const subs = sliceRect(rect, vCuts, false, minW);
        if (subs.length >= 2) return subs.flatMap((sr) => splitRecursively(sr, depth + 1));
      }
    }
    return [rect];
  }

  // Pass 1: Recursive uniform-gutter XY cut
  let smallRects = splitRecursively({ left: 0, top: 0, right: sw, bottom: sh }, 0);

  // Pass 2: Multi-peak borderless sharp-seam detector (2x2, 3x2, 3x3, 3x4, 4x3, 4x4, up to 5x5)
  if (smallRects.length < 2) {
    function findBestGridSeams(horizontal) {
      const len = horizontal ? sh : sw;
      const cross = horizontal ? sw : sh;
      if (len < 60) return [];
      const diffs = new Float32Array(len);
      const cStart = Math.floor(cross * 0.03);
      const cEnd = Math.floor(cross * 0.97);
      for (let i = 2; i < len - 2; i++) {
        let sum = 0, cnt = 0;
        for (let cr = cStart; cr < cEnd; cr += 2) {
          const [r1, g1, b1] = horizontal ? pxRgb(cr, i - 1) : pxRgb(i - 1, cr);
          const [r2, g2, b2] = horizontal ? pxRgb(cr, i) : pxRgb(i, cr);
          sum += Math.abs(r1 - r2) + Math.abs(g1 - g2) + Math.abs(b1 - b2);
          cnt++;
        }
        diffs[i] = cnt ? sum / cnt : 0;
      }

      let bestCuts = [], bestScore = 0;
      for (let n = 5; n >= 2; n--) {
        const tol = Math.max(4, Math.floor(len * 0.045));
        const cuts = [];
        let scoreSum = 0;
        let ok = true;
        for (let k = 1; k < n; k++) {
          const target = Math.floor((len * k) / n);
          const lo = Math.max(6, target - tol);
          const hi = Math.min(len - 7, target + tol);
          let bestPos = -1, bestRatio = 0;
          for (let i = lo; i <= hi; i++) {
            let nSum = 0, nCnt = 0;
            for (let d = Math.max(2, i - 8); d <= Math.min(len - 3, i + 8); d++) {
              if (Math.abs(d - i) >= 3) { nSum += diffs[d]; nCnt++; }
            }
            const neighborAvg = Math.max(2, nCnt ? nSum / nCnt : 12);
            const ratio = diffs[i] / neighborAvg;
            const minDiff = n >= 3 ? 30 : 46;
            const minRatio = n >= 3 ? 2.15 : 3.2;
            if (diffs[i] > minDiff && ratio > minRatio && ratio > bestRatio) {
              bestRatio = ratio;
              bestPos = i;
            }
          }
          if (bestPos < 0) { ok = false; break; }
          cuts.push(bestPos);
          scoreSum += bestRatio;
        }
        if (ok && cuts.length === n - 1) {
          const totalScore = scoreSum + n * 1.4;
          if (totalScore > bestScore) { bestScore = totalScore; bestCuts = cuts; }
        }
      }
      return bestCuts;
    }

    const vSeams = findBestGridSeams(false);
    const hSeams = findBestGridSeams(true);
    if (vSeams.length || hSeams.length) {
      const xs = [0, ...vSeams, sw];
      const ys = [0, ...hSeams, sh];
      const candidate = [];
      for (let yi = 0; yi < ys.length - 1; yi++) {
        for (let xi = 0; xi < xs.length - 1; xi++) {
          candidate.push({ left: xs[xi], top: ys[yi], right: xs[xi + 1], bottom: ys[yi + 1] });
        }
      }
      if (candidate.length >= 2) smallRects = candidate;
    }
  }

  if (smallRects.length < 2) {
    return [{ id: uid(), name: file.name, dataUrl, moodHint: "AUTO", fromCollage: false }];
  }

  const invX = w / sw;
  const invY = h / sh;
  const rowTol = Math.max(20, Math.floor(h * 0.08));
  const fullRects = smallRects
    .map((r) => ({
      left: Math.max(0, Math.round(r.left * invX)),
      top: Math.max(0, Math.round(r.top * invY)),
      right: Math.min(w, Math.round(r.right * invX)),
      bottom: Math.min(h, Math.round(r.bottom * invY)),
    }))
    .filter((r) => (r.right - r.left) >= w * 0.06 && (r.bottom - r.top) >= h * 0.06)
    .sort((a, b) => (Math.floor(a.top / rowTol) - Math.floor(b.top / rowTol)) || (a.left - b.left));

  if (fullRects.length < 2) {
    return [{ id: uid(), name: file.name, dataUrl, moodHint: "AUTO", fromCollage: false }];
  }

  // Render full-res canvas once to trim thin solid border margins inside each panel
  const srcCanvas = document.createElement("canvas");
  srcCanvas.width = w;
  srcCanvas.height = h;
  const srcCtx = srcCanvas.getContext("2d");
  srcCtx.drawImage(img, 0, 0, w, h);

  const tiles = [];
  fullRects.forEach((r) => {
    const rw = r.right - r.left;
    const rh = r.bottom - r.top;
    const trimX = Math.max(2, Math.floor(rw * 0.02));
    const trimY = Math.max(2, Math.floor(rh * 0.02));
    const cw = Math.max(32, rw - trimX * 2);
    const ch = Math.max(32, rh - trimY * 2);

    const out = document.createElement("canvas");
    out.width = cw;
    out.height = ch;
    out.getContext("2d").drawImage(srcCanvas, r.left + trimX, r.top + trimY, cw, ch, 0, 0, cw, ch);
    tiles.push({
      id: uid(),
      name: `${file.name} (${tiles.length + 1})`,
      dataUrl: out.toDataURL("image/jpeg", 0.9),
      moodHint: "AUTO",
      fromCollage: true,
    });
  });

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
    ctx.resume().catch(() => {});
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
      gain.gain.exponentialRampToValueAtTime(0.24 * Math.max(0.25, state.musicVolume), ctx.currentTime + idx * 0.14 + 0.08);
      gain.gain.exponentialRampToValueAtTime(0.0001, ctx.currentTime + idx * 0.14 + 0.55);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(ctx.currentTime + idx * 0.14);
      osc.stop(ctx.currentTime + idx * 0.14 + 0.6);
    });
  } catch {}
}

function saveCaptionStylePrefs() {
  saveLocal("kl_caption_style", {
    font: state.captionFont,
    textShape: state.captionTextShape,
    color: state.captionColor,
    size: state.captionSize,
    boxStyle: state.captionBoxStyle,
    posX: state.captionPosX,
    posY: state.captionPosY,
  });
}

function isDarkHexColor(hex) {
  const clean = String(hex || "").replace("#", "");
  if (clean.length < 6) return false;
  const r = parseInt(clean.slice(0, 2), 16) / 255;
  const g = parseInt(clean.slice(2, 4), 16) / 255;
  const b = parseInt(clean.slice(4, 6), 16) / 255;
  if ([r, g, b].some((v) => Number.isNaN(v))) return false;
  const luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  return luminance < 0.28;
}

function getActiveVoiceProfile() {
  if (state.selectedCustomVoiceId) {
    const cv = state.customVoices.find((v) => v.id === state.selectedCustomVoiceId);
    if (cv) {
      return {
        isCustom: true,
        id: cv.id,
        label: cv.label,
        dataUrl: cv.dataUrl,
        preferMale: cv.preferMale !== false,
        pitch: Number(cv.pitch) || (cv.preferMale !== false ? 0.92 : 1.15),
        rate: Number(cv.rate) || 0.98,
        medianF0Hz: Number(cv.medianF0Hz) || (cv.preferMale !== false ? 128 : 220),
        fallbackElevenId: cv.fallbackElevenId || null,
        elevenLabsVoiceId: cv.elevenLabsVoiceId || null,
      };
    }
  }
  const bv = BUILTIN_VOICES.find((v) => v.id === state.selectedVoiceId) || BUILTIN_VOICES[0];
  return {
    isCustom: false,
    id: bv.id,
    label: bv.name,
    dataUrl: null,
    preferMale: bv.preferMale !== false,
    pitch: bv.pitch,
    rate: bv.rate,
    medianF0Hz: bv.preferMale !== false ? 126 : 212,
    fallbackElevenId: null,
    elevenLabsVoiceId: null,
  };
}

function stableVoiceHash(str) {
  let h = 0;
  const s = String(str || "");
  for (let i = 0; i < s.length; i++) {
    h = ((h << 5) - h + s.charCodeAt(i)) | 0;
  }
  return Math.abs(h);
}

function pickBrowserSpeechVoice(preferMale, profileId = "") {
  if (!("speechSynthesis" in window)) return null;
  const live = window.speechSynthesis.getVoices() || [];
  const voices = live.length ? live : cachedSpeechVoices;
  if (!voices.length) return null;
  const idVoices = voices.filter((v) => /^id|^in|^ms/i.test(v.lang || ""));
  const pool = (idVoices.length ? idVoices : voices)
    .slice()
    .sort((a, b) => (a.name || "").localeCompare(b.name || ""));
  const femaleRe = /female|wanita|perempuan|gadis|salma|siti|sari|dewi|putri|smtf|f00|-idc|-idf|-ida|-dfz|_f_|_f\b|-f-|standard-a|standard-d|wavenet-a|wavenet-d|-a$|-d$/i;
  const maleRe = /male|pria|laki|ardi|damar|wibawa|budi|smtm|m00|-idd|-ide|-idb|-idm|_m_|_m\b|-m-|standard-b|standard-c|wavenet-b|wavenet-c|-b$|-c$/i;

  const isFemale = (v) => femaleRe.test(`${v.name || ""} ${v.voiceURI || ""}`);
  const isMale = (v) => {
    const desc = `${v.name || ""} ${v.voiceURI || ""}`;
    return !femaleRe.test(desc) && maleRe.test(desc);
  };

  let matched = preferMale ? pool.filter(isMale) : pool.filter(isFemale);
  if (!matched.length) {
    const nonOpposite = preferMale ? pool.filter((v) => !isFemale(v)) : pool.filter((v) => !isMale(v));
    if (nonOpposite.length >= 2) {
      matched = nonOpposite;
    } else if (pool.length >= 2) {
      return preferMale ? pool[pool.length - 1] : pool[0];
    } else {
      matched = nonOpposite.length ? nonOpposite : pool;
    }
  }
  const finalPool = matched.length ? matched : pool;
  if (finalPool.length >= 2 && profileId) {
    return finalPool[stableVoiceHash(profileId) % finalPool.length] || finalPool[0];
  }
  return finalPool[0] || null;
}

let activeVoiceClipAudio = null;
let activeExternalSpeechAudio = null;
let activeSpeechTimer = 0;
let speechSeqToken = 0;
let lastSpokenSceneIndex = -1;
let lastSpokenProjectId = null;

function stopAllNarrationPlayback() {
  speechSeqToken++;
  if (activeSpeechTimer) {
    clearTimeout(activeSpeechTimer);
    activeSpeechTimer = 0;
  }
  try {
    if ("speechSynthesis" in window) window.speechSynthesis.cancel();
  } catch {}
  if (activeVoiceClipAudio) {
    try { activeVoiceClipAudio.pause(); activeVoiceClipAudio.currentTime = 0; } catch {}
    activeVoiceClipAudio = null;
  }
  if (activeExternalSpeechAudio) {
    try { activeExternalSpeechAudio.pause(); activeExternalSpeechAudio.currentTime = 0; } catch {}
    activeExternalSpeechAudio = null;
  }
  lastSpokenSceneIndex = -1;
}

function playCustomVoiceSampleClip(profile) {
  if (!profile?.dataUrl) return false;
  try {
    if (activeVoiceClipAudio) {
      activeVoiceClipAudio.pause();
      activeVoiceClipAudio.currentTime = 0;
    }
    const audio = new Audio(profile.dataUrl);
    audio.volume = 1.0;
    activeVoiceClipAudio = audio;
    audio.play().catch(() => {});
    return true;
  } catch {
    return false;
  }
}

function speakTextWithProfile(text, profile, onDoneCallback = null, opts = {}) {
  const cleanText = (text || "").trim();
  if (!cleanText) return false;
  const preserveSeq = !!opts.preserveSeq;
  if (!preserveSeq) {
    speechSeqToken++;
    if (activeSpeechTimer) {
      clearTimeout(activeSpeechTimer);
      activeSpeechTimer = 0;
    }
  }
  const myToken = speechSeqToken;

  const launchUtterance = () => {
    if (myToken !== speechSeqToken) return;
    try {
      if ("speechSynthesis" in window) {
        refreshSpeechVoicesCache();
        try { window.speechSynthesis.resume(); } catch {}
        const u = new SpeechSynthesisUtterance(cleanText);
        const picked = pickBrowserSpeechVoice(profile?.preferMale !== false, profile?.id || "");
        if (picked) {
          u.voice = picked;
          u.lang = picked.lang || "id-ID";
        } else {
          u.lang = "id-ID";
        }
        u.pitch = Math.min(1.65, Math.max(0.55, Number(profile?.pitch) || 1.0));
        u.rate = Math.min(1.3, Math.max(0.75, Number(profile?.rate) || 0.98));
        u.volume = 1.0;
        u.onend = () => {
          if (myToken !== speechSeqToken) return;
          if (typeof onDoneCallback === "function") onDoneCallback();
        };
        u.onerror = () => {
          if (myToken !== speechSeqToken) return;
          if (typeof onDoneCallback === "function") onDoneCallback();
        };
        window.speechSynthesis.speak(u);
      }
    } catch {}
  };

  try {
    if ("speechSynthesis" in window) {
      refreshSpeechVoicesCache();
      const voices = (window.speechSynthesis.getVoices() || []).concat(cachedSpeechVoices);
      if (voices.length === 0 && profile?.dataUrl && !opts.noClipFallback) {
        return playCustomVoiceSampleClip(profile);
      }
      if (!opts.skipCancel) {
        window.speechSynthesis.cancel();
        // Chrome Android drops voice/pitch changes when speak() runs in the same tick as cancel()
        activeSpeechTimer = setTimeout(() => {
          activeSpeechTimer = 0;
          launchUtterance();
        }, 80);
      } else {
        launchUtterance();
      }
      return true;
    }
  } catch {}
  return !opts.noClipFallback ? playCustomVoiceSampleClip(profile) : false;
}

function queueProjectNarrationFromScene(proj, startSceneIdx) {
  if (!proj || proj.hasBakedVoiceAudio || !proj.scenes?.length) return;
  const idx = Math.max(0, Math.min(startSceneIdx, proj.scenes.length - 1));
  lastSpokenProjectId = proj.id;
  lastSpokenSceneIndex = idx;
  const vp = proj.voiceProfile || getActiveVoiceProfile();
  const speakIndex = (i, isFirst) => {
    if (i >= proj.scenes.length) return;
    const videoEl = document.getElementById("previewVideoPlayer");
    if (!videoEl || videoEl.paused || videoEl.ended || state.activeProject?.id !== proj.id) return;
    lastSpokenSceneIndex = i;
    const line = (proj.scenes[i]?.narration || "").trim();
    if (!line) {
      speakIndex(i + 1, isFirst);
      return;
    }
    const tokenSnapshot = speechSeqToken;
    speakTextWithProfile(
      line,
      vp,
      () => {
        if (tokenSnapshot !== speechSeqToken) return;
        speakIndex(i + 1, false);
      },
      { preserveSeq: true, skipCancel: !isFirst, noClipFallback: true }
    );
  };
  speechSeqToken++;
  if (activeSpeechTimer) {
    clearTimeout(activeSpeechTimer);
    activeSpeechTimer = 0;
  }
  try { if ("speechSynthesis" in window) window.speechSynthesis.cancel(); } catch {}
  const snap = speechSeqToken;
  activeSpeechTimer = setTimeout(() => {
    activeSpeechTimer = 0;
    if (snap !== speechSeqToken) return;
    speakIndex(idx, true);
  }, 80);
}

function resolveSceneIndexAtTimeMs(proj, timeMs) {
  const scenes = proj?.scenes || [];
  if (!scenes.length) return -1;
  const durs = proj.sceneDurationsMs && proj.sceneDurationsMs.length === scenes.length
    ? proj.sceneDurationsMs
    : scenes.map((s) => Number(s.durationMs) || 4000);
  let acc = 0;
  for (let i = 0; i < durs.length; i++) {
    if (timeMs < acc + durs[i] || i === durs.length - 1) return i;
    acc += durs[i];
  }
  return scenes.length - 1;
}

function syncNarrationDuringVideoPlay(videoEl) {
  const proj = state.activeProject;
  if (!proj || proj.hasBakedVoiceAudio || !proj.scenes?.length) return;
  if (lastSpokenProjectId !== proj.id) {
    lastSpokenProjectId = proj.id;
    lastSpokenSceneIndex = -1;
  }
  const timeMs = Math.max(0, (videoEl.currentTime || 0) * 1000);
  const scIdx = resolveSceneIndexAtTimeMs(proj, timeMs);
  if (lastSpokenSceneIndex < 0 && scIdx >= 0) {
    queueProjectNarrationFromScene(proj, scIdx);
  }
}

function previewVoiceSpeech(voice) {
  stopAllNarrationPlayback();
  speakTextWithProfile(`Halo, saya ${voice.name}. Siap membacakan kisah sejarah Anda di KisahLayar.`, voice);
}

function previewCustomVoiceEntry(cv) {
  stopAllNarrationPlayback();
  if (!playCustomVoiceSampleClip(cv)) {
    speakTextWithProfile(`Halo, suara ${cv?.label || "Narator"} siap membacakan kisah Anda.`, cv);
  }
}

function persistUploadedCustomVoices() {
  try {
    const uploaded = state.customVoices.filter((v) => v && !v.bundled && v.dataUrl);
    saveLocal("kl_uploaded_custom_voices", uploaded.slice(0, 12));
  } catch {}
}

function estimateAudioBufferMedianF0(audioBuf) {
  try {
    const ch0 = audioBuf.getChannelData(0);
    const sr = audioBuf.sampleRate || 44100;
    const frameLen = Math.min(2048, Math.max(256, Math.round(sr * 0.032) & ~1));
    const hop = frameLen >> 1;
    const minLag = Math.max(16, Math.floor(sr / 340));
    const maxLag = Math.min(frameLen - 4, Math.floor(sr / 75));
    const f0List = [];
    for (let pos = 0; pos + frameLen <= ch0.length && f0List.length < 110; pos += hop) {
      let e = 0;
      for (let i = 0; i < frameLen; i++) e += ch0[pos + i] * ch0[pos + i];
      if (Math.sqrt(e / frameLen) < 0.015) continue;
      const corrs = [];
      let maxCorr = 0;
      for (let lag = minLag; lag <= maxLag; lag += 2) {
        let num = 0, denA = 1e-6, denB = 1e-6;
        const limit = frameLen - lag;
        for (let i = 0; i < limit; i += 2) {
          const a = ch0[pos + i], b = ch0[pos + i + lag];
          num += a * b; denA += a * a; denB += b * b;
        }
        const c = num / Math.sqrt(denA * denB);
        corrs.push({ lag, c });
        if (c > maxCorr) maxCorr = c;
      }
      if (maxCorr > 0.45) {
        const thresh = Math.max(0.45, maxCorr * 0.88);
        for (let idx = 0; idx < corrs.length; idx++) {
          if (corrs[idx].c >= thresh) {
            let peak = idx;
            while (peak + 1 < corrs.length && corrs[peak + 1].c >= corrs[peak].c) peak++;
            f0List.push(sr / corrs[peak].lag);
            break;
          }
        }
      }
    }
    if (!f0List.length) return null;
    f0List.sort((a, b) => a - b);
    return f0List[Math.floor(f0List.length / 2)];
  } catch {
    return null;
  }
}

async function analyzeAndUpdateWebVoiceEntry(entry) {
  try {
    const resp = await fetch(entry.dataUrl);
    const arrBuf = await resp.arrayBuffer();
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    const ctx = new AudioCtx();
    const audioBuf = await ctx.decodeAudioData(arrBuf.slice(0));
    entry.durationSec = Math.max(0.5, audioBuf.duration);
    const f0 = estimateAudioBufferMedianF0(audioBuf);
    if (f0) {
      entry.medianF0Hz = Math.round(f0);
      entry.preferMale = f0 < 165;
      entry.pitch = entry.preferMale ? 0.82 : 1.24;
    }
    try { await ctx.close(); } catch {}
    persistUploadedCustomVoices();
    if (state.activeQuickTool === "VOICE") renderQuickPanel();
  } catch {}
}

function findActiveTtsKeys() {
  const active = (state.creditKeys || []).filter((k) => k && k.active && k.rawKey);
  const elKeys = active
    .filter((k) => /^eleven/i.test(String(k.platform || "")) || String(k.rawKey).startsWith("sk_"))
    .map((k) => String(k.rawKey).trim());
  const oaiKeys = active
    .filter((k) => /^openai/i.test(String(k.platform || "")) || (!String(k.rawKey).startsWith("sk_") && String(k.rawKey).startsWith("sk-")))
    .map((k) => String(k.rawKey).trim());
  return {
    elKeys: [...new Set(elKeys)],
    oaiKeys: [...new Set(oaiKeys)],
    elKey: elKeys[0] || "",
    oaiKey: oaiKeys[0] || "",
  };
}

async function extractElevenLabsError(resp) {
  try {
    const raw = await resp.text();
    try {
      const json = JSON.parse(raw);
      const msg = json?.detail?.message || json?.detail?.status || json?.message || "";
      if (msg) return `HTTP ${resp.status}: ${String(msg).slice(0, 140)}`;
    } catch {}
    if (raw) return `HTTP ${resp.status}: ${raw.slice(0, 120)}`;
  } catch {}
  return `HTTP ${resp.status}`;
}

function curatedElevenVoiceIdForProfile(voiceProfile) {
  if (voiceProfile?.fallbackElevenId) return voiceProfile.fallbackElevenId;
  const known = BUNDLED_CUSTOM_VOICES.find((v) => v.id === voiceProfile?.id);
  if (known?.fallbackElevenId) return known.fallbackElevenId;
  if (voiceProfile?.preferMale === false) {
    return (voiceProfile.medianF0Hz || 220) >= 250 ? "jBpfuIE2acCO8z3wKNLl" : "EXAVITQu4vr4xnSDxMaL";
  }
  return (voiceProfile?.medianF0Hz || 140) <= 124 ? "pNInz6obpgDQGcFmaJgB" : "TxGEqnHWrfWFTfGW9XjX";
}

async function resolveOrCloneElevenVoiceId(elKey, voiceProfile) {
  const keyTag = elKey.slice(-6);
  const cacheKey = `${voiceProfile.id}::${keyTag}`;
  const storedMap = loadLocal(CLONED_ELEVEN_KEY_STORE, {});
  if (storedMap[cacheKey]) {
    return { voiceId: storedMap[cacheKey], isRealClone: true, cloneNotice: null, fatalError: null };
  }

  // 1. Check user's ElevenLabs voice library first (reuses existing clones & saves slot quota)
  let listVoicesErr = null;
  try {
    const listResp = await fetch("https://api.elevenlabs.io/v1/voices", {
      headers: { "xi-api-key": elKey },
    });
    if (listResp.ok) {
      const listData = await listResp.json();
      const voices = Array.isArray(listData?.voices) ? listData.voices : [];
      const norm = (s) => String(s || "").toLowerCase().replace(/[^a-z0-9]+/g, "");
      const target1 = norm(`KisahLayar_${voiceProfile.label}`);
      const target2 = norm(voiceProfile.label);
      const exact = voices.find((v) => {
        const vn = norm(v.name);
        return vn === target1 || (target2.length >= 4 && vn === target2);
      }) || voices.find((v) => {
        const vn = norm(v.name);
        return target2.length >= 5 && vn.includes(target2);
      });
      if (exact?.voice_id) {
        storedMap[cacheKey] = exact.voice_id;
        saveLocal(CLONED_ELEVEN_KEY_STORE, storedMap);
        return { voiceId: exact.voice_id, isRealClone: true, cloneNotice: null, fatalError: null };
      }
    } else {
      listVoicesErr = await extractElevenLabsError(listResp);
    }
  } catch (e) {
    listVoicesErr = e?.message || "network";
  }

  // 2. Upload & clone sample into ElevenLabs if custom voice audio exists
  let cloneNotice = null;
  if (voiceProfile.isCustom && voiceProfile.dataUrl) {
    try {
      const sampleResp = await fetch(voiceProfile.dataUrl);
      const sampleBlob = await sampleResp.blob();
      const lowerUrl = String(voiceProfile.dataUrl).toLowerCase();
      const isWav = sampleBlob.type.includes("wav") || lowerUrl.includes(".wav") || lowerUrl.includes("audio/wav");
      const ext = isWav ? "wav" : (sampleBlob.type.includes("ogg") ? "ogg" : "mp3");
      const form = new FormData();
      form.append("name", `KisahLayar_${voiceProfile.label}`.slice(0, 40));
      form.append("description", "Pembaca narasi kiriman KisahLayar");
      form.append("files", sampleBlob, `sample.${ext}`);
      const addResp = await fetch("https://api.elevenlabs.io/v1/voices/add", {
        method: "POST",
        headers: { "xi-api-key": elKey },
        body: form,
      });
      if (addResp.ok) {
        const added = await addResp.json();
        if (added?.voice_id) {
          storedMap[cacheKey] = added.voice_id;
          saveLocal(CLONED_ELEVEN_KEY_STORE, storedMap);
          return { voiceId: added.voice_id, isRealClone: true, cloneNotice: null, fatalError: null };
        }
      } else {
        cloneNotice = await extractElevenLabsError(addResp);
      }
    } catch (e) {
      cloneNotice = e?.message || "Gagal unggah sampel kloning";
    }
  }

  return {
    voiceId: curatedElevenVoiceIdForProfile(voiceProfile),
    isRealClone: false,
    cloneNotice: cloneNotice || listVoicesErr,
    fatalError: null,
  };
}

async function fetchElevenLabsSpeechBlob(elKey, voiceId, text) {
  return fetch(`https://api.elevenlabs.io/v1/text-to-speech/${voiceId}`, {
    method: "POST",
    headers: {
      "xi-api-key": elKey,
      "Content-Type": "application/json",
      "Accept": "audio/mpeg",
    },
    body: JSON.stringify({
      text,
      model_id: "eleven_multilingual_v2",
      voice_settings: { stability: 0.45, similarity_boost: 0.90 },
    }),
  });
}

async function syncCreditKeysLiveStatuses(quiet = false) {
  const elEntries = (state.creditKeys || []).filter(
    (k) => k && k.rawKey && (/^eleven/i.test(String(k.platform || "")) || String(k.rawKey).startsWith("sk_"))
  );
  if (!elEntries.length) return;
  let checked = 0;
  for (const k of elEntries) {
    try {
      const resp = await fetch("https://api.elevenlabs.io/v1/user/subscription", {
        headers: { "xi-api-key": String(k.rawKey).trim() },
      });
      if (resp.ok) {
        const sub = await resp.json();
        const limit = Number(sub.character_limit) || 0;
        const used = Number(sub.character_count) || 0;
        const rem = Math.max(0, limit - used);
        k.credits = rem;
        k.tier = sub.tier || "free";
        k.canClone = !!sub.can_use_instant_voice_cloning;
        k.statusLabel = `${String(k.tier).toUpperCase()} • Sisa ${rem.toLocaleString("id-ID")} karakter${k.canClone ? " • Kloning Aktif" : " • Free (Non-Kloning)"}`;
        checked++;
      } else {
        const errTxt = await extractElevenLabsError(resp);
        k.statusLabel = `Error (${errTxt})`;
        if (resp.status === 401 || /quota/i.test(errTxt)) {
          k.credits = 0;
        }
      }
    } catch {
      k.statusLabel = "Gagal terhubung ke server ElevenLabs";
    }
  }
  saveLocal("kl_credit_keys", state.creditKeys);
  renderCreditSummaries();
  renderPlatformAndKeys();
  if (state.activeQuickTool === "VOICE") renderQuickPanel();
  if (!quiet && checked > 0) {
    showToast(`Status & sisa kuota ${checked} kunci ElevenLabs diperbarui!`);
  }
}

async function playTestNarrationSentence(sampleText, voiceProfile) {
  stopAllNarrationPlayback();
  const { elKeys, oaiKeys } = findActiveTtsKeys();
  const keyErrors = [];
  let fallbackCandidate = null; // { key, voiceId, blob, cloneNotice }

  if (elKeys.length) {
    state.lastTtsDiagMessage = `Memproses suara "${voiceProfile.label}" via ElevenLabs...`;
    if (state.activeQuickTool === "VOICE") renderQuickPanel();

    for (let i = 0; i < elKeys.length; i++) {
      const elKey = elKeys[i];
      try {
        let resolved = await resolveOrCloneElevenVoiceId(elKey, voiceProfile);
        let resp = await fetchElevenLabsSpeechBlob(elKey, resolved.voiceId, sampleText);
        if (resp.status === 404 && resolved.isRealClone) {
          const storedMap = loadLocal(CLONED_ELEVEN_KEY_STORE, {});
          delete storedMap[`${voiceProfile.id}::${elKey.slice(-6)}`];
          saveLocal(CLONED_ELEVEN_KEY_STORE, storedMap);
          resolved = await resolveOrCloneElevenVoiceId(elKey, voiceProfile);
          resp = await fetchElevenLabsSpeechBlob(elKey, resolved.voiceId, sampleText);
        }
        if (resp.ok) {
          const blob = await resp.blob();
          if (resolved.isRealClone) {
            const url = URL.createObjectURL(blob);
            const audio = new Audio(url);
            audio.volume = 1.0;
            audio.onended = () => { try { URL.revokeObjectURL(url); } catch {} };
            activeExternalSpeechAudio = audio;
            await audio.play();
            state.lastTtsDiagMessage = `Kloning ElevenLabs aktif untuk "${voiceProfile.label}" (Kunci #${i + 1}).`;
            if (state.activeQuickTool === "VOICE") renderQuickPanel();
            showToast(`Membacakan tes dengan kloning suara asli "${voiceProfile.label}".`);
            return;
          } else if (!fallbackCandidate) {
            fallbackCandidate = { keyIdx: i + 1, blob, cloneNotice: resolved.cloneNotice };
          }
        } else {
          const err = await extractElevenLabsError(resp);
          keyErrors.push(`Kunci #${i + 1}: ${err}`);
        }
      } catch (e) {
        keyErrors.push(`Kunci #${i + 1}: ${e?.message || "network error"}`);
      }
    }

    // If a Free-tier ElevenLabs key succeeded on TTS even though /voices/add wasn't permitted, play it and explain honestly!
    if (fallbackCandidate) {
      const url = URL.createObjectURL(fallbackCandidate.blob);
      const audio = new Audio(url);
      audio.volume = 1.0;
      audio.onended = () => { try { URL.revokeObjectURL(url); } catch {} };
      activeExternalSpeechAudio = audio;
      await audio.play();
      const why = fallbackCandidate.cloneNotice || "paket Free ElevenLabs tidak mendukung kloning suara instan";
      state.lastTtsDiagMessage = `Suara ElevenLabs terdekat (${why}).`;
      if (state.activeQuickTool === "VOICE") renderQuickPanel();
      showToast(`ElevenLabs Kunci #${fallbackCandidate.keyIdx} aktif, tapi kloning ditolak (${why}). Memakai suara ElevenLabs terdekat.`);
      return;
    }
  }

  for (let i = 0; i < oaiKeys.length; i++) {
    try {
      const resp = await fetch("https://api.openai.com/v1/audio/speech", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${oaiKeys[i]}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          model: "tts-1",
          input: sampleText,
          voice: voiceProfile.preferMale ? "onyx" : "nova",
          response_format: "mp3",
        }),
      });
      if (resp.ok) {
        const blob = await resp.blob();
        const url = URL.createObjectURL(blob);
        const audio = new Audio(url);
        audio.volume = 1.0;
        audio.onended = () => { try { URL.revokeObjectURL(url); } catch {} };
        activeExternalSpeechAudio = audio;
        await audio.play();
        state.lastTtsDiagMessage = `Membacakan "${voiceProfile.label}" via OpenAI TTS.`;
        if (state.activeQuickTool === "VOICE") renderQuickPanel();
        showToast(`Membacakan contoh narasi via OpenAI TTS.`);
        return;
      }
      keyErrors.push(`OpenAI #${i + 1}: HTTP ${resp.status}`);
    } catch (e) {
      keyErrors.push(`OpenAI #${i + 1}: ${e?.message || "error"}`);
    }
  }

  speakTextWithProfile(sampleText, voiceProfile, null, { noClipFallback: true });
  if (elKeys.length || oaiKeys.length) {
    const errSummary = keyErrors.slice(0, 2).join(" | ") || "Gagal menghubungi ElevenLabs";
    state.lastTtsDiagMessage = `Semua kunci API TTS gagal (${errSummary}). Cek kuota lewat tombol Cek di Pengaturan.`;
    if (state.activeQuickTool === "VOICE") renderQuickPanel();
    showToast(`Kunci API TTS gagal: ${errSummary}. Beralih ke TTS perangkat.`);
  } else {
    state.lastTtsDiagMessage = voiceProfile.isCustom
      ? `Belum ada API ElevenLabs di Pengaturan — browser memutar TTS perangkat.`
      : "";
    if (state.activeQuickTool === "VOICE") renderQuickPanel();
    showToast(
      voiceProfile.isCustom
        ? `Tes baca "${voiceProfile.label}" memakai TTS Chrome (untuk kloning persis isi kunci ElevenLabs di Pengaturan atau pakai APK Android).`
        : `Membacakan contoh narasi dengan suara "${voiceProfile.label}".`
    );
  }
}

async function synthesizeExternalTtsBuffersForJob(job, voiceProfile) {
  const { elKeys, oaiKeys } = findActiveTtsKeys();
  if (!elKeys.length && !oaiKeys.length) return null;

  const AudioCtx = window.AudioContext || window.webkitAudioContext;
  const decodeCtx = new AudioCtx();
  const keyErrors = [];

  try {
    if (elKeys.length) {
      // Pre-resolve voice IDs per key once
      const resolvedPerKey = [];
      for (const elKey of elKeys) {
        const res = await resolveOrCloneElevenVoiceId(elKey, voiceProfile);
        resolvedPerKey.push({ elKey, ...res });
      }
      // Prefer real cloned keys first, then TTS-capable fallback keys
      const ordered = [
        ...resolvedPerKey.filter((r) => r.isRealClone),
        ...resolvedPerKey.filter((r) => !r.isRealClone),
      ];

      const buffers = [];
      let usedKeyIdx = 0;
      let anyCuratedFallback = false;
      for (const sc of job.scenes) {
        let decodedScene = null;
        while (usedKeyIdx < ordered.length && !decodedScene) {
          const entry = ordered[usedKeyIdx];
          try {
            const resp = await fetchElevenLabsSpeechBlob(entry.elKey, entry.voiceId, sc.narration);
            if (resp.ok) {
              const ab = await resp.arrayBuffer();
              decodedScene = await decodeCtx.decodeAudioData(ab.slice(0));
              if (!entry.isRealClone) anyCuratedFallback = true;
            } else {
              const err = await extractElevenLabsError(resp);
              keyErrors.push(err);
              usedKeyIdx++;
            }
          } catch (e) {
            keyErrors.push(e?.message || "network");
            usedKeyIdx++;
          }
        }
        if (!decodedScene) break;
        buffers.push(decodedScene);
      }

      if (buffers.length === job.scenes.length) {
        if (anyCuratedFallback) {
          const reason = ordered[0]?.cloneNotice || "paket Free ElevenLabs tidak mendukung kloning suara instan";
          state.lastTtsDiagMessage = `Video memakai suara ElevenLabs terdekat (${reason}).`;
        } else {
          state.lastTtsDiagMessage = `Video sukses memakai kloning ElevenLabs "${voiceProfile.label}".`;
        }
        try { await decodeCtx.close(); } catch {}
        return buffers;
      }
    }

    for (const oaiKey of oaiKeys) {
      try {
        const buffers = [];
        for (const sc of job.scenes) {
          const resp = await fetch("https://api.openai.com/v1/audio/speech", {
            method: "POST",
            headers: {
              "Authorization": `Bearer ${oaiKey}`,
              "Content-Type": "application/json",
            },
            body: JSON.stringify({
              model: "tts-1",
              input: sc.narration,
              voice: voiceProfile.preferMale ? "onyx" : "nova",
              response_format: "mp3",
            }),
          });
          if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
          const ab = await resp.arrayBuffer();
          buffers.push(await decodeCtx.decodeAudioData(ab.slice(0)));
        }
        try { await decodeCtx.close(); } catch {}
        return buffers;
      } catch (e) {
        keyErrors.push(`OpenAI: ${e?.message || "error"}`);
      }
    }
  } catch (e) {
    keyErrors.push(e?.message || "TTS error");
  }

  try { await decodeCtx.close(); } catch {}
  if (keyErrors.length) {
    state.lastTtsDiagMessage = `Kunci API TTS gagal (${keyErrors[0]}); video memakai TTS perangkat.`;
    showToast(`API TTS gagal: ${keyErrors[0]}. Video memakai TTS perangkat.`);
  }
  return null;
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

  stopAllNarrationPlayback();
  refreshSpeechVoicesCache();
  // Create/resume AudioContext immediately inside the click user-gesture before any async awaits
  const gestureAudioCtx = createOrResumeAudioContext();
  state.promptInput = prompt;
  syncMultiPromptFromInput(prompt);

  const selectedMultiCount = (state.parsedPromptParts || []).filter((p) => p.isSelected).length;
  const useMultiDraft = (state.parsedPromptParts || []).length >= 2 && selectedMultiCount > 0;
  const draft = (state.scriptDraft && (!useMultiDraft || state.scriptDraft.scenes.length === selectedMultiCount))
    ? state.scriptDraft
    : buildStoryDraft(prompt, useMultiDraft ? selectedMultiCount : state.targetVideoCount);
  state.scriptDraft = draft;
  renderScriptDraft();

  const voiceProfile = getActiveVoiceProfile();
  const isSeparate = state.batchOutputMode === "SEPARATE_FIVE" && draft.scenes.length > 1;
  const jobs = isSeparate
    ? draft.scenes.map((sc, i) => ({
        title: `[${i + 1}/${draft.scenes.length}] ${sc.title}`,
        scenes: [sc],
      }))
    : [{ title: draft.title, scenes: draft.scenes }];

  const persistentJob = {
    jobId: uid(),
    userId: state.currentUser?.uid || "local",
    status: "RUNNING",
    prompt,
    draft,
    jobs,
    isSeparate,
    templateId: state.selectedTemplateId,
    aspectRatio: state.aspectRatio,
    batchOutputMode: state.batchOutputMode,
    musicMood: state.musicMood,
    musicVolume: state.musicVolume,
    captionState: {
      font: state.captionFont,
      textShape: state.captionTextShape,
      color: state.captionColor,
      size: state.captionSize,
      boxStyle: state.captionBoxStyle,
      posX: state.captionPosX,
      posY: state.captionPosY,
    },
    voiceProfile: {
      isCustom: !!voiceProfile.isCustom,
      id: voiceProfile.id,
      label: voiceProfile.label,
      dataUrl: voiceProfile.dataUrl || null,
      preferMale: voiceProfile.preferMale !== false,
      pitch: voiceProfile.pitch,
      rate: voiceProfile.rate,
      medianF0Hz: voiceProfile.medianF0Hz || 145,
      elevenLabsVoiceId: voiceProfile.elevenLabsVoiceId || null,
    },
    importedMedia: state.importedMedia.map((m) => ({ dataUrl: m.dataUrl, name: m.name })),
    completedIndices: [],
    generatedProjectIds: [],
    createdAt: Date.now(),
  };

  await idbSaveJob(persistentJob);
  await executePersistentGenerationJob(persistentJob, gestureAudioCtx);
}

async function resumePendingJobsForUser(userId) {
  if (!userId || state.isGenerating) return;
  const pendingJobs = await idbLoadPendingJobsForUser(userId);
  if (!pendingJobs.length) return;
  const latestJob = pendingJobs[pendingJobs.length - 1];
  for (let i = 0; i < pendingJobs.length - 1; i++) {
    await idbDeleteJob(pendingJobs[i].jobId);
  }
  showToast("Melanjutkan proses generate video akun Anda yang sempat ditinggal...");
  await executePersistentGenerationJob(latestJob, null);
}

async function executePersistentGenerationJob(jobRecord, preUnlockedAudioCtx = null) {
  if (state.isGenerating) return;
  const targetUserId = jobRecord.userId;
  state.isGenerating = true;
  renderTopBar();

  const overlay = document.getElementById("renderOverlay");
  const titleEl = document.getElementById("renderStageTitle");
  const detailEl = document.getElementById("renderStageDetail");
  const barEl = document.getElementById("renderProgressBar");
  const pctEl = document.getElementById("renderPercentText");
  overlay.classList.remove("hidden");

  let wakeLock = null;
  try {
    if ("wakeLock" in navigator) {
      wakeLock = await navigator.wakeLock.request("screen");
    }
  } catch {}

  const prevSnapshot = {
    templateId: state.selectedTemplateId,
    aspectRatio: state.aspectRatio,
    musicMood: state.musicMood,
    musicVolume: state.musicVolume,
    captionFont: state.captionFont,
    captionTextShape: state.captionTextShape,
    captionColor: state.captionColor,
    captionSize: state.captionSize,
    captionBoxStyle: state.captionBoxStyle,
    captionPosX: state.captionPosX,
    captionPosY: state.captionPosY,
  };

  try {
    const jobs = Array.isArray(jobRecord.jobs) ? jobRecord.jobs : [];
    const voiceProfile = jobRecord.voiceProfile || getActiveVoiceProfile();
    const isSeparate = !!jobRecord.isSeparate;
    state.selectedTemplateId = jobRecord.templateId || state.selectedTemplateId;
    state.aspectRatio = jobRecord.aspectRatio || state.aspectRatio;
    if (jobRecord.musicMood) state.musicMood = jobRecord.musicMood;
    if (typeof jobRecord.musicVolume === "number") state.musicVolume = jobRecord.musicVolume;
    if (jobRecord.captionState) {
      const cs = jobRecord.captionState;
      if (cs.font) state.captionFont = cs.font;
      if (cs.textShape) state.captionTextShape = cs.textShape;
      if (cs.color) state.captionColor = cs.color;
      if (typeof cs.size === "number") state.captionSize = cs.size;
      if (cs.boxStyle) state.captionBoxStyle = cs.boxStyle;
      if (typeof cs.posX === "number") state.captionPosX = cs.posX;
      if (typeof cs.posY === "number") state.captionPosY = cs.posY;
    }

    const loadedImgs = [];
    for (const item of (jobRecord.importedMedia || [])) {
      try {
        loadedImgs.push(await loadImage(item.dataUrl));
      } catch {}
    }

    const completedSet = new Set(jobRecord.completedIndices || []);
    const results = [];
    for (let j = 0; j < jobs.length; j++) {
      if (completedSet.has(j)) continue;
      const job = jobs[j];
      titleEl.textContent = isSeparate
        ? `Merakit Video ${j + 1}/${jobs.length}`
        : `Merakit Video Komplit (${job.scenes.length} Adegan)`;
      detailEl.textContent = `Suara ${voiceProfile.label}: ${job.scenes[0]?.narration?.slice(0, 48) || job.title}`;

      const basePct = j / Math.max(1, jobs.length);
      const stepWeight = 1 / Math.max(1, jobs.length);

      const rendered = await renderJobToWebmAndGif(
        job,
        loadedImgs,
        voiceProfile,
        (p) => {
          const total = Math.round((basePct + p * stepWeight) * 100);
          barEl.style.width = `${total}%`;
          pctEl.textContent = `${total}%`;
        },
        j === 0 ? preUnlockedAudioCtx : null
      );

      const projId = `${jobRecord.jobId}_v${j + 1}`;
      const proj = {
        id: projId,
        firestoreDocId: projId,
        userId: targetUserId,
        title: job.title,
        prompt: jobRecord.prompt,
        templateId: state.selectedTemplateId,
        aspectRatio: state.aspectRatio,
        durationMs: rendered.durationMs,
        sceneMs: rendered.sceneMs,
        sceneDurationsMs: rendered.sceneDurationsMs,
        scenes: job.scenes,
        voiceProfile,
        hasBakedVoiceAudio: rendered.hasBakedVoiceAudio,
        videoUrl: rendered.videoUrl,
        videoBlob: rendered.videoBlob,
        gifUrl: rendered.gifUrl,
        gifBlob: rendered.gifBlob,
        createdAt: Date.now(),
      };
      results.push(proj);

      // Persist immediately per completed output so exiting at any time keeps results for this account
      await idbSaveProject(targetUserId, proj);
      await saveProjectToFirestore(targetUserId, proj);
      completedSet.add(j);
      jobRecord.completedIndices = Array.from(completedSet);
      jobRecord.generatedProjectIds = [...(jobRecord.generatedProjectIds || []), projId];
      await idbSaveJob(jobRecord);

      if (state.currentUser?.uid === targetUserId) {
        mergeSavedProjects([proj]);
        state.activeProject = proj;
      }
    }

    await idbDeleteJob(jobRecord.jobId);

    if (state.currentUser?.uid === targetUserId) {
      const existingBatch = state.savedProjects.filter((p) => (jobRecord.generatedProjectIds || []).includes(p.id));
      const finalBatch = existingBatch.length ? existingBatch : results;
      state.batchProjects = finalBatch;
      state.activeProject = finalBatch[0] || state.activeProject;
      showToast(
        finalBatch.length > 1
          ? `${finalBatch.length} Video Terpisah siap diputar & tersimpan di akun Anda!`
          : `Video Komplit + GIF siap diputar & tersimpan di akun Anda!`
      );
    } else {
      Object.assign(state, prevSnapshot);
    }
  } catch (err) {
    console.error("Generate error:", err);
    try { await preUnlockedAudioCtx?.close(); } catch {}
    showToast("Gagal merakit video: " + (err?.message || "Coba lagi"));
  } finally {
    try { await wakeLock?.release(); } catch {}
    overlay.classList.add("hidden");
    state.isGenerating = false;
    renderAll();
  }
}

async function renderJobToWebmAndGif(job, loadedImgs, voiceProfile, onProgress, preUnlockedAudioCtx = null) {
  const dims = getAspectDimensions(state.aspectRatio);
  const width = dims.renderW;
  const height = dims.renderH;
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d");

  const template = TEMPLATES.find((t) => t.id === state.selectedTemplateId) || TEMPLATES[0];

  // Try real ElevenLabs / OpenAI speech buffers if API key configured
  const externalVoiceBuffers = await synthesizeExternalTtsBuffersForJob(job, voiceProfile);
  const hasBakedVoiceAudio = !!(externalVoiceBuffers && externalVoiceBuffers.length === job.scenes.length);

  // Use generous per-scene timing so spoken narration fits comfortably
  const sceneDurationsMs = job.scenes.map((sc, idx) => {
    if (hasBakedVoiceAudio && externalVoiceBuffers[idx]) {
      return Math.max(2400, Math.round(externalVoiceBuffers[idx].duration * 1000) + 400);
    }
    const wordCount = (sc.narration || "").split(/\s+/).filter(Boolean).length;
    return Math.min(7500, Math.max(3600, Math.round((wordCount / 2.6) * 1000)));
  });
  const totalMs = sceneDurationsMs.reduce((a, b) => a + b, 0);
  const fps = 20;
  const totalFrames = Math.max(10, Math.round((totalMs / 1000) * fps));

  const stream = canvas.captureStream(fps);
  const audioCtx = preUnlockedAudioCtx || createOrResumeAudioContext();
  try { await audioCtx.resume(); } catch {}
  const dest = audioCtx.createMediaStreamDestination();
  const masterGain = audioCtx.createGain();
  masterGain.gain.value = 0.95;
  masterGain.connect(dest);

  // Schedule baked voice audio if synthesized via ElevenLabs/OpenAI
  if (hasBakedVoiceAudio) {
    let cursorSec = 0.15;
    externalVoiceBuffers.forEach((buf, idx) => {
      const src = audioCtx.createBufferSource();
      src.buffer = buf;
      src.connect(masterGain);
      src.start(audioCtx.currentTime + cursorSec);
      cursorSec += sceneDurationsMs[idx] / 1000;
    });
  }

  // Schedule rich, audible Nusantara mood soundtrack across scenes
  if (state.musicMood !== "NONE") {
    const musicGain = audioCtx.createGain();
    const vol = hasBakedVoiceAudio
      ? Math.max(0.14, state.musicVolume * 0.32)
      : Math.min(0.28, Math.max(0.12, state.musicVolume * 0.45));
    musicGain.gain.value = vol;
    musicGain.connect(masterGain);

    let offsetSec = 0;
    job.scenes.forEach((sc, idx) => {
      const durSec = sceneDurationsMs[idx] / 1000;
      const mood = state.musicMood === "AUTO" ? sc.mood : state.musicMood;
      const chord = mood === "SAD" ? [220, 261.63, 329.63]
        : mood === "TENSE" ? [146.83, 174.61, 220]
        : mood === "HAPPY" ? [261.63, 329.63, 392, 523.25]
        : mood === "EPIC" ? [196, 293.66, 392]
        : [174.61, 220, 261.63, 329.63];

      chord.forEach((freq, noteIdx) => {
        const osc = audioCtx.createOscillator();
        const noteGain = audioCtx.createGain();
        osc.type = mood === "TENSE" ? "sawtooth" : "triangle";
        osc.frequency.value = freq;
        const startT = audioCtx.currentTime + offsetSec + noteIdx * 0.18;
        const endT = audioCtx.currentTime + offsetSec + durSec;
        noteGain.gain.setValueAtTime(0.001, startT);
        noteGain.gain.exponentialRampToValueAtTime(0.28 / chord.length, startT + 0.18);
        noteGain.gain.exponentialRampToValueAtTime(0.001, Math.max(startT + 0.25, endT));
        osc.connect(noteGain);
        noteGain.connect(musicGain);
        osc.start(startT);
        osc.stop(Math.max(startT + 0.3, endT + 0.05));
      });
      offsetSec += durSec;
    });
  }

  const combinedStream = new MediaStream([
    ...stream.getVideoTracks(),
    ...dest.stream.getAudioTracks(),
  ]);

  const mimeType = ["video/webm;codecs=vp9,opus", "video/webm;codecs=vp8,opus", "video/webm"]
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

  for (let f = 0; f < totalFrames; f++) {
    const elapsedMs = (f / fps) * 1000;
    let accMs = 0;
    let scIdx = 0;
    for (let s = 0; s < sceneDurationsMs.length; s++) {
      if (elapsedMs < accMs + sceneDurationsMs[s] || s === sceneDurationsMs.length - 1) {
        scIdx = s;
        break;
      }
      accMs += sceneDurationsMs[s];
    }
    const sc = job.scenes[scIdx];
    const localProgress = Math.min(1, Math.max(0, (elapsedMs - accMs) / sceneDurationsMs[scIdx]));

    drawSceneFrame(ctx, width, height, template, sc, loadedImgs[scIdx % Math.max(1, loadedImgs.length)], localProgress);

    onProgress(f / totalFrames);
    await new Promise((r) => setTimeout(r, 1000 / fps));
  }

  recorder.stop();
  await stopPromise;
  try { await audioCtx.close(); } catch {}

  const videoBlob = new Blob(chunks, { type: mimeType || "video/webm" });
  const videoUrl = URL.createObjectURL(videoBlob);
  const gifBlob = await canvasToPngOrGifBlob(canvas);
  const gifUrl = URL.createObjectURL(gifBlob);

  return {
    videoBlob,
    videoUrl,
    gifBlob,
    gifUrl,
    durationMs: totalMs,
    sceneMs: sceneDurationsMs[0] || 4000,
    sceneDurationsMs,
    hasBakedVoiceAudio,
  };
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

  const cx = w * Math.min(0.95, Math.max(0.05, state.captionPosX));
  const cy = h * Math.min(0.95, Math.max(0.05, state.captionPosY));
  const maxWidth = w * 0.86;
  const words = text.split(/\s+/).filter(Boolean);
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
  const totalBlockH = lines.length * lineH;
  const padEdge = Math.max(14, Math.round(w * 0.025));
  const widestLine = lines.length ? Math.max(...lines.map((l) => ctx.measureText(l).width)) : 60;
  const halfTextWidth = Math.min(w * 0.46, widestLine / 2 + padEdge);
  const clampedCenterX = Math.min(w - halfTextWidth, Math.max(halfTextWidth, cx));
  const clampedCenterY = Math.min(h - totalBlockH / 2 - padEdge, Math.max(totalBlockH / 2 + padEdge, cy));
  const startY = clampedCenterY - ((lines.length - 1) * lineH) / 2;

  if (state.captionBoxStyle !== "MINIMAL_SHADOW") {
    const boxW = Math.min(w - 16, Math.min(maxWidth + 28, widestLine + 28));
    const boxH = totalBlockH + 14;
    ctx.fillStyle = state.captionBoxStyle === "HIGHLIGHT_GOLD" ? "rgba(232,184,78,0.32)" : "rgba(12,12,12,0.68)";
    const bx = Math.min(w - boxW - 8, Math.max(8, clampedCenterX - boxW / 2));
    const by = Math.min(h - boxH - 8, Math.max(8, clampedCenterY - boxH / 2));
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

  const darkText = isDarkHexColor(state.captionColor);
  if (state.captionBoxStyle === "MINIMAL_SHADOW") {
    ctx.lineJoin = "round";
    ctx.lineWidth = Math.max(2.5, pxSize * 0.14);
    ctx.strokeStyle = darkText ? "rgba(255, 248, 236, 0.94)" : "rgba(13, 9, 6, 0.88)";
    lines.forEach((l, idx) => {
      ctx.strokeText(l, clampedCenterX, startY + idx * lineH);
    });
  }

  ctx.shadowColor = darkText ? "rgba(255, 255, 255, 0.55)" : "rgba(0,0,0,0.92)";
  ctx.shadowBlur = 7;
  ctx.fillStyle = state.captionColor;
  lines.forEach((l, idx) => {
    ctx.fillText(l, clampedCenterX, startY + idx * lineH);
  });
  ctx.shadowBlur = 0;
}

// =========================================================================
// Direct Free Download (No Payment / QRIS Gate)
// =========================================================================
function requestDownload(targetType, projectOrBatch) {
  if (isAccountDisabled()) {
    showToast("Akses akun Anda sedang dinonaktifkan oleh Admin.");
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

// =========================================================================
// Rendering UI
// =========================================================================
function renderAuthGate() {
  const signedIn = !!state.currentUser;
  const gateEl = document.getElementById("authGateScreen");
  const shellEl = document.getElementById("appShell");
  if (gateEl) gateEl.classList.toggle("hidden", signedIn);
  if (shellEl) shellEl.classList.toggle("hidden", !signedIn);
}

function renderAll() {
  renderAuthGate();
  renderTopBar();
  renderBanners();
  renderPreviewCanvas();
  renderQuickToolbar();
  renderQuickPanel();
  renderActiveResultBox();
  renderMultiPromptBox();
  renderPromptPresets();
  renderScriptDraft();
  renderCreditSummaries();
  renderGalleryTab();
  renderSettingsAccountAndAdmin();
}

function renderTopBar() {
  const cfg = state.appConfig;
  document.getElementById("topAppTitle").textContent = cfg.appTitle || "Studio Video Sejarah";
  const count = Math.max(1, Number(state.targetVideoCount) || 5);
  const modeStr = state.batchOutputMode === "SEPARATE_FIVE" ? `${count} Terpisah` : "Komplit";
  const defaultSub = `MP4 ${state.aspectRatio}${state.animateImagesAsGif ? " + GIF" : ""} • ${modeStr} • ${state.economyMode ? "Hemat" : "API"}`;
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

function getOverlayDisplayNarration() {
  if (state.activeProject?.scenes?.length) {
    const videoEl = document.getElementById("previewVideoPlayer");
    const timeMs = Math.max(0, ((videoEl && !Number.isNaN(videoEl.currentTime)) ? videoEl.currentTime : 0) * 1000);
    const scIdx = Math.max(0, resolveSceneIndexAtTimeMs(state.activeProject, timeMs));
    return state.activeProject.scenes[scIdx]?.narration || state.activeProject.scenes[0]?.narration || "";
  }
  const slides = resolvePreviewSlides();
  const idx = Math.min(Math.max(0, state.previewPanelIdx), Math.max(0, slides.length - 1));
  return slides[idx]?.narration || `${state.promptInput || "Kisah Sejarah"} — geser teks dengan jari Anda.`;
}

function renderPreviewCanvas() {
  const stage = document.getElementById("previewStage");
  const canvas = document.getElementById("previewCanvas");
  const videoEl = document.getElementById("previewVideoPlayer");
  const gifPill = document.getElementById("previewGifBadge");
  const captionEl = document.getElementById("captionOverlay");
  const pagerEl = document.getElementById("previewPanelPager");
  const pagerIndEl = document.getElementById("previewPanelIndicator");
  const prevBtn = document.getElementById("previewPrevPanelBtn");
  const nextBtn = document.getElementById("previewNextPanelBtn");

  stage.classList.toggle("portrait", state.aspectRatio === "9:16");
  stage.classList.toggle("fb-feed", state.aspectRatio === "4:5");
  stage.classList.toggle("square", state.aspectRatio === "1:1");
  const template = TEMPLATES.find((t) => t.id === state.selectedTemplateId) || TEMPLATES[0];
  document.getElementById("previewMetaLabel").textContent = `${template.title} • ${state.aspectRatio}`;

  const slides = resolvePreviewSlides();
  if (state.previewPanelIdx >= slides.length) state.previewPanelIdx = Math.max(0, slides.length - 1);
  if (state.previewPanelIdx < 0) state.previewPanelIdx = 0;

  if (state.activeProject && state.activeProject.videoUrl) {
    canvas.classList.add("hidden");
    videoEl.classList.remove("hidden");
    videoEl.muted = false;
    videoEl.volume = 1.0;
    if (videoEl.src !== state.activeProject.videoUrl) {
      stopAllNarrationPlayback();
      videoEl.src = state.activeProject.videoUrl;
    }
    if (pagerEl) pagerEl.classList.add("hidden");
  } else {
    videoEl.classList.add("hidden");
    canvas.classList.remove("hidden");
    const dims = getAspectDimensions(state.aspectRatio);
    const w = dims.previewW;
    const h = dims.previewH;
    if (canvas.width !== w || canvas.height !== h) {
      canvas.width = w;
      canvas.height = h;
    }
    const ctx = canvas.getContext("2d");
    const slide = slides[state.previewPanelIdx] || { imageUrl: null, narration: "", mood: "CALM" };
    const seq = ++previewDrawSeq;
    if (slide.imageUrl) {
      loadImage(slide.imageUrl).then((img) => {
        if (seq !== previewDrawSeq) return;
        drawSceneFrame(ctx, w, h, template, { mood: slide.mood, narration: "" }, img, 0.3);
      }).catch(() => {});
    } else {
      drawSceneFrame(ctx, w, h, template, { mood: slide.mood, narration: "" }, null, 0.35);
    }
    gifPill.classList.toggle("hidden", !state.animateImagesAsGif);
    gifPill.textContent = `Versi GIF: ${moodBadgeText(slide.mood)}`;

    if (pagerEl) {
      const showPager = slides.length >= 2;
      pagerEl.classList.toggle("hidden", !showPager);
      if (showPager && pagerIndEl) {
        pagerIndEl.textContent = `Panel ${state.previewPanelIdx + 1} / ${slides.length}`;
        if (prevBtn) prevBtn.disabled = state.previewPanelIdx <= 0;
        if (nextBtn) nextBtn.disabled = state.previewPanelIdx >= slides.length - 1;
      }
    }
  }

  // Update interactive draggable caption overlay (shows only the active panel's narration)
  const showOverlay = !state.activeProject || state.activeQuickTool === "TEXT";
  const darkInk = isDarkHexColor(state.captionColor);
  captionEl.className = `caption-overlay box-${state.captionBoxStyle}${showOverlay ? "" : " hidden"}${state.activeQuickTool === "TEXT" ? " editing" : ""}${darkInk ? " dark-ink" : ""}`;
  captionEl.style.left = `${(Math.min(0.98, Math.max(0.02, state.captionPosX)) * 100).toFixed(1)}%`;
  captionEl.style.top = `${(Math.min(0.98, Math.max(0.02, state.captionPosY)) * 100).toFixed(1)}%`;
  captionEl.style.fontSize = `${state.captionSize}px`;
  captionEl.style.color = state.captionColor;
  captionEl.style.fontWeight = state.captionTextShape === "BOLD" ? "800" : "600";
  captionEl.style.fontStyle = state.captionTextShape === "ITALIC" ? "italic" : "normal";
  captionEl.style.fontFamily = state.captionFont === "JetBrains Mono"
    ? "monospace"
    : state.captionFont === "Cinzel"
      ? "Georgia, serif"
      : "system-ui, sans-serif";

  let sample = getOverlayDisplayNarration();
  if (state.captionTextShape === "UPPERCASE") sample = sample.toUpperCase();
  const overlayTextSpan = document.getElementById("captionOverlayText");
  if (overlayTextSpan) {
    overlayTextSpan.textContent = sample;
  } else {
    captionEl.textContent = sample;
  }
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
    const curProfile = getActiveVoiceProfile();
    const { elKeys, oaiKeys } = findActiveTtsKeys();
    const statusHint = state.lastTtsDiagMessage
      ? state.lastTtsDiagMessage
      : elKeys.length
        ? `${elKeys.length} kunci ElevenLabs aktif • siap membacakan narasi sesuai "${curProfile.label}".`
        : oaiKeys.length
          ? `${oaiKeys.length} kunci OpenAI TTS aktif.`
          : `Ketuk chip suara untuk dengar rekaman asli. Tambah kunci ElevenLabs di Pengaturan agar "Tes Baca" & "Generate" di browser memakai suara kloning persis.`;
    panel.innerHTML = `
      <div class="row-between card-row-between">
        <strong style="color:var(--primary);">🎙 Pembaca Narasi (${state.customVoices.length + BUILTIN_VOICES.length})</strong>
        <div class="row-gap" style="gap:6px;">
          <button class="btn btn-soft" style="min-height:32px;padding:4px 9px;font-size:10.5px;" id="testNarrationSentenceBtn" type="button">
            🗣 Tes Baca
          </button>
          <label class="btn btn-emerald" style="min-height:32px;padding:4px 10px;cursor:pointer;">
            + Kirim Suara
            <input type="file" id="uploadVoiceInput" accept="audio/*" multiple class="hidden" />
          </label>
        </div>
      </div>
      <div class="muted" style="font-size:10.5px;">Suara aktif: <strong>${curProfile.label}</strong> (${curProfile.preferMale ? "Laki-laki" : "Perempuan"}) • ~${Math.round(curProfile.medianF0Hz || 145)} Hz</div>
      <div class="muted" style="font-size:10px;line-height:1.35;padding:5px 8px;border-radius:8px;background:rgba(255,255,255,0.04);">${statusHint}</div>
      <div id="customVoicesChips" class="chips-row"></div>
      <div id="builtinVoicesRow" class="chips-row"></div>
    `;
    document.getElementById("testNarrationSentenceBtn").onclick = () => {
      const p = getActiveVoiceProfile();
      const firstScene = state.scriptDraft?.scenes?.[0]?.narration;
      const sampleText = firstScene || `${state.promptInput || "Malin Kundang"}. Inilah pembacaan narasi menggunakan suara ${p.label}.`;
      playTestNarrationSentence(sampleText, p);
    };
    document.getElementById("uploadVoiceInput").onchange = async (e) => {
      const files = Array.from(e.target.files || []);
      if (!files.length) return;
      for (const f of files) {
        const dataUrl = await readFileAsDataUrl(f);
        const entry = {
          id: uid(),
          label: f.name.replace(/\.[^.]+$/, "").slice(0, 28),
          dataUrl,
          preferMale: true,
          pitch: 0.94,
          rate: 0.98,
          medianF0Hz: 145,
          bundled: false,
        };
        analyzeAndUpdateWebVoiceEntry(entry);
        state.customVoices.unshift(entry);
        state.selectedCustomVoiceId = entry.id;
        saveLocal("kl_selected_custom_voice_id", entry.id);
      }
      persistUploadedCustomVoices();
      renderQuickToolbar();
      renderQuickPanel();
      showToast(`${files.length} suara kiriman siap sebagai pembaca narasi!`);
    };

    const customWrap = document.getElementById("customVoicesChips");
    state.customVoices.forEach((cv) => {
      const active = state.selectedCustomVoiceId === cv.id;
      const b = document.createElement("button");
      b.className = `chip ${active ? "active" : "emerald"}`;
      b.textContent = `🎤 ${cv.label}`;
      b.onclick = () => {
        state.selectedCustomVoiceId = cv.id;
        saveLocal("kl_selected_custom_voice_id", cv.id);
        previewCustomVoiceEntry(cv);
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
        saveLocal("kl_selected_custom_voice_id", null);
        saveLocal("kl_selected_voice_id", v.id);
        previewVoiceSpeech(v);
        renderQuickToolbar();
        renderQuickPanel();
      };
      builtinWrap.appendChild(b);
    });
  } else if (tool === "RATIO") {
    panel.innerHTML = `
      <strong style="color:var(--primary);">📐 Pilih Ukuran Video (YouTube, Reels &amp; Facebook)</strong>
      <div class="grid-2">
        <button class="btn ${state.aspectRatio === "9:16" ? "btn-primary" : "btn-soft"}" id="pickRatio916">📱 9:16 Reels / TikTok</button>
        <button class="btn ${state.aspectRatio === "16:9" ? "btn-primary" : "btn-soft"}" id="pickRatio169">🖥 16:9 YouTube</button>
        <button class="btn ${state.aspectRatio === "4:5" ? "btn-primary" : "btn-soft"}" id="pickRatio45">📘 4:5 Facebook Feed</button>
        <button class="btn ${state.aspectRatio === "1:1" ? "btn-primary" : "btn-soft"}" id="pickRatio11">🟦 1:1 Facebook Kotak</button>
      </div>
    `;
    document.getElementById("pickRatio916").onclick = () => { state.aspectRatio = "9:16"; renderAll(); };
    document.getElementById("pickRatio169").onclick = () => { state.aspectRatio = "16:9"; renderAll(); };
    document.getElementById("pickRatio45").onclick = () => { state.aspectRatio = "4:5"; renderAll(); };
    document.getElementById("pickRatio11").onclick = () => { state.aspectRatio = "1:1"; renderAll(); };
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
      <strong style="color:var(--primary);">🔢 Jumlah Video / Bagian (Tanpa Batas)</strong>
      <div class="chips-row" id="countPresetsRow"></div>
      <input type="number" id="quickCountInput" min="1" value="${state.targetVideoCount}" />
    `;
    const row = document.getElementById("countPresetsRow");
    [1, 3, 5, 8, 10, 20, 30, 50].forEach((n) => {
      const b = document.createElement("button");
      b.className = `chip${state.targetVideoCount === n ? " active" : ""}`;
      b.textContent = `${n} Video`;
      b.onclick = () => { state.targetVideoCount = n; state.scriptDraft = null; renderAll(); };
      row.appendChild(b);
    });
    document.getElementById("quickCountInput").oninput = (e) => {
      const v = Math.max(1, parseInt(e.target.value || "1", 10) || 1);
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
      <label class="field-label" id="captionSizeSliderLabel">Ukuran Teks: ${state.captionSize}px (Geser teks atau tarik sudut ⤢ di layar)</label>
      <input type="range" id="captionSizeSlider" min="10" max="32" value="${state.captionSize}" />
      <div class="chips-row" id="captionShapeChips"></div>
      <div class="chips-row" id="captionBoxChips"></div>
      <label class="field-label">Warna Teks (termasuk Hitam &amp; Bebas Pilih)</label>
      <div class="chips-row" id="captionColorChips" style="align-items:center;"></div>
      <button class="btn btn-soft" id="resetCaptionPosBtn">↺ Reset Posisi Teks</button>
    `;
    document.getElementById("captionSizeSlider").oninput = (e) => {
      state.captionSize = Number(e.target.value);
      const lbl = document.getElementById("captionSizeSliderLabel");
      if (lbl) lbl.textContent = `Ukuran Teks: ${state.captionSize}px (Geser teks atau tarik sudut ⤢ di layar)`;
      saveCaptionStylePrefs();
      renderPreviewCanvas();
    };
    const shapeRow = document.getElementById("captionShapeChips");
    [["NORMAL", "Normal"], ["BOLD", "Tebal"], ["ITALIC", "Miring"], ["UPPERCASE", "Kapital"]].forEach(([id, lbl]) => {
      const b = document.createElement("button");
      b.className = `chip${state.captionTextShape === id ? " active" : ""}`;
      b.textContent = lbl;
      b.onclick = () => { state.captionTextShape = id; saveCaptionStylePrefs(); renderQuickPanel(); renderPreviewCanvas(); };
      shapeRow.appendChild(b);
    });
    const boxRow = document.getElementById("captionBoxChips");
    [["MINIMAL_SHADOW", "Tanpa Kotak"], ["HIGHLIGHT_GOLD", "Sorot Emas"], ["PILL_DARK", "Kotak Gelap"]].forEach(([id, lbl]) => {
      const b = document.createElement("button");
      b.className = `chip${state.captionBoxStyle === id ? " active" : ""}`;
      b.textContent = lbl;
      b.onclick = () => { state.captionBoxStyle = id; saveCaptionStylePrefs(); renderQuickPanel(); renderPreviewCanvas(); };
      boxRow.appendChild(b);
    });
    const colorRow = document.getElementById("captionColorChips");
    CAPTION_COLORS.forEach(({ hex, label }) => {
      const b = document.createElement("button");
      b.type = "button";
      b.className = "chip";
      b.title = label;
      const selected = String(state.captionColor || "").toLowerCase() === hex.toLowerCase();
      b.style.background = hex;
      b.style.color = isDarkHexColor(hex) ? "#FFFFFF" : "#111111";
      b.style.border = selected ? "2.5px solid var(--primary)" : "1px solid rgba(255,255,255,0.35)";
      b.style.padding = "5px 8px";
      b.style.fontSize = "10px";
      b.textContent = selected ? `✓ ${label}` : label;
      b.onclick = () => {
        state.captionColor = hex;
        saveCaptionStylePrefs();
        renderQuickPanel();
        renderPreviewCanvas();
      };
      colorRow.appendChild(b);
    });
    const customPickerWrap = document.createElement("label");
    customPickerWrap.className = "chip";
    customPickerWrap.style.display = "inline-flex";
    customPickerWrap.style.alignItems = "center";
    customPickerWrap.style.gap = "5px";
    customPickerWrap.style.cursor = "pointer";
    customPickerWrap.innerHTML = `<input type="color" id="captionCustomColorPicker" value="${/^#[0-9A-Fa-f]{6}$/.test(state.captionColor || "") ? state.captionColor : "#FFF7E6"}" style="width:20px;height:20px;border:none;background:none;padding:0;cursor:pointer;" /> <span>Warna Lain</span>`;
    customPickerWrap.querySelector("input").oninput = (e) => {
      state.captionColor = e.target.value.toUpperCase();
      saveCaptionStylePrefs();
      renderPreviewCanvas();
    };
    colorRow.appendChild(customPickerWrap);

    document.getElementById("resetCaptionPosBtn").onclick = () => {
      state.captionPosX = 0.5;
      state.captionPosY = 0.84;
      saveCaptionStylePrefs();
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
      if (!files.length) return;
      let addedCount = 0;
      let splitCollageCount = 0;
      for (const f of files) {
        const tiles = await autoSplitCollageFile(f);
        if (tiles.length > 1) splitCollageCount += tiles.length;
        addedCount += tiles.length;
        state.importedMedia.push(...tiles);
      }
      e.target.value = "";
      if (state.importedMedia.length >= 2 && (state.parsedPromptParts || []).length < 2) {
        state.targetVideoCount = state.importedMedia.length;
        state.scriptDraft = null;
      }
      state.activeProject = null;
      state.previewPanelIdx = 0;
      if (splitCollageCount > 1) {
        showToast(`Kolase berhasil dipotong menjadi ${splitCollageCount} panel! Total ${state.importedMedia.length} gambar siap.`);
      } else {
        showToast(`${addedCount} gambar ditambahkan (${state.importedMedia.length} total).`);
      }
      renderAll();
    };
    document.getElementById("sendPromptGeminiBtn").onclick = sendCurrentPromptToGemini;
    const grid = document.getElementById("importedMediaGrid");
    state.importedMedia.forEach((m) => {
      const div = document.createElement("div");
      div.className = "media-thumb-item";
      div.innerHTML = `<img src="${m.dataUrl}" alt="${m.name}" /><button class="media-thumb-remove" type="button">✕</button>`;
      div.querySelector("button").onclick = () => {
        state.importedMedia = state.importedMedia.filter((x) => x.id !== m.id);
        state.previewPanelIdx = Math.min(state.previewPanelIdx, Math.max(0, state.importedMedia.length - 1));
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
  const statusEl = document.getElementById("activeNarratorStatusLabel");

  if (!state.activeProject) {
    box.classList.add("hidden");
    return;
  }
  box.classList.remove("hidden");
  const vp = state.activeProject.voiceProfile || getActiveVoiceProfile();
  if (statusEl) {
    statusEl.textContent = state.activeProject.hasBakedVoiceAudio
      ? `🔊 Suara terekam di video: ${vp.label}`
      : `🔊 Pratinjau narasi: ${vp.label} (untuk suara terekam di file unduhan web, pasang API ElevenLabs/OpenAI di Pengaturan)`;
  }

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
      syncMultiPromptFromInput(p);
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
    proBadge.textContent = "ADMIN";
    proBadge.className = "status-pill pro";
  } else if (isAccountDisabled()) {
    proBadge.textContent = "NONAKTIF";
    proBadge.className = "status-pill disabled";
  } else {
    proBadge.textContent = "GRATIS";
    proBadge.className = "status-pill pro";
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
    const hasPlayableBlob = !!proj.videoUrl;
    card.innerHTML = `
      <div class="card-row-between">
        <div>
          <div style="font-weight:700;">${proj.title}</div>
          <div class="muted">${proj.aspectRatio || "16:9"} • ${(proj.durationMs / 1000).toFixed(0)}d${hasPlayableBlob ? "" : " • Tersinkron Akun"}</div>
        </div>
      </div>
      <div class="row-gap">
        ${
          hasPlayableBlob
            ? `<button class="btn btn-emerald flex-1 play-btn">▶ Putar</button>
               <button class="btn btn-primary flex-1 dl-mp4-btn">⬇ Unduh</button>
               <button class="btn btn-soft dl-gif-btn">GIF</button>`
            : `<button class="btn btn-primary flex-1 rebuild-btn">🎞 Buka &amp; Render Video</button>`
        }
        <button class="btn btn-danger del-btn">🗑</button>
      </div>
    `;
    if (hasPlayableBlob) {
      card.querySelector(".play-btn").onclick = () => {
        state.activeProject = proj;
        switchTab("video");
        renderAll();
      };
      card.querySelector(".dl-mp4-btn").onclick = () => requestDownload("MP4", proj);
      card.querySelector(".dl-gif-btn").onclick = () => requestDownload("GIF", proj);
    } else {
      card.querySelector(".rebuild-btn").onclick = async () => {
        state.promptInput = proj.prompt || proj.title;
        const promptInputEl = document.getElementById("promptInput");
        if (promptInputEl) promptInputEl.value = state.promptInput;
        state.selectedTemplateId = proj.templateId || state.selectedTemplateId;
        state.aspectRatio = proj.aspectRatio || state.aspectRatio;
        if (Array.isArray(proj.scenes) && proj.scenes.length) {
          state.scriptDraft = {
            title: proj.title,
            fullNarration: proj.scenes.map((s) => s.narration).join(" "),
            scenes: proj.scenes,
          };
        }
        switchTab("video");
        renderAll();
        await generateVideosNow();
      };
    }
    card.querySelector(".del-btn").onclick = async () => {
      state.savedProjects = state.savedProjects.filter((p) => p.id !== proj.id);
      if (state.activeProject?.id === proj.id) state.activeProject = null;
      await idbDeleteProject(proj.id);
      if (db && state.currentUser?.uid && (proj.firestoreDocId || proj.id)) {
        try {
          await deleteDoc(doc(db, "users", state.currentUser.uid, "videos", proj.firestoreDocId || proj.id));
        } catch {}
      }
      renderAll();
    };
    container.appendChild(card);
  });
}

function renderSettingsAccountAndAdmin() {
  const user = state.currentUser;
  document.getElementById("accountDisplayName").textContent = user?.displayName || "Belum Masuk Google";
  document.getElementById("accountEmailText").textContent = user?.email || "Masuk dengan akun Google untuk sinkronisasi akun & kelola Admin.";
  document.getElementById("googleSignInBtn").classList.toggle("hidden", !!user);
  document.getElementById("googleSignOutBtn").classList.toggle("hidden", !user);

  const badge = document.getElementById("accountProStatusBadge");
  if (isSuperAdmin()) {
    badge.textContent = "ADMIN";
    badge.className = "status-pill pro";
  } else if (isAccountDisabled()) {
    badge.textContent = "NONAKTIF";
    badge.className = "status-pill disabled";
  } else {
    badge.textContent = "GRATIS";
    badge.className = "status-pill pro";
  }

  // Admin Panel strictly visible ONLY for the 2 verified super-admin emails
  const adminCard = document.getElementById("adminSettingsCard");
  if (!isSuperAdmin()) {
    adminCard.classList.add("hidden");
  } else {
    adminCard.classList.remove("hidden");
    const cfg = state.appConfig;
    document.getElementById("adminIdentityLabel").textContent = `Admin terverifikasi (${user.email}) — bebas mengedit/menghapus konten serta ON/OFF anggota.`;
    document.getElementById("adminAppTitleInput").value = cfg.appTitle || "";
    document.getElementById("adminAppSubtitleInput").value = cfg.appSubtitle || "";
    document.getElementById("adminAnnouncementInput").value = cfg.announcementText || "";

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
          ? `<span class="status-pill pro">ADMIN</span>`
          : `<button class="btn btn-danger del-member-btn" style="min-height:30px;padding:4px 8px;">🗑</button>`}
      </div>
      ${protectedAdmin ? "" : `
        <div class="toggle-row">
          <span class="muted">Akses Anggota</span>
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
          <div class="muted">${k.statusLabel || `${k.credits} Kredit`}</div>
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
  const resizeHandle = document.getElementById("captionResizeHandle");
  let mode = null; // "drag" | "resize"
  let startClientX = 0;
  let startClientY = 0;
  let startPosX = state.captionPosX;
  let startPosY = state.captionPosY;
  let startResizeSize = state.captionSize;
  let pinchStartDist = 0;
  let pinchStartSize = state.captionSize;

  const updateSizeUi = (nextSize) => {
    state.captionSize = nextSize;
    overlay.style.fontSize = `${nextSize}px`;
    const slider = document.getElementById("captionSizeSlider");
    if (slider) slider.value = String(nextSize);
    const lbl = document.getElementById("captionSizeSliderLabel");
    if (lbl) lbl.textContent = `Ukuran Teks: ${nextSize}px (Geser teks atau tarik sudut ⤢ di layar)`;
  };

  if (resizeHandle) {
    resizeHandle.addEventListener("pointerdown", (e) => {
      e.preventDefault();
      e.stopPropagation();
      mode = "resize";
      startClientX = e.clientX;
      startClientY = e.clientY;
      startResizeSize = state.captionSize;
      overlay.classList.add("active-drag");
      try { resizeHandle.setPointerCapture(e.pointerId); } catch {}
    });

    resizeHandle.addEventListener("pointermove", (e) => {
      if (mode !== "resize" || pinchStartDist > 0) return;
      e.preventDefault();
      const diag = (e.clientX - startClientX) + (e.clientY - startClientY);
      const nextSize = Math.round(Math.min(32, Math.max(10, startResizeSize + diag / 6.5)));
      if (nextSize !== state.captionSize) {
        updateSizeUi(nextSize);
      }
    });

    const endResize = () => {
      if (mode === "resize") {
        mode = null;
        overlay.classList.remove("active-drag");
        saveCaptionStylePrefs();
      }
    };
    resizeHandle.addEventListener("pointerup", endResize);
    resizeHandle.addEventListener("pointercancel", endResize);
  }

  overlay.addEventListener("pointerdown", (e) => {
    if (e.target === resizeHandle) return;
    e.preventDefault();
    e.stopPropagation();
    mode = "drag";
    startClientX = e.clientX;
    startClientY = e.clientY;
    startPosX = state.captionPosX;
    startPosY = state.captionPosY;
    overlay.classList.add("active-drag");
    try { overlay.setPointerCapture(e.pointerId); } catch {}
  });

  overlay.addEventListener("pointermove", (e) => {
    if (mode !== "drag" || pinchStartDist > 0) return;
    e.preventDefault();
    const rect = stage.getBoundingClientRect();
    const dxFrac = (e.clientX - startClientX) / Math.max(1, rect.width);
    const dyFrac = (e.clientY - startClientY) / Math.max(1, rect.height);
    const nx = Math.min(0.98, Math.max(0.02, startPosX + dxFrac));
    const ny = Math.min(0.98, Math.max(0.02, startPosY + dyFrac));
    state.captionPosX = nx;
    state.captionPosY = ny;
    overlay.style.left = `${(nx * 100).toFixed(1)}%`;
    overlay.style.top = `${(ny * 100).toFixed(1)}%`;
  });

  const endDrag = () => {
    if (mode === "drag") {
      mode = null;
      overlay.classList.remove("active-drag");
      saveCaptionStylePrefs();
    }
  };
  overlay.addEventListener("pointerup", endDrag);
  overlay.addEventListener("pointercancel", endDrag);

  // 2-finger pinch resize on stage/caption
  const touchDist = (t1, t2) => Math.hypot(t2.clientX - t1.clientX, t2.clientY - t1.clientY);
  stage.addEventListener("touchstart", (e) => {
    if (e.touches.length === 2) {
      mode = null;
      pinchStartDist = touchDist(e.touches[0], e.touches[1]);
      pinchStartSize = state.captionSize;
      overlay.classList.add("active-drag");
    }
  }, { passive: true });

  stage.addEventListener("touchmove", (e) => {
    if (e.touches.length === 2 && pinchStartDist > 0) {
      e.preventDefault();
      const ratio = touchDist(e.touches[0], e.touches[1]) / pinchStartDist;
      const nextSize = Math.round(Math.min(32, Math.max(10, pinchStartSize * ratio)));
      if (nextSize !== state.captionSize) {
        updateSizeUi(nextSize);
      }
    }
  }, { passive: false });

  stage.addEventListener("touchend", () => {
    if (pinchStartDist > 0) {
      pinchStartDist = 0;
      overlay.classList.remove("active-drag");
      saveCaptionStylePrefs();
    }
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
    proGateEnabled: false,
    appTitle: (document.getElementById("adminAppTitleInput").value || "Studio Video Sejarah").trim().slice(0, 80),
    appSubtitle: (document.getElementById("adminAppSubtitleInput").value || "").trim().slice(0, 160),
    announcementText: (document.getElementById("adminAnnouncementInput").value || "").trim().slice(0, 300),
    proBannerTitle: (state.appConfig.proBannerTitle || DEFAULT_APP_CONFIG.proBannerTitle).slice(0, 80),
    proPriceLabel: (state.appConfig.proPriceLabel || DEFAULT_APP_CONFIG.proPriceLabel).slice(0, 120),
    proBenefitsText: (state.appConfig.proBenefitsText || DEFAULT_APP_CONFIG.proBenefitsText).slice(0, 300),
    qrisTitle: (state.appConfig.qrisTitle || DEFAULT_APP_CONFIG.qrisTitle).slice(0, 100),
    qrisImageBase64: "",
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

function computeCollageGrid(count) {
  if (count <= 1) return [1, 1];
  if (count === 2) return [2, 1];
  if (count === 3) return [3, 1];
  if (count === 4) return [2, 2];
  if (count <= 6) return [3, 2];
  if (count <= 9) return [3, 3];
  if (count <= 12) return [3, 4];
  if (count <= 16) return [4, 4];
  if (count <= 20) return [4, 5];
  if (count <= 25) return [5, 5];
  const cols = Math.max(5, Math.ceil(Math.sqrt(count)));
  const rows = Math.max(1, Math.ceil(count / cols));
  return [cols, rows];
}

function buildGeminiPromptText() {
  const topic = (document.getElementById("promptInput")?.value || state.promptInput || "Malin Kundang").trim();
  const tpl = TEMPLATES.find((t) => t.id === state.selectedTemplateId) || TEMPLATES[0];
  const moodObj = MUSIC_MOODS.find((m) => m.id === state.musicMood) || MUSIC_MOODS[0];
  const count = Math.max(1, Number(state.targetVideoCount) || 5);

  const draft = state.scriptDraft?.scenes?.length
    ? state.scriptDraft
    : buildStoryDraft(topic, count);

  const editedFullNarration = (document.getElementById("narrationInput")?.value || "").trim();
  const panelCount = draft.scenes.length;
  const [cols, rows] = computeCollageGrid(panelCount);

  const panelLines = draft.scenes.map(
    (sc, idx) => `Panel ${idx + 1} (${moodBadgeText(sc.mood)}): ${sc.title} — ${sc.narration}`
  );

  return [
    `Buatkan 1 FOTO KOLASE REALISTIS (gaya fotografi film nyata, pencahayaan alami sinematik, tekstur wajah/pakaian/alam nyata ultra-detail, BUKAN kartun atau animasi 3D) berbentuk grid rapi ${cols} kolom x ${rows} baris berisi total ${panelCount} panel gambar berurutan dari kiri ke kanan lalu atas ke bawah yang menceritakan alur cerita "${topic}".`,
    "",
    "Spesifikasi Form:",
    `- Rasio per panel: ${state.aspectRatio}`,
    `- Nuansa warna & suasana: ${moodObj.label} (${tpl.title})`,
    "- Aturan wajib kolase: Beri garis pemisah tipis dan lurus antar panel agar rapi dan mudah dipotong otomatis, pertahankan wajah tokoh & pakaian konsisten dari panel pertama hingga terakhir, JANGAN beri teks, nomor panel, subtitle, atau watermark apa pun di dalam gambar.",
    editedFullNarration ? `- Naskah Alur Cerita: ${editedFullNarration}` : "",
    "",
    "Urutan Adegan per Panel Kolase:",
    ...panelLines,
  ].filter((line) => line !== undefined && line !== null).join("\n").replace(/\n{3,}/g, "\n\n").trim();
}

function copyTextSyncFallback(txt) {
  try {
    const ta = document.createElement("textarea");
    ta.value = txt;
    ta.setAttribute("readonly", "");
    ta.style.position = "fixed";
    ta.style.left = "-9999px";
    document.body.appendChild(ta);
    ta.select();
    const ok = document.execCommand("copy");
    ta.remove();
    return ok;
  } catch {
    return false;
  }
}

function sendCurrentPromptToGemini() {
  const txt = buildGeminiPromptText();
  // Synchronously open Gemini & copy prompt inside user gesture so iframe/mobile popup blockers never block it
  copyTextSyncFallback(txt);
  try { navigator.clipboard?.writeText?.(txt).catch(() => {}); } catch {}
  window.open("https://gemini.google.com/app", "_blank", "noopener,noreferrer");
  showToast("Form kolase foto realistis disalin & Gemini dibuka! Tinggal tempel (Paste) lalu kirim di Gemini.");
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
    state.activeProject = null;
    state.previewPanelIdx = 0;
    syncMultiPromptFromInput(prompt);
    state.scriptDraft = buildStoryDraft(prompt, state.targetVideoCount);
    renderScriptDraft();
    renderPreviewCanvas();
    const isMulti = (state.parsedPromptParts || []).length >= 2;
    showToast(
      isMulti
        ? `${state.scriptDraft.scenes.length} prompt ditata ke Bagian 1–${state.scriptDraft.scenes.length}!`
        : `Naskah ${state.scriptDraft.scenes.length} adegan berhasil dibuat!`
    );
  };
  const selectAllMultiBtn = document.getElementById("selectAllMultiPromptBtn");
  if (selectAllMultiBtn) {
    selectAllMultiBtn.onclick = () => {
      if (!state.parsedPromptParts.length) return;
      state.parsedPromptParts.forEach((p) => { p.isSelected = true; });
      state.targetVideoCount = Math.max(1, state.parsedPromptParts.length);
      state.scriptDraft = null;
      renderMultiPromptBox();
      renderQuickToolbar();
      renderTopBar();
      renderPreviewCanvas();
    };
  }
  const promptGeminiBtn = document.getElementById("promptCardSendGeminiBtn");
  if (promptGeminiBtn) {
    promptGeminiBtn.onclick = sendCurrentPromptToGemini;
  }

  document.getElementById("promptInput").oninput = (e) => {
    state.promptInput = e.target.value;
    state.scriptDraft = null;
    syncMultiPromptFromInput(e.target.value);
    renderPreviewCanvas();
  };

  document.getElementById("narrationInput").oninput = (e) => {
    if (!state.scriptDraft) return;
    const val = e.target.value;
    state.scriptDraft.fullNarration = val;
    const count = Math.max(1, state.scriptDraft.scenes?.length || 1);
    if (val.trim() && count >= 2) {
      const splitChunks = splitNarrationToCount(val, count);
      state.scriptDraft.scenes.forEach((sc, idx) => {
        sc.narration = splitChunks[idx] || sc.narration;
      });
      renderPreviewCanvas();
      const list = document.getElementById("sceneListPreview");
      if (list) {
        list.querySelectorAll(".list-item .muted").forEach((el, idx) => {
          if (state.scriptDraft.scenes[idx]) el.textContent = state.scriptDraft.scenes[idx].narration;
        });
      }
    } else {
      renderPreviewCanvas();
    }
  };

  const prevPanelBtn = document.getElementById("previewPrevPanelBtn");
  const nextPanelBtn = document.getElementById("previewNextPanelBtn");
  if (prevPanelBtn) {
    prevPanelBtn.onclick = () => {
      if (state.previewPanelIdx > 0) {
        state.previewPanelIdx--;
        renderPreviewCanvas();
      }
    };
  }
  if (nextPanelBtn) {
    nextPanelBtn.onclick = () => {
      const total = resolvePreviewSlides().length;
      if (state.previewPanelIdx < total - 1) {
        state.previewPanelIdx++;
        renderPreviewCanvas();
      }
    };
  }

  document.getElementById("downloadVideoBtn").onclick = () => requestDownload("MP4", state.activeProject);
  document.getElementById("downloadGifBtn").onclick = () => requestDownload("GIF", state.activeProject);
  document.getElementById("downloadAllBatchBtn").onclick = () => requestDownload("BATCH", state.batchProjects);

  document.getElementById("studioGoSettingsBtn").onclick = () => switchTab("settings");
  document.getElementById("galleryNewVideoBtn").onclick = () => {
    state.activeProject = null;
    state.previewPanelIdx = 0;
    renderAll();
    switchTab("video");
  };
  document.getElementById("studioCheckCreditsBtn").onclick = () => {
    renderCreditSummaries();
    syncCreditKeysLiveStatuses(false);
    showToast("Memeriksa kuota & status kloning kunci API...");
  };
  document.getElementById("settingsRefreshCreditsBtn").onclick = () => {
    renderCreditSummaries();
    syncCreditKeysLiveStatuses(false);
    showToast("Memeriksa kuota & status kloning kunci API...");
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
        if (line.startsWith("sk_")) plat = "ElevenLabs";
        else if (line.startsWith("sk-")) plat = "OpenAI";
        else if (line.toLowerCase().includes("eleven")) plat = "ElevenLabs";
        else if (line.toLowerCase().includes("vido")) plat = "VidoGrid";
      }
      state.creditKeys.push({
        id: uid(),
        platform: plat,
        rawKey: line,
        masked: line.length > 8 ? `${line.slice(0, 4)}••••${line.slice(-4)}` : "••••",
        credits: 50,
        active: true,
      });
    });
    saveLocal("kl_credit_keys", state.creditKeys);
    document.getElementById("unifiedApiKeysInput").value = "";
    renderAll();
    syncCreditKeysLiveStatuses(true);
    showToast(`${lines.length} kunci ditambahkan & status kuota dicek otomatis.`);
  };

  const gateSignInBtn = document.getElementById("gateGoogleSignInBtn");
  if (gateSignInBtn) gateSignInBtn.onclick = handleGoogleSignIn;
  document.getElementById("googleSignInBtn").onclick = handleGoogleSignIn;
  document.getElementById("googleSignOutBtn").onclick = handleGoogleSignOut;

  // Admin Panel Events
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
    const accountEnabled = document.getElementById("adminMemberEnabledInput").checked;
    const docId = "invite_" + email.replace(/[^a-z0-9]/g, "_").slice(0, 80);
    await setDoc(doc(db, "members", docId), {
      userId: "",
      email,
      displayName: name,
      proActive: isSuperAdminEmail(email),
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

  // Video player synchronized narration speech, caption overlay, & replay button
  const previewVideoEl = document.getElementById("previewVideoPlayer");
  if (previewVideoEl) {
    const syncOverlayText = () => {
      const captionEl = document.getElementById("captionOverlay");
      const textSpan = document.getElementById("captionOverlayText");
      if (captionEl && state.activeProject?.scenes?.length) {
        let txt = getOverlayDisplayNarration();
        if (state.captionTextShape === "UPPERCASE") txt = txt.toUpperCase();
        if (textSpan) textSpan.textContent = txt;
        else captionEl.textContent = txt;
      }
    };
    previewVideoEl.addEventListener("play", () => {
      previewVideoEl.muted = false;
      previewVideoEl.volume = 1.0;
      const startSc = Math.max(0, resolveSceneIndexAtTimeMs(state.activeProject, Math.max(0, (previewVideoEl.currentTime || 0) * 1000)));
      queueProjectNarrationFromScene(state.activeProject, startSc);
      syncOverlayText();
    });
    previewVideoEl.addEventListener("timeupdate", () => {
      syncOverlayText();
      if (!previewVideoEl.paused && !previewVideoEl.ended) {
        syncNarrationDuringVideoPlay(previewVideoEl);
      }
    });
    previewVideoEl.addEventListener("seeked", () => {
      syncOverlayText();
      if (!previewVideoEl.paused && !previewVideoEl.ended) {
        const startSc = Math.max(0, resolveSceneIndexAtTimeMs(state.activeProject, Math.max(0, (previewVideoEl.currentTime || 0) * 1000)));
        queueProjectNarrationFromScene(state.activeProject, startSc);
      }
    });
    previewVideoEl.addEventListener("pause", () => stopAllNarrationPlayback());
    previewVideoEl.addEventListener("ended", () => stopAllNarrationPlayback());
  }

  const replayNarrationBtn = document.getElementById("replayNarrationVoiceBtn");
  if (replayNarrationBtn) {
    replayNarrationBtn.onclick = () => {
      const proj = state.activeProject;
      if (!proj?.scenes?.length) return;
      const vp = proj.voiceProfile || getActiveVoiceProfile();
      const fullScript = proj.scenes.map((s) => s.narration).filter(Boolean).join(" ");
      playTestNarrationSentence(fullScript, vp);
    };
  }

  refreshSpeechVoicesCache();
  try {
    if ("speechSynthesis" in window && "onvoiceschanged" in window.speechSynthesis) {
      window.speechSynthesis.onvoiceschanged = refreshSpeechVoicesCache;
    }
  } catch {}
}

initCaptionDragGesture();
bindEvents();
initFirebase();
renderAll();
