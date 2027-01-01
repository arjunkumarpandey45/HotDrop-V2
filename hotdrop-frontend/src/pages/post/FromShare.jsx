import { useState, useEffect } from "react";
import { useParams, useNavigate, Link } from "react-router-dom";
import { useAuthStore, useUIStore } from "../../store/useAuthStore";
import { ArrowLeft } from "lucide-react";
import AuthRequiredModal from "../../components/modals/AuthRequiredModal";
import CommentModal from "../../components/modals/CommentModal";
import LikeModal from "../../components/modals/LikeModal";
import ShareModal from "../../components/modals/ShareModal";
import ImageModal from "../../components/modals/ImageModal";
import PreviewModal from "../../components/modals/PreviewModal";
import PostCard from "../../components/post/PostCard";
import API from "../../api/Api";
import { showErrorToast, showSuccessToast } from "../../toast/Toast";
import { AnimatePresence } from "framer-motion";
import { mergeUpdatedPost } from "../../utils/postHelpers";
import { applySavedFlag, isPostSaved, syncSavedStateAcrossApp, toggleSavedPostRequest } from "../../utils/savedPosts";


const postShareCache = new Map();

function FromShare() {
  const { postId } = useParams();
  const { user } = useAuthStore();
  const openEditPost = useUIStore((state) => state.openEditPost);
  const navigate = useNavigate();

  const [previewUrl, setPreviewUrl] = useState(null);
  const cachedPost = postId ? postShareCache.get(postId) : null;
  const [post, setPost] = useState(() => cachedPost || null);
  const [loading, setLoading] = useState(() => !cachedPost);
  const [commentText, setCommentText] = useState("");
  const [commentPost, setCommentPost] = useState(null);
  const [likePost, setLikePost] = useState(null);
  const [sharePost, setSharePost] = useState(null);
  const [showAuthModal, setShowAuthModal] = useState(false);
  const [imagePost, setImagePost] = useState(null);
  const [modalIndex, setModalIndex] = useState(0);

  useEffect(() => {
    const fetchSinglePost = async () => {
      try {
        if (!postShareCache.has(postId)) { setLoading(true); }
        const shareUrl = postId;

        let postData = null;
        try {
          const res = await API.get(`/posts/share-post/${shareUrl}`);
          const payload = res.data?.data || res.data;
          postData = payload?.post || payload;
        } catch {
          try {
            const res2 = await API.get(`/posts/get-post-by-postId/${shareUrl}`);
            const payload2 = res2.data?.data || res2.data;
            postData = payload2?.post || payload2;
          } catch (error_) {
            console.error("Fetch single post fallback error:", error_);
          }
        }
        if (postId && postData) { postShareCache.set(postId, postData); }
        setPost(postData);
      } catch (error) {
        console.error("Fetch single post error:", error);
        setPost(null);
      } finally {
        setLoading(false);
      }
    };
    if (postId) {
      fetchSinglePost().catch((error) => {
        console.error("Fetch single post error:", error);
      });
    }
  }, [postId]);

  useEffect(() => {
    const handlePostUpdated = (e) => {
      const updatedPost = e.detail;
      if (!updatedPost) return;
      const updatedId = String(updatedPost.id || updatedPost._id || "");
      if (postId && updatedId) {
        if (postShareCache.has(postId)) {
          postShareCache.set(postId, mergeUpdatedPost(postShareCache.get(postId), updatedPost));
        }
        if (updatedPost.shareUrl) {
          postShareCache.set(updatedPost.shareUrl, updatedPost);
        }
      }
      setPost((prev) =>
        prev && String(prev.id || prev._id || "") === updatedId
          ? mergeUpdatedPost(prev, updatedPost)
          : prev
      );
      setImagePost((prev) =>
        prev && String(prev.id || prev._id || "") === updatedId
          ? mergeUpdatedPost(prev, updatedPost)
          : prev
      );
    };
    const handlePostSaved = (e) => {
      const { postId: savedPostId, saved } = e.detail || {};
      if (!savedPostId) return;
      setPost((prev) => applySavedFlag(prev, savedPostId, saved));
      setImagePost((prev) => applySavedFlag(prev, savedPostId, saved));
      if (postId && postShareCache.has(postId)) {
        postShareCache.set(postId, applySavedFlag(postShareCache.get(postId), savedPostId, saved));
      }
    };
    window.addEventListener("hotdrop:post-updated", handlePostUpdated);
    window.addEventListener("hotdrop:post-saved", handlePostSaved);
    return () => {
      window.removeEventListener("hotdrop:post-updated", handlePostUpdated);
      window.removeEventListener("hotdrop:post-saved", handlePostSaved);
    };
  }, [postId]);

  const handleLike = async (postToLike) => {
    if (!user) return setShowAuthModal(true);

    const targetId = postToLike.id || postToLike._id;
    if (!targetId) return;

    const prevLikedState = Boolean(postToLike.liked);
    const prevLikeCount = postToLike.likeCount ?? 0;

    const optimisticLiked = !prevLikedState;
    const optimisticCount = Math.max(0, prevLikeCount + (optimisticLiked ? 1 : -1));

    setPost((prev) => (prev ? {
      ...prev,
      likeCount: optimisticCount,
      liked: optimisticLiked,
    } : null));

    try {
      const res = await API.post(`/posts/like-post/${targetId}`);
      if (res.status === 200 || res.data?.statusCode === 200) {
        const payloadData = res.data?.data || res.data;
        const finalLikeCount = typeof payloadData?.likeCount === "number" ? payloadData.likeCount : optimisticCount;
        const finalLiked = payloadData?.liked ?? payloadData?.isLiked ?? optimisticLiked;

        setPost((prev) => (prev ? {
          ...prev,
          likeCount: finalLikeCount,
          liked: finalLiked,
        } : null));
        
      }
    } catch (error) {
      setPost((prev) => (prev ? {
        ...prev,
        likeCount: prevLikeCount,
        liked: prevLikedState,
      } : null));
      if (error.response?.status !== 429) {
        showErrorToast(error.response?.data?.message || "Action failed");
      }
    }
  };

  const handleSave = async (postToSave) => {
    if (!user) return setShowAuthModal(true);
    const targetId = postToSave.id || postToSave._id;
    if (!targetId) return;

    const prevSaved = isPostSaved(postToSave);
    const nextSaved = !prevSaved;

    setPost((prev) => applySavedFlag(prev, targetId, nextSaved));
    setImagePost((prev) => applySavedFlag(prev, targetId, nextSaved));

    try {
      const finalSaved = await toggleSavedPostRequest(targetId, nextSaved);
      syncSavedStateAcrossApp(targetId, finalSaved);
      if (postId && postShareCache.has(postId)) {
        postShareCache.set(postId, applySavedFlag(postShareCache.get(postId), targetId, finalSaved));
      }
      showSuccessToast(finalSaved ? "Post saved" : "Post removed from saved");
    } catch (error) {
      setPost((prev) => applySavedFlag(prev, targetId, prevSaved));
      setImagePost((prev) => applySavedFlag(prev, targetId, prevSaved));
      if (error.response?.status === 401) {
        setShowAuthModal(true);
      } else if (error.response?.status !== 429) {
        showErrorToast(error.response?.data?.message || "Could not update saved post");
      }
    }
  };

  const submitComment = async (e) => {
    e.preventDefault();
    if (!user) return setShowAuthModal(true);
    if (!commentText.trim()) return;

    const targetId = post?.id || post?._id;
    const textToSubmit = commentText;

    try {
      const res = await API.post(`/posts/comment-to-post/${targetId}`, {
        text: textToSubmit,
      });
      const rawComment = res.data?.data?.comment || res.data?.data || res.data;
      const newComment = {
        id: rawComment.id || rawComment._id || String(Date.now()),
        text: rawComment.text || rawComment.comment || textToSubmit,
        createdAt: rawComment.createdAt || new Date().toISOString(),
        user: (typeof rawComment.user === "object" && rawComment.user?.hotdropId ? rawComment.user : null) ||
              (typeof rawComment.creator === "object" && rawComment.creator?.hotdropId ? rawComment.creator : null) ||
              user,
      };

      const updateFn = (prev) => {
        if (!prev) return null;
        const updatedComments = [newComment, ...(prev.comments || [])];
        return {
          ...prev,
          comments: updatedComments,
          commentCount: updatedComments.length,
        };
      };

      setPost(updateFn);
      setCommentPost(updateFn);
      setImagePost(updateFn);

      setCommentText("");
      
    } catch (error) {
      console.error("Comment submit error in FromShare:", error);
      if (error.response?.status !== 429) {
        showErrorToast(error.response?.data?.message || "Error adding comment");
      }
    }
  };

  if (loading) {
    return (
      <div className="h-screen flex items-center justify-center font-black text-blue-600 tracking-widest uppercase animate-pulse text-sm">
        Loading Project...
      </div>
    );
  }

  if (!post) {
    return (
      <div className="h-screen flex flex-col items-center justify-center font-bold text-slate-800 gap-2">
        <span className="text-xl">404 -Project Not Found</span>
        <button onClick={() => navigate("/")} className="text-xs text-blue-600 hover:underline">
          Go to Home
        </button>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-[#f8fafc] pt-2.5 pb-6 px-2 sm:px-4 flex flex-col justify-start sm:justify-center">
      <div className="w-full max-w-7xl mx-auto grid grid-cols-1 lg:grid-cols-4 gap-6 lg:gap-8 items-start">
        <div className="col-span-1 lg:col-start-2 lg:col-span-2 pr-1 space-y-2.5">

          <div className="flex justify-between items-center px-1">
            <button
              onClick={() => navigate(-1)}
              className="flex items-center gap-1 px-2.5 py-1 bg-white border border-slate-200/80 rounded-xl text-[11px] font-extrabold uppercase text-slate-600 hover:text-blue-600 hover:border-blue-200 transition-all shadow-sm cursor-pointer"
            >
              <ArrowLeft size={14} /> Back
            </button>
            <Link to="/" className="text-xs font-black tracking-widest uppercase select-none cursor-pointer transition active:scale-95 hover:opacity-80">
              <span className="text-orange-500">Hot</span>
              <span className="text-blue-600">Drop</span>
            </Link>
          </div>

          <PostCard
            post={post}
            allowPublicAccess
            onLike={handleLike}
            onImageClick={(p, idx) => {
              setImagePost(p);
              setModalIndex(idx ?? 0);
            }}
            onComment={(p) => setCommentPost(p)}
            onShare={(p) => setSharePost(p)}
            onSave={handleSave}
            onViewLikes={(p) => setLikePost(p)}
            onPreview={(url) => setPreviewUrl(url)}
            onRequireAuth={() => setShowAuthModal(true)}
            onEdit={openEditPost}
          />
        </div>
      </div>

      <AuthRequiredModal
        isOpen={showAuthModal}
        onClose={() => setShowAuthModal(false)}
      />

      <AnimatePresence>
        {previewUrl && (
          <PreviewModal
            key={previewUrl}
            url={previewUrl}
            onClose={() => setPreviewUrl(null)}
          />
        )}
      </AnimatePresence>

      {imagePost && (
        <ImageModal
          post={post}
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
          post={post}
          commentText={commentText}
          setCommentText={setCommentText}
          submitComment={submitComment}
          onClose={() => setCommentPost(null)}
          setCommentPost={(upd) => {
            const updatedValue = typeof upd === "function" ? upd(commentPost || post) : upd;
            setCommentPost(updatedValue);
            setPost(updatedValue);
            if (imagePost) setImagePost(updatedValue);
          }}
        />
      )}

      {sharePost && <ShareModal post={post} onClose={() => setSharePost(null)} />}
      {likePost && <LikeModal post={post} onClose={() => setLikePost(null)} />}
    </div>
  );
}

export default FromShare;
