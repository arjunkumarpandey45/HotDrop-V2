import { create } from "zustand";

const STORAGE_KEY = "hotdrop-theme";
const TRANSITION_CLASS = "theme-transitioning";
const TRANSITION_DURATION_MS = 260;

let transitionTimeoutId = null;

function readStoredTheme() {
  if (typeof window === "undefined") return "light";
  try {
    const saved = window.localStorage.getItem(STORAGE_KEY);
    return saved === "dark" ? "dark" : "light";
  } catch {
    return "light";
  }
}

function writeStoredTheme(theme) {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(STORAGE_KEY, theme);
  } catch {
    // Ignore storage errors (e.g., private browsing quota)
  }
}

export function applyThemeToDocument(theme, { animate = false } = {}) {
  if (typeof document === "undefined") return;
  const root = document.documentElement;
  const isDark = theme === "dark";

  if (animate) {
    root.classList.add(TRANSITION_CLASS);
    if (transitionTimeoutId) {
      window.clearTimeout(transitionTimeoutId);
    }
    transitionTimeoutId = window.setTimeout(() => {
      root.classList.remove(TRANSITION_CLASS);
      transitionTimeoutId = null;
    }, TRANSITION_DURATION_MS);
  }

  root.classList.toggle("dark", isDark);
  root.dataset.theme = isDark ? "dark" : "light";
  root.style.colorScheme = isDark ? "dark" : "light";

  const themeColorMeta = document.querySelector('meta[name="theme-color"]');
  if (themeColorMeta) {
    themeColorMeta.setAttribute("content", isDark ? "#0b1120" : "#2563eb");
  }

  const statusBarMeta = document.querySelector(
    'meta[name="apple-mobile-web-app-status-bar-style"]'
  );
  if (statusBarMeta) {
    statusBarMeta.setAttribute("content", isDark ? "black-translucent" : "default");
  }
}

const initialTheme = readStoredTheme();
applyThemeToDocument(initialTheme, { animate: false });

export const useThemeStore = create((set, get) => ({
  theme: initialTheme,

  setTheme: (nextTheme, { animate = true } = {}) => {
    const normalized = nextTheme === "dark" ? "dark" : "light";
    writeStoredTheme(normalized);
    applyThemeToDocument(normalized, { animate });
    set({ theme: normalized });
  },

  toggleTheme: () => {
    const next = get().theme === "dark" ? "light" : "dark";
    get().setTheme(next, { animate: true });
  },
}));

if (typeof window !== "undefined") {
  window.addEventListener("storage", (event) => {
    if (event.key !== STORAGE_KEY) return;
    const synced = event.newValue === "dark" ? "dark" : "light";
    applyThemeToDocument(synced, { animate: false });
    useThemeStore.setState({ theme: synced });
  });
}
