import { useState, useEffect, useCallback, useRef } from "react";
import { useNavigate } from "react-router-dom";
import { useAuthStore } from "../../store/useAuthStore";
import { useFeedStore } from "../../store/useFeedStore";
import { Flame } from "lucide-react";
import Sidebar from "../../components/layout/Sidebar";
import Sponser from "../../components/post/Sponser";
import PostCard from "../../components/post/PostCard";
import PostSkeleton from "../../components/common/PostSkeleton";
import QuickTopicBar from "../../components/common/QuickTopicBar";
import AuthRequiredModal from "../../components/modals/AuthRequiredModal";
import TechFilterModal from "../../components/modals/TechFilterModal";
import { showErrorToast, showFeedErrorToast, showSuccessToast } from "../../toast/Toast";
import CommentModal from "../../components/modals/CommentModal";
import LikeModal from "../../components/modals/LikeModal";
import ShareModal from "../../components/modals/ShareModal";
import ImageModal from "../../components/modals/ImageModal"; 
import PreviewModal from "../../components/modals/PreviewModal";
import API from "../../api/Api";
import { AnimatePresence } from "framer-motion";
import LoadMoreTrigger from "../../components/common/LoadMoreTrigger";
import { mergeUpdatedPost } from "../../utils/postHelpers";
import { applySavedFlag, isPostSaved, syncSavedStateAcrossApp, toggleSavedPostRequest } from "../../utils/savedPosts";

const shuffleArray = (array) => {
  const shuffled = [...array];
  for (let i = shuffled.length - 1; i > 0; i--) {
    const randomBuffer = new Uint32Array(1);
    window.crypto.getRandomValues(randomBuffer);
    const j = randomBuffer[0] % (i + 1);
    [shuffled[i], shuffled[j]] = [shuffled[j], shuffled[i]];
  }
  return shuffled;
};

const shuffleInChunks = (array, chunkSize = 5) => {
  if (!Array.isArray(array) || array.length === 0) return [];
  const result = [];
  for (let i = 0; i < array.length; i += chunkSize) {
    const chunk = array.slice(i, i + chunkSize);
    result.push(...shuffleArray(chunk));
  }
  return result;
};

