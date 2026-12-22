import axios from "axios";
import { showRateLimitToast, showBannedToast } from "../toast/Toast";

const rawBackendUrl = import.meta.env.VITE_BACKEND_URL || "";
const URL = rawBackendUrl.endsWith("/") ? rawBackendUrl.slice(0, -1) : rawBackendUrl;

const API = axios.create({
  baseURL: URL,
  withCredentials: true,
  timeout: 15000,
});

let isRefreshing = false;
let failedQueue = [];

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

API.interceptors.request.use(
  (config) => {
    console.log(`${config.method?.toUpperCase()} ${config.baseURL || ""}${config.url}`);
    return config;
  },
  (error) => Promise.reject(error)
);

API.interceptors.response.use(
  (response) => response,

  async (error) => {
    // Intercept banned account errors
    const errorData = error.response?.data;
    const errorMsg =
      typeof errorData === "string"
        ? errorData
        : errorData?.message || errorData?.error || "";

    const isBannedResponse =
      (typeof errorMsg === "string" && errorMsg.toLowerCase().includes("banned")) ||
      errorData?.errorCode === "ACCOUNT_BANNED" ||
      errorData?.error === "account_banned";

    if (isBannedResponse) {
      showBannedToast();
      if (typeof window !== "undefined") {
        window.dispatchEvent(new CustomEvent("hotdrop:banned"));
      }
      throw error;
    }

    // 1. Intercept 429 Too Many Requests (Rate Limiting)
    if (error.response?.status === 429) {
      const data = error.response.data;
      let backendMsg = null;

      if (typeof data === "string" && data.trim()) {
        backendMsg = data.trim();
      } else if (data && typeof data === "object") {
        backendMsg = data.message || data.error || data.msg;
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
      !originalRequest ||
      originalRequest.url?.includes("/auth/refresh") ||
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

    if (
      originalRequest.url?.includes("/auth/change-password") &&
      (error.response?.data?.message?.toLowerCase().includes("credential") ||
       error.response?.data?.message?.toLowerCase().includes("incorrect"))
    ) {
      throw error;
    }

    if (error.response?.status === 401 && !originalRequest._retry) {
      originalRequest._retry = true;

      if (isRefreshing) {
        return new Promise((resolve, reject) => {
          failedQueue.push({ resolve, reject });
        }).then(() => API(originalRequest));
      }

      isRefreshing = true;

      try {
        console.log("Access token expired. Refreshing...");

        const refreshRes = await API.post("/auth/refresh");

        console.log("Token refreshed successfully.");
        isRefreshing = false;
        processQueue(null, refreshRes);

        return API(originalRequest);
      } catch (refreshError) {
        console.warn("Refresh token expired or invalid.");
        isRefreshing = false;
        processQueue(refreshError, null);
        if (refreshError.response?.status === 401 && typeof window !== "undefined") {
          window.dispatchEvent(new CustomEvent("hotdrop:session-expired"));
        }
        throw refreshError;
      } finally {
        isRefreshing = false;
      }
    }

    throw error;
  }
);

export default API;