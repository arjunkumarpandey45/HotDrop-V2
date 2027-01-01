import { create } from "zustand";
import api, { hasSessionHint, setSessionHint } from "../api/Api";
import { useFeedStore } from "./useFeedStore";

let inFlightCheckAuthPromise = null;

export function isAdminUser(user) {
  const roles = user?.roles;
  if (!Array.isArray(roles)) return false;
  return roles.some((role) => {
    const raw = typeof role === "string" ? role : role?.roleName || role?.authority || "";
    const normalized = String(raw).trim().toUpperCase();
    return normalized === "ADMIN" || normalized === "ROLE_ADMIN";
  });
}

export const useUIStore = create((set) => ({
  isCreatePostOpen: false,
  openCreatePost: () => set({ isCreatePostOpen: true }),
  closeCreatePost: () => set({ isCreatePostOpen: false }),
  editingPost: null,
  openEditPost: (post) => set({ editingPost: post }),
  closeEditPost: () => set({ editingPost: null }),
}));

export const useAuthStore = create((set, get) => ({
  user: null,
  userPosts: [],
  isLoggedIn: false,
  isCheckingAuth: true,
  hasInitializedAuth: false, 

  setUser: (updatedUser) =>
    set((state) => {
      if (!updatedUser) {
        setSessionHint(false);
        return { user: null, isLoggedIn: false, isCheckingAuth: false };
      }
      setSessionHint(true);
      const mergedUser = state.user ? { ...state.user, ...updatedUser } : { ...updatedUser };
      const resolvedAvatar =
        updatedUser.profileImageUrl ||
        updatedUser.profilePicture ||
        mergedUser.profileImageUrl ||
        mergedUser.profilePicture ||
        null;
      if (resolvedAvatar) {
        mergedUser.profileImageUrl = resolvedAvatar;
        mergedUser.profilePicture = resolvedAvatar;
      }
      return {
        user: mergedUser,
        isLoggedIn: true,
        isCheckingAuth: false,
      };
    }),

  updatePostCountLocally: (newPost = null) => {
    set((state) => {
      const updatedPosts = newPost ? [newPost, ...(state.userPosts || [])] : (state.userPosts || []);
      return {
        user: state.user
          ? {
              ...state.user,
              postCount: (state.user.postCount || 0) + 1,
              posts: updatedPosts,
            }
          : null,
        userPosts: updatedPosts,
      };
    });
  },

  updatePostLocally: (updatedPost) => {
    if (!updatedPost) return;
    const targetId = String(updatedPost.id || updatedPost._id || "");
    if (!targetId) return;
    set((state) => {
      const mergeFn = (p) =>
        String(p.id || p._id || "") === targetId
          ? { ...p, ...updatedPost, comments: p.comments, likes: p.likes }
          : p;
      return {
        user: state.user
          ? {
              ...state.user,
              posts: (state.user.posts || []).map(mergeFn),
            }
          : null,
        userPosts: (state.userPosts || []).map(mergeFn),
      };
    });
  },

  login: async (identifier, password, location = null) => {
    try {
      const hotdropIdOrEmail = identifier.trim();

      if (!hotdropIdOrEmail || !password) {
        return {
          success: false,
          message: "Please enter your Email/HotDrop ID and Password.",
        };
      }

      const payloadBody = {
        hotdropIdOrEmail,
        password,
      };
      if (typeof location === "string" && location.trim()) {
        payloadBody.location = location.trim();
      }

      const res = await api.post("/auth/login", payloadBody);

      const payload = res.data?.data || res.data;
      const userData = payload?.user || payload;
      const postsData = payload?.posts || userData?.posts || [];

      const fullUserObj = userData ? { ...userData, posts: postsData } : null;

      set({
        user: fullUserObj,
        userPosts: postsData,
        isLoggedIn: true,
        isCheckingAuth: false,
        hasInitializedAuth: true,
      });
      setSessionHint(true);

      useFeedStore.getState().resetFeed();

      try {
        await get().checkAuth(true);
      } catch {
        // Keep login session active even if me fetch fails
      }

      const currentUser = get().user || userData;
      return {
        success: true,
        ...currentUser,
      };
    } catch (error) {
      return {
        success: false,
        status: error.response?.status,
        message:
          error.response?.data?.message ||
          error.response?.data?.error ||
          "Login failed",
      };
    }
  },

  checkAuth: async (force = false) => {
    const currentPath = window.location.pathname;

    if (!force && currentPath.startsWith("/oauth2/redirect")) {
      return;
    }

    if (
      !force &&
      (currentPath.startsWith("/login") ||
        currentPath.startsWith("/signup") ||
        currentPath.startsWith("/forgot-password") ||
        currentPath.startsWith("/auth/forgot-password") ||
        currentPath.startsWith("/auth/resend-email") ||
        currentPath.startsWith("/auth/resend-verification") ||
        currentPath.startsWith("/resend-verification") ||
        currentPath.startsWith("/verify-email") ||
        currentPath.startsWith("/auth/verify-email") ||
        currentPath.startsWith("/verify"))
    ) {
      set({ user: null, userPosts: [], isLoggedIn: false, isCheckingAuth: false });
      return;
    }

    if (!force && get().hasInitializedAuth) {
      return;
    }

    if (!force && get().isLoggedIn && get().user?.id) {
      set({ isCheckingAuth: false, hasInitializedAuth: true });
      return;
    }

    if (inFlightCheckAuthPromise && !force) {
      return inFlightCheckAuthPromise;
    }

    set({ isCheckingAuth: true });

    const requestPromise = (async () => {
      try {
        const res = await api.get("/users/me", {
          skipAuthRefresh: !force && !hasSessionHint(),
        });

        const payload = res.data?.data || res.data;
        const userData = payload?.user || payload;
        const postsData = payload?.posts || userData?.posts || [];

        if (userData && (userData.id || userData._id || userData.hotdropId)) {
          const resolvedAvatar = userData.profileImageUrl || userData.profilePicture || null;
          const fullUserObj = {
            ...userData,
            profileImageUrl: resolvedAvatar,
            profilePicture: resolvedAvatar,
            posts: postsData,
          };
          setSessionHint(true);
          set({
            user: fullUserObj,
            userPosts: postsData,
            isLoggedIn: true,
            isCheckingAuth: false,
            hasInitializedAuth: true,
          });
        } else {
          const payloadError = new Error("Invalid User Payload received");
          payloadError.isInvalidAuthPayload = true;
          throw payloadError;
        }
      } catch (error) {
        console.warn("User is not logged in. Continuing as guest:", error?.message);
        const status = error?.response?.status;
        const errorData = error?.response?.data;
        const errorMsg =
          typeof errorData === "string"
            ? errorData
            : errorData?.message || errorData?.error || "";
        const isBannedError =
          errorData?.errorCode === "ACCOUNT_BANNED" ||
          errorData?.error === "account_banned" ||
          (status === 403 &&
            typeof errorMsg === "string" &&
            errorMsg.toLowerCase().includes("banned"));
        const isFromRefresh = Boolean(error?.config?.url?.includes("/auth/refresh"));
        const isAuthRejection =
          status === 401 ||
          isBannedError ||
          (status === 403 && !isFromRefresh) ||
          error?.isInvalidAuthPayload === true;

        if (!isAuthRejection) {
          if (get().isLoggedIn && get().user?.id) {
            set({ isCheckingAuth: false, hasInitializedAuth: true });
          } else {
            set({ isCheckingAuth: false, hasInitializedAuth: false });
          }
          return;
        }

        setSessionHint(false);
        set({
          user: null,
          userPosts: [],
          isLoggedIn: false,
          isCheckingAuth: false,
          hasInitializedAuth: true,
        });
      } finally {
        if (inFlightCheckAuthPromise === requestPromise) {
          inFlightCheckAuthPromise = null;
        }
      }
    })();

    inFlightCheckAuthPromise = requestPromise;
    return requestPromise;
  },

  logout: async () => {
    try {
      await api.post("/auth/logout");
    } catch (error) {
      console.error("Logout failed:", error);
    } finally {
      api._authUtils?.broadcastLogout();
      useFeedStore.getState().resetFeed();
      set({
        user: null,
        userPosts: [],
        isLoggedIn: false,
        isCheckingAuth: false,
        hasInitializedAuth: true,
      });
    }
  },

  logoutAll: async () => {
    try {
      await api.post("/auth/logout-all");
    } catch (error) {
      console.error("Logout all failed:", error);
    } finally {
      api._authUtils?.broadcastLogout();
      useFeedStore.getState().resetFeed();
      set({
        user: null,
        userPosts: [],
        isLoggedIn: false,
        isCheckingAuth: false,
        hasInitializedAuth: true,
      });
    }
  },
}));