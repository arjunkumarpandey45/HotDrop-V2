import API from "../api/Api";
import { useAuthStore } from "../store/useAuthStore";
import { useFeedStore } from "../store/useFeedStore";
import { applySavedFlag, isPostSaved } from "./savedPostHelpers";

export { applySavedFlag, isPostSaved };

export function syncSavedStateAcrossApp(postId, saved) {
  if (!postId) return;
  const targetId = String(postId);

  const feedState = useFeedStore.getState();
  if (feedState.isLoaded && Array.isArray(feedState.posts)) {
    feedState.setPosts((prev) => prev.map((p) => applySavedFlag(p, targetId, saved)));
  }

  useAuthStore.setState((state) => ({
    userPosts: (state.userPosts || []).map((p) => applySavedFlag(p, targetId, saved)),
    user: state.user
      ? {
          ...state.user,
          posts: (state.user.posts || []).map((p) => applySavedFlag(p, targetId, saved)),
        }
      : null,
  }));

  if (typeof window !== "undefined") {
    window.dispatchEvent(new CustomEvent("hotdrop:post-saved", { detail: { postId: targetId, saved } }));
  }
}

export async function toggleSavedPostRequest(postId, nextSaved) {
  const res = nextSaved
    ? await API.post(`/posts/save-post/${postId}`)
    : await API.delete(`/posts/save-post/${postId}`);
  const payload = res.data?.data;
  if (payload && typeof payload.saved === "boolean") {
    return payload.saved;
  }
  if (payload && typeof payload.isSaved === "boolean") {
    return payload.isSaved;
  }
  return nextSaved;
}
