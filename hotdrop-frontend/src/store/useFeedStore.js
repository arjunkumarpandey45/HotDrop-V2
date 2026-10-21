import { create } from "zustand";

export const useFeedStore = create((set, get) => ({
  posts: [],
  page: 0,
  hasMore: true,
  isLoaded: false,
  scrollTop: 0,

  setPosts: (postsOrUpdater) =>
    set((state) => ({
      posts: typeof postsOrUpdater === "function" ? postsOrUpdater(state.posts) : postsOrUpdater,
      isLoaded: true,
    })),

  setFeedState: (partial) => set(partial),

  setScrollTop: (scrollTop) => set({ scrollTop }),

  resetFeed: () => set({ posts: [], page: 0, hasMore: true, isLoaded: false, scrollTop: 0 }),
}));