function AllPost() {
  const { user } = useAuthStore();
  const navigate = useNavigate();
  const [previewUrl, setPreviewUrl] = useState(null);
  const { posts, setPosts, page: storePage, hasMore: storeHasMore, isLoaded: feedIsLoaded, setScrollTop, scrollTop, setFeedState } = useFeedStore();
  const [loading, setLoading] = useState(!feedIsLoaded);
  const [commentText, setCommentText] = useState("");
  const [commentPost, setCommentPost] = useState(null);
  const [likePost, setLikePost] = useState(null);
  const [sharePost, setSharePost] = useState(null);
  const [imagePost, setImagePost] = useState(null);
  const [modalIndex, setModalIndex] = useState(0);
  const [showAuthModal, setShowAuthModal] = useState(false);
  const [showFilterModal, setShowFilterModal] = useState(false);
  const feedContainerRef = useRef(null);

  const handleFilterTopic = (tag) => {
    const cleanTag = tag.replace(/[^a-zA-Z0-9]/g, "");
    navigate(`/search?q=${encodeURIComponent(cleanTag)}`);
  };

  const [fetchingMore, setFetchingMore] = useState(false);
  const [hasMore, setHasMore] = useState(storeHasMore);

  const isFetchingRef = useRef(false);
  const pageRef = useRef(storePage);
  const hasMoreRef = useRef(storeHasMore);

  const fetchGlobalFeed = useCallback(async (pageNum = 0, search = "") => {
    if (pageNum > 0 && !hasMoreRef.current) {
      isFetchingRef.current = false;
      return;
    }

    // Set lock synchronously before any async operations
    isFetchingRef.current = true;

    try {
      if (pageNum === 0) {
        setLoading(true);
      } else {
        setFetchingMore(true);
      }

      let fetchedPosts = [];
      let isLast = true;

      const res = await API.get("/posts/feed", {
        params: {
          page: pageNum,
          size: 10,
          sortBy: "created_at",
          direction: "DESC",
          ...(search.trim() ? { search: search.trim() } : {}),
        },
      });

      const payload = res.data?.data || res.data;
      fetchedPosts = payload?.posts || (Array.isArray(payload) ? payload : []);
      isLast =
        typeof payload?.isLastPage === "boolean"
          ? payload.isLastPage
          : typeof payload?.lastPage === "boolean"
          ? payload.lastPage
          : typeof payload?.last === "boolean"
          ? payload.last
          : payload?.pageNumber !== undefined && payload?.totalPages !== undefined
          ? payload.pageNumber >= payload.totalPages - 1
          : fetchedPosts.length < 10;

      if (Array.isArray(fetchedPosts)) {
        const chunkShuffled = shuffleInChunks(fetchedPosts, 5);

        setPosts((prev) => {
          if (pageNum === 0) return chunkShuffled;

          const postMap = new Map(prev.map((p) => [p.id || p._id, p]));
          const uniqueNewPosts = chunkShuffled.filter((p) => {
            const key = p.id || p._id;
            return key && !postMap.has(key);
          });

          return [...prev, ...uniqueNewPosts];
        });

        const nextHasMore = !isLast;
        setHasMore(nextHasMore);
        hasMoreRef.current = nextHasMore;
        pageRef.current = pageNum;
        setFeedState({ page: pageNum, hasMore: nextHasMore, isLoaded: true });
      } else {
        if (pageNum === 0) setPosts([]);
        setHasMore(false);
        hasMoreRef.current = false;
      }
    } catch (error) {
      console.error("Fetch feed error:", error);
      // Suppress 429 rate-limit toast spam during background pagination
      if (error?.response?.status !== 429) {
        showFeedErrorToast("Failed to load posts. Please try again.");
      }
    } finally {
      setLoading(false);
      setFetchingMore(false);
      if (pageNum === 0) {
        isFetchingRef.current = false;
      } else {
        setTimeout(() => {
          isFetchingRef.current = false;
        }, 250);
      }
    }
  }, []);

  const loadNextPage = useCallback(() => {
    if (isFetchingRef.current || !hasMoreRef.current || loading || fetchingMore) {
      return;
    }
    const nextPage = pageRef.current + 1;
    fetchGlobalFeed(nextPage);
  }, [loading, fetchingMore, fetchGlobalFeed]);

  useEffect(() => {
    if (!feedIsLoaded) {
      pageRef.current = 0;
      hasMoreRef.current = true;
      setHasMore(true);
      isFetchingRef.current = false;
      fetchGlobalFeed(0);
    } else if (feedContainerRef.current && scrollTop > 0) {
      requestAnimationFrame(() => {
        if (feedContainerRef.current) {
          feedContainerRef.current.scrollTop = scrollTop;
        }
      });
    }
  }, [fetchGlobalFeed, feedIsLoaded]);

  const [sentinelNode, setSentinelNode] = useState(null);

  useEffect(() => {
    if (!sentinelNode || !hasMore || loading) return;

    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0]?.isIntersecting && !isFetchingRef.current && hasMoreRef.current) {
          loadNextPage();
        }
      },
      {
        root: feedContainerRef.current || null,
        rootMargin: "350px 0px",
        threshold: 0,
      }
    );

    observer.observe(sentinelNode);

    return () => {
      observer.disconnect();
    };
  }, [sentinelNode, hasMore, loading, loadNextPage]);

  const handleContainerScroll = useCallback(
    (e) => {
      const el = e.currentTarget;
      if (!el || isFetchingRef.current || !hasMoreRef.current || fetchingMore || loading) return;

      const { scrollTop, scrollHeight, clientHeight } = el;
      if (scrollTop + clientHeight >= scrollHeight - 350) {
        loadNextPage();
      }
    },
    [loadNextPage, fetchingMore, loading]
  );



  const handleLike = async (postToLike) => {
    if (!user) return setShowAuthModal(true);

    const postId = postToLike.id || postToLike._id;
    if (!postId) return;

    const currentUserObj = {
      id: user?.id || user?._id,
      _id: user?.id || user?._id,
      hotdropId: user?.hotdropId,
      profilePicture: user?.profilePicture || user?.profileImageUrl,
    };

    const prevLikedState = Boolean(
      postToLike.liked ??
      (postToLike.likes?.some((l) => String(l.id || l._id || l) === String(user?.id || user?._id)))
    );
    const prevLikeCount = postToLike.likeCount ?? postToLike.likes?.length ?? 0;
    const prevLikes = postToLike.likes || [];

    const optimisticLiked = !prevLikedState;
    const optimisticCount = Math.max(0, prevLikeCount + (optimisticLiked ? 1 : -1));
    const optimisticLikes = optimisticLiked
      ? [currentUserObj, ...prevLikes.filter((l) => String(l.id || l._id || l) !== String(user?.id || user?._id))]
      : prevLikes.filter((l) => String(l.id || l._id || l) !== String(user?.id || user?._id));

    const applyOptimistic = (p) => {
      const pId = p.id || p._id;
      if (String(pId) === String(postId)) {
        return {
          ...p,
          likeCount: optimisticCount,
          liked: optimisticLiked,
          likes: optimisticLikes,
        };
      }
      return p;
    };

    setPosts((prev) => prev.map(applyOptimistic));
    setImagePost((prev) => (prev ? applyOptimistic(prev) : null));
    setLikePost((prev) => (prev ? applyOptimistic(prev) : null));

    try {
      const res = await API.post(`/posts/like-post/${postId}`);
      if (res.status === 200 || res.data?.statusCode === 200) {
        const payloadData = res.data?.data || res.data;
        const finalLikeCount = typeof payloadData?.likeCount === "number" ? payloadData.likeCount : optimisticCount;
        const finalLiked = payloadData?.liked ?? payloadData?.isLiked ?? optimisticLiked;

        const applyFinal = (p) => {
          const pId = p.id || p._id;
          if (String(pId) === String(postId)) {
            return {
              ...p,
              likeCount: finalLikeCount,
              liked: finalLiked,
            };
          }
          return p;
        };

        setPosts((prev) => prev.map(applyFinal));
        setImagePost((prev) => (prev ? applyFinal(prev) : null));
        setLikePost((prev) => (prev ? applyFinal(prev) : null));
      }
    } catch (err) {
      console.error("Could not update like, undoing change:", err);
      const rollback = (p) => {
        const pId = p.id || p._id;
        if (String(pId) === String(postId)) {
          return {
            ...p,
            likeCount: prevLikeCount,
            liked: prevLikedState,
            likes: prevLikes,
          };
        }
        return p;
      };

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
        commentCount: (commentPost.commentCount || commentPost.comments?.length || 0) + 1 
      };

      setPosts((prevPosts) => prevPosts.map((p) => 
        String(p.id || p._id) === String(targetPostId) ? updatedPostObj : p
      ));

      setCommentPost(updatedPostObj);

      if (imagePost && (imagePost.id || imagePost._id) === targetPostId) {
        setImagePost(updatedPostObj);
      }

      setCommentText(""); 
    } catch (error) {
      console.error("Comment error:", error);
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

  const handleSave = async (postToSave) => {
    if (!user) return setShowAuthModal(true);
    const postId = postToSave.id || postToSave._id;
    if (!postId) return;

    const prevSaved = isPostSaved(postToSave);
    const nextSaved = !prevSaved;

    setPosts((prev) => prev.map((p) => applySavedFlag(p, postId, nextSaved)));
    setImagePost((prev) => applySavedFlag(prev, postId, nextSaved));

    try {
      const finalSaved = await toggleSavedPostRequest(postId, nextSaved);
      syncSavedStateAcrossApp(postId, finalSaved);
      showSuccessToast(finalSaved ? "Post saved" : "Post removed from saved");
    } catch (err) {
      setPosts((prev) => prev.map((p) => applySavedFlag(p, postId, prevSaved)));
      setImagePost((prev) => applySavedFlag(prev, postId, prevSaved));
      if (err.response?.status === 401) {
        setShowAuthModal(true);
      } else if (err.response?.status !== 429) {
        showErrorToast(err.response?.data?.message || "Could not update saved post");
      }
    }
  };

  useEffect(() => {
    const handlePostUpdated = (e) => {
      const updatedPost = e.detail;
      if (!updatedPost) return;
      const updatedId = String(updatedPost.id || updatedPost._id || "");
      setImagePost((prev) =>
        prev && String(prev.id || prev._id || "") === updatedId
          ? mergeUpdatedPost(prev, updatedPost)
          : prev
      );
    };
    const handlePostSaved = (e) => {
      const { postId, saved } = e.detail || {};
      if (!postId) return;
      setImagePost((prev) => applySavedFlag(prev, postId, saved));
    };
    window.addEventListener("hotdrop:post-updated", handlePostUpdated);
    window.addEventListener("hotdrop:post-saved", handlePostSaved);
    return () => {
      window.removeEventListener("hotdrop:post-updated", handlePostUpdated);
      window.removeEventListener("hotdrop:post-saved", handlePostSaved);
    };
  }, []);

  if (loading) {
    return (
      <div className="min-h-screen bg-[#f8fafc] pt-20 px-4">
        <div className="max-w-7xl mx-auto grid grid-cols-1 lg:grid-cols-4 gap-8">
          <div className="hidden lg:block">
            <div className="bg-white rounded-3xl p-6 h-64 animate-pulse border border-slate-200" />
          </div>
          <div className="col-span-1 lg:col-span-2 space-y-6">
            <PostSkeleton count={3} />
          </div>
        </div>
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
          ref={feedContainerRef}
          onScroll={handleContainerScroll}
          className="col-span-1 lg:col-span-2 h-full overflow-y-auto pt-2 pb-6 space-y-6 sm:space-y-8 pr-1 [scrollbar-width:none] [-ms-overflow-style:none] [&::-webkit-scrollbar]:hidden"
        >

          <QuickTopicBar
            onOpenFilter={() => setShowFilterModal(true)}
            onSelectTopic={handleFilterTopic}
            className="bg-white rounded-3xl p-3 px-3.5 border border-slate-200/80 shadow-sm"
          />

          {loading ? (
            <PostSkeleton count={2} />
          ) : posts.length === 0 ? (

            <div className="bg-white rounded-3xl p-10 text-center border border-slate-200/80 shadow-sm space-y-4">
              <div className="w-16 h-16 bg-blue-50 text-blue-600 rounded-2xl flex items-center justify-center mx-auto">
                <Flame size={32} />
              </div>
              <h3 className="text-base font-black text-slate-900 uppercase tracking-tight">No project Found</h3>
              <p className="text-xs text-slate-500 max-w-sm mx-auto">
                Be the first developer to project a live project on HotDrop today!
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

          <LoadMoreTrigger
            hasMore={hasMore}
            loadingMore={fetchingMore}
            onLoadMore={loadNextPage}
            sentinelRef={setSentinelNode}
            mode="both"
            label="Load More Projects"
            showEndMessage={posts.length > 0}
            endMessage="You've reached the end of the feed"
          />

        </div>

        <div className="hidden lg:block h-full overflow-y-auto pt-2 pb-6 pr-1 [scrollbar-width:none] [-ms-overflow-style:none] [&::-webkit-scrollbar]:hidden">
          <Sponser />
        </div>

      </div>

      <AuthRequiredModal
        isOpen={showAuthModal}
        onClose={() => setShowAuthModal(false)}
      />

      <TechFilterModal
        isOpen={showFilterModal}
        onClose={() => setShowFilterModal(false)}
        onSelectTag={handleFilterTopic}
      />

      <AnimatePresence>
        {previewUrl && (
          <PreviewModal key={previewUrl} url={previewUrl} onClose={() => setPreviewUrl(null)} />
        )}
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
              setPosts((prevPosts) =>
                prevPosts.map((p) => ((p.id || p._id) === updId ? nextVal : p))
              );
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

export default AllPost;
