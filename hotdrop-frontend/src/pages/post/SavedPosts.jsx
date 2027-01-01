import { useState, useEffect, useCallback, useRef } from "react";
import { Link } from "react-router-dom";
import { Bookmark } from "lucide-react";
import { AnimatePresence } from "framer-motion";
import API from "../../api/Api";
import { useAuthStore } from "../../store/useAuthStore";
import Sidebar from "../../components/layout/Sidebar";
import Sponser from "../../components/post/Sponser";
import PostCard from "../../components/post/PostCard";
import PostSkeleton from "../../components/common/PostSkeleton";
import LoadMoreTrigger from "../../components/common/LoadMoreTrigger";
import AuthRequiredModal from "../../components/modals/AuthRequiredModal";
import CommentModal from "../../components/modals/CommentModal";
import LikeModal from "../../components/modals/LikeModal";
import ShareModal from "../../components/modals/ShareModal";
import ImageModal from "../../components/modals/ImageModal";
import PreviewModal from "../../components/modals/PreviewModal";
import { showErrorToast, showFeedErrorToast, showSuccessToast } from "../../toast/Toast";
import { mergeUpdatedPost } from "../../utils/postHelpers";
import { isPostSaved, syncSavedStateAcrossApp, toggleSavedPostRequest } from "../../utils/savedPosts";

