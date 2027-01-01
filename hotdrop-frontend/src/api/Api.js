import axios from "axios";
import { showRateLimitToast, showBannedToast } from "../toast/Toast";

const rawBackendUrl = import.meta.env?.VITE_BACKEND_URL || "";
const URL = rawBackendUrl.endsWith("/") ? rawBackendUrl.slice(0, -1) : rawBackendUrl;

export const SESSION_HINT_KEY = "hotdrop_has_session";
const AUTH_SYNC_CHANNEL = "hotdrop_auth_sync";
const REFRESH_LOCK_NAME = "hotdrop_refresh_lock";
const REFRESH_TIMEOUT_MS = 60000;
const REFRESH_RETRY_COOLDOWN_MS = 5000;
const LAST_REFRESH_SUCCESS_KEY = "hotdrop_last_refresh_at";
const LAST_REFRESH_FAILURE_KEY = "hotdrop_last_refresh_fail_at";
const MUTATING_METHODS = new Set(["post", "put", "patch", "delete"]);

function readStoredTimestamp(key) {
  if (typeof localStorage === "undefined") return 0;
  try {
    const val = Number(localStorage.getItem(key));
    return Number.isFinite(val) && val > 0 ? val : 0;
  } catch {
    return 0;
  }
}

function writeStoredTimestamp(key, value) {
  if (typeof localStorage === "undefined") return;
  try {
    if (value > 0) {
      localStorage.setItem(key, String(value));
    } else {
      localStorage.removeItem(key);
    }
  } catch {
    // Ignore restricted storage mode
  }
}

export function setSessionHint(active) {
  if (typeof localStorage === "undefined") return;
  try {
    if (active) {
      localStorage.setItem(SESSION_HINT_KEY, "1");
    } else {
      localStorage.removeItem(SESSION_HINT_KEY);
    }
  } catch {
    // Ignore restricted storage mode
  }
}

export function hasSessionHint() {
  if (typeof localStorage === "undefined") return false;
  try {
    return localStorage.getItem(SESSION_HINT_KEY) === "1";
  } catch {
    return false;
  }
}

// Shared Axios instance with cookie auth, CSRF header handling, and cross-tab token refresh.
const API = axios.create({
  baseURL: URL,
  withCredentials: true,
  timeout: 15000,
});

let isRefreshing = false;
let failedQueue = [];
let csrfToken = null;
let csrfPromise = null;
let lastRefreshSuccessAt = 0;
let lastRefreshFailureAt = 0;

let authChannel = null;
if (typeof BroadcastChannel !== "undefined") {
  authChannel = new BroadcastChannel(AUTH_SYNC_CHANNEL);
  authChannel.onmessage = (event) => {
    const msg = event?.data;
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "REFRESH_SUCCESS" && typeof msg.ts === "number") {
      lastRefreshSuccessAt = Math.max(lastRefreshSuccessAt, msg.ts);
      lastRefreshFailureAt = 0;
    } else if (msg.type === "REFRESH_FAILURE" && typeof msg.ts === "number") {
      lastRefreshFailureAt = Math.max(lastRefreshFailureAt, msg.ts);
    } else if (msg.type === "LOGOUT" || msg.type === "SESSION_EXPIRED") {
      csrfToken = null;
      lastRefreshSuccessAt = 0;
      lastRefreshFailureAt = 0;
      setSessionHint(false);
      if (typeof window !== "undefined") {
        window.dispatchEvent(new CustomEvent("hotdrop:session-expired"));
      }
    }
  };
}

const processQueue = (error, token = null) => {
  failedQueue.forEach((prom) => {
    if (error) {
      prom.reject(error);
    } else {
      prom.resolve(token);
    }
  });
  failedQueue = [];
};

const captureCsrfFromResponse = (response) => {
  const headerToken =
    response?.headers?.["x-csrf-token"] ||
    response?.headers?.["X-CSRF-Token"] ||
    response?.data?.csrfToken;
  if (typeof headerToken === "string" && headerToken.trim()) {
    csrfToken = headerToken.trim();
  }
};

const ensureCsrfToken = async () => {
  if (csrfToken) return csrfToken;
  if (!csrfPromise) {
    csrfPromise = API.get("/auth/csrf")
      .then((res) => {
        captureCsrfFromResponse(res);
        return csrfToken;
      })
      .finally(() => {
        csrfPromise = null;
      });
  }
  return csrfPromise;
};

