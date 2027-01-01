export function isPostSaved(post) {
  return Boolean(post?.saved ?? post?.isSaved);
}

export function applySavedFlag(post, postId, saved) {
  if (!post) return post;
  return String(post.id || post._id || "") === String(postId)
    ? { ...post, saved, isSaved: saved }
    : post;
}