function SavedPosts() {
  const { user, isLoggedIn, isCheckingAuth } = useAuthStore();

  const [posts, setPosts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [fetchingMore, setFetchingMore] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const [previewUrl, setPreviewUrl] = useState(null);
  const [commentText, setCommentText] = useState("");
  const [commentPost, setCommentPost] = useState(null);
  const [likePost, setLikePost] = useState(null);
  const [sharePost, setSharePost] = useState(null);
  const [imagePost, setImagePost] = useState(null);
  const [modalIndex, setModalIndex] = useState(0);
  const [showAuthModal, setShowAuthModal] = useState(false);
  const [sentinelNode, setSentinelNode] = useState(null);

  const containerRef = useRef(null);
  const isFetchingRef = useRef(false);
  const pageRef = useRef(0);
  const hasMoreRef = useRef(false);

  const fetchSavedPosts = useCallback(async (pageNum = 0, { showLoader = true } = {}) => {
    if (pageNum > 0 && !hasMoreRef.current) {
      isFetchingRef.current = false;
      return;
    }

    isFetchingRef.current = true;
    try {
      if (showLoader) {
        if (pageNum === 0) setLoading(true);
        else setFetchingMore(true);
      }

      const res = await API.get("/posts/saved", {
        params: { page: pageNum, size: 10 },
      });
      const payload = res.data?.data || res.data;
      const fetched = Array.isArray(payload?.content) ? payload.content : [];
      const isLast =
        typeof payload?.isLastPage === "boolean"
          ? payload.isLastPage
          : typeof payload?.pageNumber === "number" && typeof payload?.totalPages === "number"
          ? payload.pageNumber >= payload.totalPages - 1
          : fetched.length < 10;

      setPosts((prev) => {
        if (pageNum === 0) return fetched;
        const existingIds = new Set(prev.map((p) => String(p.id || p._id)));
        const nextItems = fetched.filter((p) => {
          const id = String(p.id || p._id || "");
          return id && !existingIds.has(id);
        });
        return [...prev, ...nextItems];
      });

      const nextHasMore = !isLast;
      setHasMore(nextHasMore);
      hasMoreRef.current = nextHasMore;
      pageRef.current = pageNum;
    } catch (error) {
      if (error?.response?.status === 401) {
        setPosts([]);
        setHasMore(false);
        hasMoreRef.current = false;
      } else if (error?.response?.status !== 429) {
        showFeedErrorToast("Failed to load saved posts. Please try again.");
      }
    } finally {
      setLoading(false);
      setFetchingMore(false);
      isFetchingRef.current = false;
    }
  }, []);

  const loadNextPage = useCallback(() => {
    if (isFetchingRef.current || !hasMoreRef.current || loading || fetchingMore) return;
    fetchSavedPosts(pageRef.current + 1);
  }, [fetchSavedPosts, loading, fetchingMore]);

  const userId = user?.id || user?._id || user?.hotdropId || null;

  useEffect(() => {
    if (isCheckingAuth || !isLoggedIn || !userId) {
      hasMoreRef.current = false;
      return;
    }
    pageRef.current = 0;
    hasMoreRef.current = true;
    isFetchingRef.current = false;
    Promise.resolve().then(() => fetchSavedPosts(0, { showLoader: false }));
  }, [isCheckingAuth, isLoggedIn, userId, fetchSavedPosts]);

  useEffect(() => {
    if (!sentinelNode || !hasMore || loading) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0]?.isIntersecting && !isFetchingRef.current && hasMoreRef.current) {
          loadNextPage();
        }
      },
      {
        root: containerRef.current || null,
        rootMargin: "350px 0px",
        threshold: 0,
      }
    );
    observer.observe(sentinelNode);
    return () => observer.disconnect();
  }, [sentinelNode, hasMore, loading, loadNextPage]);

  const handleContainerScroll = useCallback(
    (e) => {
      const el = e.currentTarget;
      if (!el || isFetchingRef.current || !hasMoreRef.current || fetchingMore || loading) return;
      if (el.scrollTop + el.clientHeight >= el.scrollHeight - 350) {
        loadNextPage();
      }
    },
    [loadNextPage, fetchingMore, loading]
  );

  useEffect(() => {
    const handlePostUpdated = (e) => {
      const updatedPost = e.detail;
      if (!updatedPost) return;
      const updatedId = String(updatedPost.id || updatedPost._id || "");
      setPosts((prev) =>
        prev.map((p) => (String(p.id || p._id || "") === updatedId ? mergeUpdatedPost(p, updatedPost) : p))
      );
      setImagePost((prev) =>
        prev && String(prev.id || prev._id || "") === updatedId ? mergeUpdatedPost(prev, updatedPost) : prev
      );
    };

    const handlePostSaved = (e) => {
      const { postId, saved } = e.detail || {};
      if (!postId || saved) return;
      const targetId = String(postId);
      setPosts((prev) => prev.filter((p) => String(p.id || p._id || "") !== targetId));
      setImagePost((prev) => (prev && String(prev.id || prev._id || "") === targetId ? null : prev));
    };

    window.addEventListener("hotdrop:post-updated", handlePostUpdated);
    window.addEventListener("hotdrop:post-saved", handlePostSaved);
    return () => {
      window.removeEventListener("hotdrop:post-updated", handlePostUpdated);
      window.removeEventListener("hotdrop:post-saved", handlePostSaved);
    };
  }, []);

  const handleLike = async (postToLike) => {
    if (!user) return setShowAuthModal(true);

    const postId = postToLike.id || postToLike._id;
    if (!postId) return;

    const prevLikedState = Boolean(
      postToLike.liked ??
      postToLike.likes?.some((l) => String(l.id || l._id || l) === String(user?.id || user?._id))
    );
    const prevLikeCount = postToLike.likeCount ?? postToLike.likes?.length ?? 0;
    const prevLikes = postToLike.likes || [];

    const optimisticLiked = !prevLikedState;
    const optimisticCount = Math.max(0, prevLikeCount + (optimisticLiked ? 1 : -1));
    const currentUserObj = {
      id: user?.id || user?._id,
      _id: user?.id || user?._id,
      hotdropId: user?.hotdropId,
      profilePicture: user?.profilePicture || user?.profileImageUrl,
    };
    const optimisticLikes = optimisticLiked
      ? [currentUserObj, ...prevLikes.filter((l) => String(l.id || l._id || l) !== String(user?.id || user?._id))]
      : prevLikes.filter((l) => String(l.id || l._id || l) !== String(user?.id || user?._id));

    const applyUpdate = (p) =>
      String(p.id || p._id) === String(postId)
        ? { ...p, likeCount: optimisticCount, liked: optimisticLiked, likes: optimisticLikes }
        : p;

    setPosts((prev) => prev.map(applyUpdate));
    setImagePost((prev) => (prev ? applyUpdate(prev) : null));
    setLikePost((prev) => (prev ? applyUpdate(prev) : null));

    try {
      const res = await API.post(`/posts/like-post/${postId}`);
      if (res.status === 200 || res.data?.statusCode === 200) {
        const payloadData = res.data?.data || res.data;
        const finalLikeCount = typeof payloadData?.likeCount === "number" ? payloadData.likeCount : optimisticCount;
        const finalLiked = payloadData?.liked ?? payloadData?.isLiked ?? optimisticLiked;
        const applyFinal = (p) =>
          String(p.id || p._id) === String(postId) ? { ...p, likeCount: finalLikeCount, liked: finalLiked } : p;
        setPosts((prev) => prev.map(applyFinal));
        setImagePost((prev) => (prev ? applyFinal(prev) : null));
        setLikePost((prev) => (prev ? applyFinal(prev) : null));
      }
    } catch (err) {
      const rollback = (p) =>
        String(p.id || p._id) === String(postId)
          ? { ...p, likeCount: prevLikeCount, liked: prevLikedState, likes: prevLikes }
          : p;
      setPosts((prev) => prev.map(rollback));
      setImagePost((prev) => (prev ? rollback(prev) : null));
      setLikePost((prev) => (prev ? rollback(prev) : null));
      if (err.response?.status === 401) {
        setShowAuthModal(true);
      } else if (err.response?.status !== 429) {
        showErrorToast(err.response?.data?.message || "Action failed");
      }
    }
  };

  const handleSave = async (postToSave) => {
    if (!user) return setShowAuthModal(true);

    const postId = postToSave.id || postToSave._id;
    if (!postId) return;

    const prevSaved = isPostSaved(postToSave);
    const nextSaved = !prevSaved;
    const prevPosts = posts;

    if (!nextSaved) {
      setPosts((prev) => prev.filter((p) => String(p.id || p._id) !== String(postId)));
      setImagePost((prev) => (prev && String(prev.id || prev._id) === String(postId) ? null : prev));
    }

    try {
      const finalSaved = await toggleSavedPostRequest(postId, nextSaved);
      syncSavedStateAcrossApp(postId, finalSaved);
      showSuccessToast(finalSaved ? "Post saved" : "Post removed from saved");
    } catch (err) {
      setPosts(prevPosts);
      if (err.response?.status === 401) {
        setShowAuthModal(true);
      } else if (err.response?.status !== 429) {
        showErrorToast(err.response?.data?.message || "Could not update saved post");
      }
    }
  };

  const submitComment = async (e, textOverride) => {
    e?.preventDefault?.();
    if (!user) return setShowAuthModal(true);

    const finalCommentText = (textOverride || commentText || "").trim();
    if (!finalCommentText || !commentPost) return;

    const targetPostId = commentPost.id || commentPost._id;

    try {
      const res = await API.post(`/posts/comment-to-post/${targetPostId}`, { text: finalCommentText });
      const newPopulatedComment = res.data?.data || res.data;
      const updatedPostObj = {
        ...commentPost,
        comments: [newPopulatedComment, ...(commentPost.comments || [])],
        commentCount: (commentPost.commentCount || commentPost.comments?.length || 0) + 1,
      };
      setPosts((prevPosts) =>
        prevPosts.map((p) => (String(p.id || p._id) === String(targetPostId) ? updatedPostObj : p))
      );
      setCommentPost(updatedPostObj);
      if (imagePost && String(imagePost.id || imagePost._id) === String(targetPostId)) {
        setImagePost(updatedPostObj);
      }
      setCommentText("");
    } catch (error) {
      if (error.response?.status !== 429) {
        showErrorToast(error.response?.data?.message || "Failed to post comment");
      }
    }
  };

  const handleImageClick = (post, index) => {
    if (!user) return setShowAuthModal(true);
    setImagePost(post);
    setModalIndex(index);
  };

  if (isCheckingAuth) {
    return (
      <div className="h-[calc(100dvh-9rem)] md:h-[calc(100dvh-4.25rem)] bg-[#f8fafc] flex items-center justify-center">
        <div className="h-8 w-8 animate-spin rounded-full border-2 border-blue-600 border-t-transparent" />
      </div>
    );
  }

  return (
    <div className="h-[calc(100dvh-9rem)] md:h-[calc(100dvh-4.25rem)] bg-[#f8fafc] px-2 sm:px-4 overflow-hidden">
      <div className="max-w-7xl mx-auto h-full grid grid-cols-1 lg:grid-cols-4 gap-6 lg:gap-8 items-start">
        <div className="hidden lg:block h-full overflow-y-auto pt-2 pb-6 pr-1 [scrollbar-width:none] [-ms-overflow-style:none] [&::-webkit-scrollbar]:hidden">
          <Sidebar />
        </div>

        <div
          ref={containerRef}
          onScroll={handleContainerScroll}
          className="col-span-1 lg:col-span-2 h-full overflow-y-auto pt-2 pb-6 space-y-6 sm:space-y-8 pr-1 [scrollbar-width:none] [-ms-overflow-style:none] [&::-webkit-scrollbar]:hidden"
        >
          <div className="bg-white rounded-3xl p-4 px-5 border border-slate-200/80 shadow-sm flex items-center gap-2.5">
            <Bookmark size={18} className="text-blue-600" />
            <h1 className="text-sm font-black text-slate-900 uppercase tracking-tight">Saved Posts</h1>
          </div>

          {!isLoggedIn || !user ? (
            <div className="bg-white rounded-3xl p-10 text-center border border-slate-200/80 shadow-sm space-y-4">
              <div className="w-16 h-16 bg-blue-50 text-blue-600 rounded-2xl flex items-center justify-center mx-auto">
                <Bookmark size={28} />
              </div>
              <h2 className="text-base font-black text-slate-900 uppercase tracking-tight">Sign in to view saved posts</h2>
              <p className="text-xs text-slate-500 max-w-sm mx-auto">
                Saved posts are private to your account.
              </p>
              <Link
                to="/login"
                className="inline-block px-5 py-2.5 bg-blue-600 hover:bg-blue-700 text-white text-xs font-bold rounded-xl transition"
              >
                Login
              </Link>
            </div>
          ) : loading ? (
            <PostSkeleton count={2} />
          ) : posts.length === 0 ? (
            <div className="bg-white rounded-3xl p-10 text-center border border-slate-200/80 shadow-sm space-y-4">
              <div className="w-16 h-16 bg-slate-100 text-slate-400 rounded-2xl flex items-center justify-center mx-auto">
                <Bookmark size={28} />
              </div>
              <h2 className="text-base font-black text-slate-900 uppercase tracking-tight">No saved posts yet</h2>
              <p className="text-xs text-slate-500 max-w-sm mx-auto">
                Bookmark posts you want to revisit later. They will appear here.
              </p>
            </div>
          ) : (
            posts.map((post) => (
              <PostCard
                key={post.id || post._id}
                post={post}
                onLike={handleLike}
                onImageClick={handleImageClick}
                onComment={setCommentPost}
                onShare={setSharePost}
                onSave={handleSave}
                onViewLikes={setLikePost}
                onPreview={setPreviewUrl}
                onRequireAuth={() => setShowAuthModal(true)}
              />
            ))
          )}

          {isLoggedIn && user && (
            <LoadMoreTrigger
              hasMore={hasMore}
              loadingMore={fetchingMore}
              onLoadMore={loadNextPage}
              sentinelRef={setSentinelNode}
              mode="both"
              label="Load More Saved Posts"
              showEndMessage={posts.length > 0}
              endMessage="No more saved posts"
            />
          )}
        </div>

        <div className="hidden lg:block h-full overflow-y-auto pt-2 pb-6 pr-1 [scrollbar-width:none] [-ms-overflow-style:none] [&::-webkit-scrollbar]:hidden">
          <Sponser />
        </div>
      </div>

      <AuthRequiredModal isOpen={showAuthModal} onClose={() => setShowAuthModal(false)} />

      <AnimatePresence>
        {previewUrl && <PreviewModal key={previewUrl} url={previewUrl} onClose={() => setPreviewUrl(null)} />}
      </AnimatePresence>

      {imagePost && (
        <ImageModal
          post={imagePost}
          modalIndex={modalIndex}
          setModalIndex={setModalIndex}
          handleLike={handleLike}
          onClose={() => setImagePost(null)}
          setLikePost={setLikePost}
          setCommentPost={setCommentPost}
          setSharePost={setSharePost}
          onSave={handleSave}
        />
      )}

      {commentPost && (
        <CommentModal
          post={commentPost}
          commentText={commentText}
          setCommentText={setCommentText}
          submitComment={submitComment}
          onClose={() => setCommentPost(null)}
          setCommentPost={(upd) => {
            setCommentPost((prevPost) => {
              const nextVal = typeof upd === "function" ? upd(prevPost) : upd;
              if (!nextVal) return null;
              const updId = nextVal.id || nextVal._id;
              setPosts((prevPosts) => prevPosts.map((p) => ((p.id || p._id) === updId ? nextVal : p)));
              if (imagePost && (imagePost.id || imagePost._id) === updId) {
                setImagePost(nextVal);
              }
              return nextVal;
            });
          }}
        />
      )}

      {sharePost && <ShareModal post={sharePost} onClose={() => setSharePost(null)} />}
      {likePost && <LikeModal post={likePost} onClose={() => setLikePost(null)} />}
    </div>
  );
}

export default SavedPosts;