const executeRefreshWithCrossTabCoordination = async (failedAt) => {
  const runRefresh = async () => {
    const latestSuccess = Math.max(lastRefreshSuccessAt, readStoredTimestamp(LAST_REFRESH_SUCCESS_KEY));
    if (latestSuccess >= failedAt - 500) {
      lastRefreshSuccessAt = latestSuccess;
      return { coordinatedByAnotherTab: true };
    }

    const latestFailure = Math.max(lastRefreshFailureAt, readStoredTimestamp(LAST_REFRESH_FAILURE_KEY));
    if (latestFailure > 0 && Date.now() - latestFailure < REFRESH_RETRY_COOLDOWN_MS) {
      const cooldownErr = new Error("Session refresh temporarily delayed; retry shortly.");
      cooldownErr.code = "REFRESH_COOLDOWN";
      cooldownErr.config = { url: "/auth/refresh" };
      throw cooldownErr;
    }

    try {
      const res = await API.post("/auth/refresh", undefined, {
        timeout: REFRESH_TIMEOUT_MS,
      });
      const ts = Date.now();
      lastRefreshSuccessAt = ts;
      lastRefreshFailureAt = 0;
      writeStoredTimestamp(LAST_REFRESH_SUCCESS_KEY, ts);
      writeStoredTimestamp(LAST_REFRESH_FAILURE_KEY, 0);
      authChannel?.postMessage({ type: "REFRESH_SUCCESS", ts });
      return res;
    } catch (err) {
      const status = err?.response?.status;
      const errData = err?.response?.data;
      const errMsg =
        typeof errData === "string"
          ? errData
          : errData?.message || errData?.error || "";
      const isBanned =
        errData?.errorCode === "ACCOUNT_BANNED" ||
        errData?.error === "account_banned" ||
        (status === 403 && typeof errMsg === "string" && errMsg.toLowerCase().includes("banned"));
      if (status !== 401 && !isBanned) {
        const ts = Date.now();
        lastRefreshFailureAt = ts;
        writeStoredTimestamp(LAST_REFRESH_FAILURE_KEY, ts);
        authChannel?.postMessage({ type: "REFRESH_FAILURE", ts });
      }
      throw err;
    }
  };

  if (typeof navigator !== "undefined" && navigator.locks?.request) {
    return navigator.locks.request(REFRESH_LOCK_NAME, runRefresh);
  }
  return runRefresh();
};

API.interceptors.request.use(
  async (config) => {
    if (import.meta.env?.DEV) {
      console.log(`${config.method?.toUpperCase()} ${config.baseURL || ""}${config.url}`);
    }

    const method = (config.method || "get").toLowerCase();
    const requestUrl = config.url || "";
    if (MUTATING_METHODS.has(method) && !requestUrl.includes("/auth/csrf")) {
      const token = await ensureCsrfToken().catch(() => csrfToken);
      if (token) {
        config.headers = config.headers || {};
        config.headers["X-XSRF-TOKEN"] = token;
      } else if (requestUrl.includes("/auth/refresh")) {
        const csrfErr = new Error("Unable to fetch CSRF token for session refresh.");
        csrfErr.code = "CSRF_TOKEN_UNAVAILABLE";
        csrfErr.config = config;
        return Promise.reject(csrfErr);
      }
    }
    return config;
  },
  (error) => Promise.reject(error)
);

