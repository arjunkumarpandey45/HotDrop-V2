import { Heart, MessageCircle, Share2, Bookmark } from "lucide-react";

function PostActions({
  isLiked = false,
  isSaved = false,
  likeCount = 0,
  commentCount = 0,
  onLike,
  onViewLikes,
  onComment,
  onShare,
  onSave,
  className = "",
}) {
  return (
    <div className={`flex items-center justify-between ${className}`}>
      <div className="flex items-center gap-5 sm:gap-6">
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              if (onLike) onLike(e);
            }}
            aria-label={isLiked ? "Unlike post" : "Like post"}
            title={isLiked ? "Unlike post" : "Like post"}
            className="flex items-center cursor-pointer group/like bg-transparent border-0 p-0"
          >
            <Heart
              size={20}
              className={`transition-all duration-200 ${
                isLiked
                  ? "fill-red-500 text-red-500"
                  : "text-slate-400 group-hover/like:text-red-500"
              }`}
            />
          </button>
          {onViewLikes ? (
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                onViewLikes(e);
              }}
              aria-label="View users who liked this post"
              className="text-xs font-bold text-slate-800 hover:text-blue-600 transition-colors cursor-pointer bg-transparent border-0 p-0"
            >
              {likeCount}
            </button>
          ) : (
            <span className="text-xs font-bold text-slate-800">{likeCount}</span>
          )}
        </div>

        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            if (onComment) onComment(e);
          }}
          aria-label="View comments"
          title="Comments"
          className="flex items-center gap-1.5 cursor-pointer group/comment bg-transparent border-0 p-0"
        >
          <MessageCircle
            size={20}
            className="text-slate-400 group-hover/comment:text-blue-600 transition-colors"
          />
          <span className="text-xs font-bold text-slate-800">{commentCount}</span>
        </button>

        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            if (onShare) onShare(e);
          }}
          aria-label="Share post"
          title="Share post"
          className="flex items-center cursor-pointer group/share bg-transparent border-0 p-0 text-slate-400 hover:text-blue-600 transition-colors"
        >
          <Share2 size={20} />
        </button>
      </div>

      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          if (onSave) onSave(e);
        }}
        aria-label={isSaved ? "Remove saved post" : "Save post"}
        title={isSaved ? "Remove saved post" : "Save post"}
        className="flex items-center cursor-pointer group/save bg-transparent border-0 p-0"
      >
        <Bookmark
          size={20}
          className={`transition-colors ${
            isSaved
              ? "fill-blue-600 text-blue-600"
              : "text-slate-400 group-hover/save:text-blue-600"
          }`}
        />
      </button>
    </div>
  );
}

export default PostActions;
