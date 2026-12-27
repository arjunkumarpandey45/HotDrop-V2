import { useAuthStore } from "../store/useAuthStore";
import { useFeedStore } from "../store/useFeedStore";

export const MAX_POST_IMAGES = 4;
export const MAX_SINGLE_IMAGE_SIZE_MB = 5;
export const MAX_SINGLE_IMAGE_SIZE_BYTES = MAX_SINGLE_IMAGE_SIZE_MB * 1024 * 1024;
export const MAX_IMAGE_SIZE_MB = 20;
export const MAX_IMAGE_SIZE_BYTES = MAX_IMAGE_SIZE_MB * 1024 * 1024;
export const MAX_PROFILE_IMAGE_SIZE_MB = 5;
export const MAX_PROFILE_IMAGE_SIZE_BYTES = MAX_PROFILE_IMAGE_SIZE_MB * 1024 * 1024;
export const MAX_TAG_LENGTH = 50;
export const MAX_TAGS_COUNT = 20;

export function getFilesTotalBytes(files = []) {
  if (!Array.isArray(files)) return 0;
  return files.reduce((sum, file) => sum + Math.max(0, Number(file?.size) || 0), 0);
}

export function validateProfileImageFile(file) {
  if (!file) {
    return { valid: false, error: "Please select an image file." };
  }
  const type = (file.type || "").toLowerCase();
  if (type && (!type.startsWith("image/") || type === "image/svg+xml")) {
    return {
      valid: false,
      error: "Unsupported image format. Please upload PNG, JPG, WEBP, or GIF images.",
    };
  }
  if (file.size === 0) {
    return { valid: false, error: "Selected image file is empty." };
  }
  if (file.size > MAX_PROFILE_IMAGE_SIZE_BYTES) {
    return {
      valid: false,
      error: `Please select an image smaller than ${MAX_PROFILE_IMAGE_SIZE_MB} MB.`,
    };
  }
  return { valid: true, error: null };
}

export function validateImageFiles(
  rawFiles,
  existingCount = 0,
  maxImages = MAX_POST_IMAGES,
  existingBytes = 0
) {
  if (!Array.isArray(rawFiles) || rawFiles.length === 0) {
    return { valid: false, error: "Please select at least one image." };
  }

  if (existingCount + rawFiles.length > maxImages) {
    return { valid: false, error: `Maximum ${maxImages} images allowed!` };
  }

  let incomingBytes = 0;
  for (const file of rawFiles) {
    if (!file) continue;
    const type = (file.type || "").toLowerCase();
    if (type && (!type.startsWith("image/") || type === "image/svg+xml")) {
      return {
        valid: false,
        error: "Unsupported image format. Please upload PNG, JPG, WEBP, or GIF images.",
      };
    }
    if (file.size === 0) {
      return { valid: false, error: "Selected image file is empty." };
    }
    if (file.size > MAX_SINGLE_IMAGE_SIZE_BYTES) {
      return {
        valid: false,
        error: `Each image must be smaller than ${MAX_SINGLE_IMAGE_SIZE_MB} MB.`,
      };
    }
    incomingBytes += file.size;
  }

  if (existingBytes + incomingBytes > MAX_IMAGE_SIZE_BYTES) {
    return {
      valid: false,
      error: `Total images size cannot exceed ${MAX_IMAGE_SIZE_MB} MB.`,
    };
  }

  return { valid: true, error: null };
}

export function normalizePostUrlForCompare(rawUrl) {
  if (!rawUrl || !rawUrl.trim()) return "";
  let candidate = rawUrl.trim();
  if (!/^https?:\/\//i.test(candidate)) {
    candidate = `https://${candidate}`;
  }
  candidate = candidate.replace(/\/+$/, "");
  try {
    const parsed = new URL(candidate);
    const protocol = parsed.protocol.toLowerCase();
    const hostname = parsed.hostname.toLowerCase();
    const isDefaultPort =
      (protocol === "https:" && parsed.port === "443") ||
      (protocol === "http:" && parsed.port === "80");
    const portPart = parsed.port && !isDefaultPort ? `:${parsed.port}` : "";
    const path = parsed.pathname.replace(/\/+$/, "");
    return `${protocol}//${hostname}${portPart}${path}${parsed.search}`;
  } catch {
    return candidate;
  }
}

export function mergeUpdatedPost(existingPost, updatedPost) {
  if (!existingPost || !updatedPost) return updatedPost || existingPost;
  return {
    ...existingPost,
    ...updatedPost,
    comments: existingPost.comments,
    likes: existingPost.likes,
  };
}

export function syncUpdatedPostAcrossApp(updatedPost) {
  if (!updatedPost) return;
  const targetId = String(updatedPost.id || updatedPost._id || "");
  if (!targetId) return;

  useAuthStore.getState().updatePostLocally(updatedPost);

  const feedState = useFeedStore.getState();
  if (feedState.isLoaded && Array.isArray(feedState.posts)) {
    feedState.setPosts((prev) =>
      prev.map((p) => (String(p.id || p._id || "") === targetId ? mergeUpdatedPost(p, updatedPost) : p))
    );
  }

  if (typeof window !== "undefined") {
    window.dispatchEvent(new CustomEvent("hotdrop:post-updated", { detail: updatedPost }));
  }
}