API.interceptors.response.use(
  (response) => {
    captureCsrfFromResponse(response);
    return response;
  },
  async (error) => {
    captureCsrfFromResponse(error.response);

    const errorData = error.response?.data;
    const errorMsg =
      typeof errorData === "string"
        ? errorData
        : errorData?.message || errorData?.error || "";

    const isBannedResponse =
      errorData?.errorCode === "ACCOUNT_BANNED" ||
      errorData?.error === "account_banned" ||
      (error.response?.status === 403 &&
        typeof errorMsg === "string" &&
        errorMsg.toLowerCase().includes("banned"));

    if (isBannedResponse) {
      csrfToken = null;
      lastRefreshSuccessAt = 0;
      lastRefreshFailureAt = 0;
      writeStoredTimestamp(LAST_REFRESH_SUCCESS_KEY, 0);
      writeStoredTimestamp(LAST_REFRESH_FAILURE_KEY, 0);
      setSessionHint(false);
      showBannedToast();
      if (typeof window !== "undefined") {
        window.dispatchEvent(new CustomEvent("hotdrop:banned"));
      }
      throw error;
    }

    if (error.response?.status === 429) {
      let backendMsg = null;
      if (typeof errorData === "string" && errorData.trim()) {
        backendMsg = errorData.trim();
      } else if (errorData && typeof errorData === "object") {
        backendMsg = errorData.message || errorData.error || errorData.msg;
      }

      if (!backendMsg) {
        backendMsg =
          error.response.statusText ||
          "Rate limit exceeded. Please wait before trying again.";
      }

      showRateLimitToast(backendMsg);
      throw error;
    }

    const originalRequest = error.config;

    if (
      originalRequest &&
      error.response?.status === 403 &&
      typeof errorMsg === "string" &&
      errorMsg.toLowerCase().includes("csrf") &&
      !originalRequest._csrfRetry &&
      !originalRequest.url?.includes("/auth/csrf")
    ) {
      originalRequest._csrfRetry = true;
      csrfToken = null;
      const freshToken = await ensureCsrfToken().catch(() => null);
      if (!freshToken && originalRequest.url?.includes("/auth/refresh")) {
        const csrfErr = new Error("Unable to fetch CSRF token for session refresh.");
        csrfErr.code = "CSRF_TOKEN_UNAVAILABLE";
        csrfErr.config = originalRequest;
        throw csrfErr;
      }
      return API(originalRequest);
    }

    if (
      !originalRequest ||
      originalRequest.skipAuthRefresh ||
      originalRequest.url?.includes("/auth/refresh") ||
      originalRequest.url?.includes("/auth/csrf") ||
      originalRequest.url?.includes("/auth/login") ||
      originalRequest.url?.includes("/auth/signup") ||
      originalRequest.url?.includes("/auth/oauth2/") ||
      originalRequest.url?.includes("/auth/logout") ||
      originalRequest.url?.includes("/auth/forgot-password") ||
      originalRequest.url?.includes("/auth/resend-email") ||
      originalRequest.url?.includes("/auth/verify-email") ||
      originalRequest.url?.includes("/auth/verify-otp") ||
      originalRequest.url?.includes("/posts/feed") ||
      originalRequest.url?.includes("/posts/share") ||
      originalRequest.url?.includes("/posts/share-post") ||
      originalRequest.url?.includes("/posts/get-post-by-postId")
    ) {
      throw error;
    }

    const isPasswordCheckAction =
      originalRequest.url?.includes("/auth/change-password") ||
      originalRequest.url?.includes("/users/oauth2/unlink");
    if (
      isPasswordCheckAction &&
      typeof errorMsg === "string" &&
      (errorMsg.toLowerCase().includes("credential") ||
        errorMsg.toLowerCase().includes("incorrect") ||
        errorMsg.toLowerCase().includes("password"))
    ) {
      throw error;
    }

    if (error.response?.status === 401 && !originalRequest._retry) {
      originalRequest._retry = true;
      const failedAt = Date.now();

      if (isRefreshing) {
        return new Promise((resolve, reject) => {
          failedQueue.push({ resolve, reject });
        }).then(() => API(originalRequest));
      }

      isRefreshing = true;

      try {
        if (import.meta.env?.DEV) {
          console.log("Access token expired. Refreshing...");
        }

        const refreshRes = await executeRefreshWithCrossTabCoordination(failedAt);

        if (import.meta.env?.DEV) {
          console.log("Token refreshed successfully.");
        }
        isRefreshing = false;
        processQueue(null, refreshRes);

        return API(originalRequest);
      } catch (refreshError) {
        console.warn("Refresh token request failed:", refreshError?.response?.status || refreshError?.code || refreshError?.message);
        isRefreshing = false;
        processQueue(refreshError, null);
        const refreshStatus = refreshError.response?.status;
        if (refreshStatus === 401) {
          lastRefreshSuccessAt = 0;
          lastRefreshFailureAt = 0;
          writeStoredTimestamp(LAST_REFRESH_SUCCESS_KEY, 0);
          writeStoredTimestamp(LAST_REFRESH_FAILURE_KEY, 0);
          setSessionHint(false);
          authChannel?.postMessage({ type: "SESSION_EXPIRED" });
          if (typeof window !== "undefined") {
            window.dispatchEvent(new CustomEvent("hotdrop:session-expired"));
          }
        }
        throw refreshError;
      } finally {
        isRefreshing = false;
      }
    }

    throw error;
  }
);

API._authUtils = {
  broadcastLogout: () => {
    csrfToken = null;
    lastRefreshSuccessAt = 0;
    lastRefreshFailureAt = 0;
    writeStoredTimestamp(LAST_REFRESH_SUCCESS_KEY, 0);
    writeStoredTimestamp(LAST_REFRESH_FAILURE_KEY, 0);
    setSessionHint(false);
    authChannel?.postMessage({ type: "LOGOUT" });
  },
};

export default API;
