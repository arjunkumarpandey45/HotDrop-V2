import { useState, useEffect } from "react";
import { useParams, Link, useNavigate } from "react-router-dom";
import axios from "../../api/Api";
import { 
  Edit, 
  Loader2, 
  X, 
  Share2, 
  Mail, 
  UserPlus, 
  UserMinus,
  Calendar,
  CheckCircle2,
  Flame,
  Users,
  Camera
} from "lucide-react";
import { useAuthStore } from "../../store/useAuthStore";
import { showErrorToast, showProfileUpdatedToast } from "../../toast/Toast";

import EmailModal from "../../components/modals/EmailModal";
import EditProfileModal from "../../components/modals/EditProfileModal";
import FollowersModal from "../../components/modals/FollowersModal";
import FollowingModal from "../../components/modals/FollowingModal";
import ShareProfileModal from "../../components/modals/ShareProfileModal";
import UserPost from "../post/UserPost";
import dp from "../../assets/dp.jpg";
import { mergeDeduplicated } from "../../hooks/usePaginatedFetch";
import { mergeUpdatedPost } from "../../utils/postHelpers";

const getEntityId = (obj) => {
  if (!obj) return "";
  if (typeof obj === "string" || typeof obj === "number") return String(obj);
  return String(obj.id || obj._id || obj.userId || obj.targetUserId || "");
};

const checkIsFollowing = (targetUserData, currentUserData) => {
  if (!targetUserData) return false;

  if (typeof targetUserData.isFollowing === "boolean") {
    return targetUserData.isFollowing;
  }
  if (typeof targetUserData.isFollowedByMe === "boolean") {
    return targetUserData.isFollowedByMe;
  }
  if (typeof targetUserData.isFollowed === "boolean") {
    return targetUserData.isFollowed;
  }
  if (typeof targetUserData.following === "boolean") {
    return targetUserData.following;
  }

  const myUserId = getEntityId(currentUserData);
  const targetUserId = getEntityId(targetUserData);

  if (myUserId && Array.isArray(targetUserData.followers)) {
    const found = targetUserData.followers.some(
      (f) => getEntityId(f) === myUserId
    );
    if (found) return true;
  }

  if (targetUserId && Array.isArray(currentUserData?.following)) {
    const found = currentUserData.following.some(
      (f) => getEntityId(f) === targetUserId
    );
    if (found) return true;
  }

  return false;
};

const profileCache = new Map();

function EditUserProfile() {
  const { hotdropId } = useParams();
  const navigate = useNavigate();
  const loggedInUser = useAuthStore((state) => state.user);
  const isLoggedIn = useAuthStore((state) => state.isLoggedIn);
  const isCheckingAuth = useAuthStore((state) => state.isCheckingAuth);
  const setUser = useAuthStore((state) => state.setUser);
  const checkAuth = useAuthStore((state) => state.checkAuth);

  const [searchedUser, setSearchedUser] = useState(null);
  const [fetchingUser, setFetchingUser] = useState(false);
  const [fetchError, setFetchError] = useState(null);
  const [isFollowing, setIsFollowing] = useState(false);
  const [isFollower, setIsFollower] = useState(false);
  const [followLoading, setFollowLoading] = useState(false);
  const [postsPage, setPostsPage] = useState(0);
  const [postsHasMore, setPostsHasMore] = useState(false);
  const [postsLoadingMore, setPostsLoadingMore] = useState(false);

  const myUserId = getEntityId(loggedInUser);
  const searchedUserId = getEntityId(searchedUser);

  const isOwnProfile =
    !hotdropId ||
    (loggedInUser?.hotdropId &&
      hotdropId.toLowerCase() === loggedInUser.hotdropId.toLowerCase()) ||
    (loggedInUser?.username &&
      hotdropId.toLowerCase() === loggedInUser.username.toLowerCase()) ||
    (myUserId && searchedUserId && myUserId === searchedUserId);

  const [showEmailModal, setShowEmailModal] = useState(false);
  const [showEditModal, setShowEditModal] = useState(false);
  const [showFollowers, setShowFollowers] = useState(false);
  const [showFollowing, setShowFollowing] = useState(false);
  const [showFullImage, setShowFullImage] = useState(false);
  const [showShareModal, setShowShareModal] = useState(false);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    const handlePostUpdated = (e) => {
      const updatedPost = e.detail;
      if (!updatedPost) return;
      const updatedId = String(updatedPost.id || updatedPost._id || "");
      profileCache.clear();
      setSearchedUser((prev) => {
        if (!prev || !Array.isArray(prev.posts)) return prev;
        return {
          ...prev,
          posts: prev.posts.map((p) =>
            String(p.id || p._id || "") === updatedId
              ? mergeUpdatedPost(p, updatedPost)
              : p
          ),
        };
      });
    };
    window.addEventListener("hotdrop:post-updated", handlePostUpdated);
    return () => window.removeEventListener("hotdrop:post-updated", handlePostUpdated);
  }, []);

  useEffect(() => {
    if (isOwnProfile) {
      // eslint-disable-next-line react-hooks/set-state-in-effect
      setSearchedUser(null);
      setFetchError(null);
      const myId = getEntityId(loggedInUser);
      if (myId) {
        axios
          .get(`/posts/get-user-post/${myId}`, {
            params: { page: 0, size: 10 },
          })
          .then((postsRes) => {
            const postsPayload =
              postsRes.data?.data || postsRes.data?.posts || postsRes.data;
            const fetchedPosts = Array.isArray(postsPayload)
              ? postsPayload
              : Array.isArray(postsPayload?.content)
              ? postsPayload.content
              : Array.isArray(postsPayload?.posts)
              ? postsPayload.posts
              : [];

            const total = postsPayload?.totalElements ?? fetchedPosts.length;
            const isLast =
              typeof postsPayload?.isLastPage === "boolean"
                ? postsPayload.isLastPage
                : typeof postsPayload?.last === "boolean"
                ? postsPayload.last
                : fetchedPosts.length < 10;

            useAuthStore.setState((state) => ({
              user: state.user
                ? { ...state.user, posts: fetchedPosts, postCount: total }
                : null,
              userPosts: fetchedPosts,
            }));
            setPostsPage(0);
            setPostsHasMore(!isLast);
          })
          .catch((postsErr) => {
            console.warn("Failed to fetch my paginated posts:", postsErr);
          });
      } else if (isLoggedIn && typeof checkAuth === "function") {
        checkAuth();
      }
      return;
    }

    if (!hotdropId) return;

    const fetchUserProfile = async () => {
      try {
        setFetchingUser(true);
        setFetchError(null);
        const res = await axios.get(`/users/search/${hotdropId}`);

        const payload = res.data?.data || res.data;
        let userData = null;

        if (Array.isArray(payload)) {
          userData =
            payload.find(
              (u) => u.hotdropId?.toLowerCase() === hotdropId.toLowerCase()
            ) || payload[0];
        } else if (payload?.user) {
          userData = {
            ...payload.user,
            posts: payload.posts || payload.user.posts || [],
          };
        } else {
          userData = payload;
        }

        if (!userData || (!userData.id && !userData._id && !userData.hotdropId)) {
          setFetchError("User profile not found");
          setSearchedUser(null);
          return;
        }

        const targetUserId = getEntityId(userData);
        if (targetUserId) {
          try {
            const postsRes = await axios.get(`/posts/get-user-post/${targetUserId}`, {
              params: { page: 0, size: 10 },
            });
            const postsPayload =
              postsRes.data?.data || postsRes.data?.posts || postsRes.data;
            const fetchedPosts = Array.isArray(postsPayload)
              ? postsPayload
              : Array.isArray(postsPayload?.content)
              ? postsPayload.content
              : Array.isArray(postsPayload?.posts)
              ? postsPayload.posts
              : [];

            const total = postsPayload?.totalElements ?? fetchedPosts.length;
            const isLast =
              typeof postsPayload?.isLastPage === "boolean"
                ? postsPayload.isLastPage
                : typeof postsPayload?.last === "boolean"
                ? postsPayload.last
                : fetchedPosts.length < 10;

            userData = {
              ...userData,
              posts: fetchedPosts,
              postCount: total,
            };
            setPostsPage(0);
            setPostsHasMore(!isLast);
          } catch (postsErr) {
            console.warn(
              `Could not load user posts:`,
              postsErr
            );
          }
        }

        if (hotdropId) { profileCache.set(hotdropId.toLowerCase(), userData); }
        setSearchedUser(userData);

        let initialFollowing = checkIsFollowing(userData, loggedInUser);
        let initialIsFollower = userData?.isFollower ?? userData?.isFollowingMe ?? userData?.followsMe ?? false;

        const myUserId = getEntityId(loggedInUser);
        if (myUserId && targetUserId) {
          try {
            const followingRes = await axios.get(`/users/${myUserId}/get-all-following`, {
              params: { page: 0, size: 100 },
            });
            const followingPayload = followingRes.data?.data || followingRes.data;
            const followingList = Array.isArray(followingPayload)
              ? followingPayload
              : followingPayload?.content || followingPayload?.following || [];

            const isFoundInFollowing = followingList.some((u) => {
              const uId = getEntityId(u);
              const uHandle = (u.hotdropId || u.username || "").toLowerCase();
              return (
                (uId && uId === targetUserId) ||
                (uHandle && uHandle === (userData.hotdropId || hotdropId).toLowerCase())
              );
            });

            if (isFoundInFollowing) {
              initialFollowing = true;
            }
          } catch (followingErr) {
            console.warn("Could not verify following list:", followingErr);
          }

          try {
            const followersRes = await axios.get(`/users/${myUserId}/get-all-followers`, {
              params: { page: 0, size: 100 },
            });
            const followersPayload = followersRes.data?.data || followersRes.data;
            const followersList = Array.isArray(followersPayload)
              ? followersPayload
              : followersPayload?.content || followersPayload?.followers || [];

            const isFoundInFollowers = followersList.some((u) => {
              const uId = getEntityId(u);
              const uHandle = (u.hotdropId || u.username || "").toLowerCase();
              return (
                (uId && uId === targetUserId) ||
                (uHandle && uHandle === (userData.hotdropId || hotdropId).toLowerCase())
              );
            });

            if (isFoundInFollowers) {
              initialIsFollower = true;
            }
          } catch (followersErr) {
            console.warn("Could not verify followers list:", followersErr);
          }
        }

        setIsFollowing(initialFollowing);
        setIsFollower(initialIsFollower);
      } catch (err) {
        console.error("Failed to fetch user profile:", err);
        setFetchError(err.response?.data?.message || "User profile not found");
        setSearchedUser(null);
      } finally {
        setFetchingUser(false);
      }
    };

    fetchUserProfile().catch((err) => {
      console.error("Failed to fetch user profile:", err);
    });
  }, [hotdropId, isOwnProfile, loggedInUser?.id, loggedInUser?._id]);

  const displayUser = isOwnProfile ? loggedInUser : searchedUser;

  const handleFollowToggle = async () => {
    if (!isLoggedIn) {
      showErrorToast("Please login to follow user");
      return;
    }
    if (isOwnProfile) return;
    const targetUserId = getEntityId(displayUser);
    if (myUserId && targetUserId && myUserId === targetUserId) {
      showErrorToast("You cannot follow yourself");
      return;
    }
    if (!targetUserId) return;

    // 1. Snapshot previous state for rollback on error
    const prevFollowingState = isFollowing;
    const prevSearchedUser = searchedUser ? { ...searchedUser } : null;
    const prevAuthUser = useAuthStore.getState().user;
    const prevFollowingList = Array.isArray(prevAuthUser?.following) ? [...prevAuthUser.following] : [];
    const prevFollowingCount = prevAuthUser?.followingCount ?? prevFollowingList.length;

    // 2. Optimistic target state
    const newFollowingState = !prevFollowingState;

    // 3. Update isFollowing immediately (instant button toggle)
    setIsFollowing(newFollowingState);

    // 4. Update searchedUser immediately (instant follower count +1 or -1)
    setSearchedUser((prev) => {
      if (!prev) return prev;
      const currentFollowersCount =
        prev.followerCount ?? prev.followers?.length ?? 0;
      const myId = getEntityId(loggedInUser);
      let updatedFollowers = Array.isArray(prev.followers)
        ? [...prev.followers]
        : [];

      if (newFollowingState) {
        if (myId && !updatedFollowers.some((f) => getEntityId(f) === myId)) {
          updatedFollowers.push(loggedInUser || myId);
        }
      } else if (myId) {
        updatedFollowers = updatedFollowers.filter(
          (f) => getEntityId(f) !== myId
        );
      }

      return {
        ...prev,
        isFollowing: newFollowingState,
        isFollowedByMe: newFollowingState,
        followers: updatedFollowers,
        followerCount: newFollowingState
          ? currentFollowersCount + 1
          : Math.max(0, currentFollowersCount - 1),
      };
    });

    // 5. Update logged-in user in useAuthStore immediately (instant followingCount +1 or -1)
    useAuthStore.setState((state) => {
      if (!state.user) return state;
      const currentFollowingCount =
        state.user.followingCount ?? state.user.following?.length ?? 0;
      let myFollowingList = Array.isArray(state.user.following)
        ? [...state.user.following]
        : [];

      if (newFollowingState) {
        if (!myFollowingList.some((f) => getEntityId(f) === targetUserId)) {
          myFollowingList.push(displayUser || targetUserId);
        }
      } else {
        myFollowingList = myFollowingList.filter(
          (f) => getEntityId(f) !== targetUserId
        );
      }

      return {
        user: {
          ...state.user,
          following: myFollowingList,
          followingCount: newFollowingState
            ? currentFollowingCount + 1
            : Math.max(0, currentFollowingCount - 1),
        },
      };
    });

    // 6. Background API call with rollback on error
    try {
      const res = await axios.post("/users/follow", {
        userIdToFollow: String(targetUserId),
        targetUserId: String(targetUserId),
        userId: String(targetUserId),
        id: String(targetUserId),
      });

      const resData = res.data?.data || res.data;

      let serverFollowingState = null;
      if (typeof resData?.following === "boolean") {
        serverFollowingState = resData.following;
      } else if (typeof resData?.isFollowing === "boolean") {
        serverFollowingState = resData.isFollowing;
      } else if (typeof resData?.isFollowed === "boolean") {
        serverFollowingState = resData.isFollowed;
      }

      if (serverFollowingState !== null && serverFollowingState !== newFollowingState) {
        setIsFollowing(serverFollowingState);
        setSearchedUser((prev) =>
          prev
            ? {
                ...prev,
                isFollowing: serverFollowingState,
                isFollowedByMe: serverFollowingState,
              }
            : null
        );
      }
    } catch (err) {
      console.error("Could not update follow, undoing change:", err);
      // Rollback to previous state on failure
      setIsFollowing(prevFollowingState);
      setSearchedUser(prevSearchedUser);
      useAuthStore.setState((state) => ({
        user: state.user
          ? {
              ...state.user,
              following: prevFollowingList,
              followingCount: prevFollowingCount,
            }
          : null,
      }));

      if (err.response?.status !== 429) {
        showErrorToast(
          err.response?.data?.message || "Failed to update follow status"
        );
      }
    }
  };

  const handleLoadMorePosts = async () => {
    const targetUserId = getEntityId(displayUser);
    if (!targetUserId || postsLoadingMore || !postsHasMore) return;

    try {
      setPostsLoadingMore(true);
      const nextPage = postsPage + 1;
      const res = await axios.get(`/posts/get-user-post/${targetUserId}`, {
        params: { page: nextPage, size: 10 },
      });
      const postsPayload = res.data?.data || res.data;
      const incomingPosts = Array.isArray(postsPayload)
        ? postsPayload
        : postsPayload?.content || postsPayload?.posts || [];

      const isLast =
        typeof postsPayload?.isLastPage === "boolean"
          ? postsPayload.isLastPage
          : typeof postsPayload?.last === "boolean"
          ? postsPayload.last
          : incomingPosts.length < 10;

      const existingPosts = displayUser?.posts || [];
      const updatedPosts = mergeDeduplicated(existingPosts, incomingPosts);

      if (isOwnProfile) {
        useAuthStore.setState((state) => ({
          user: state.user ? { ...state.user, posts: updatedPosts } : null,
          userPosts: updatedPosts,
        }));
      } else {
        setSearchedUser((prev) => (prev ? { ...prev, posts: updatedPosts } : prev));
      }

      setPostsPage(nextPage);
      setPostsHasMore(!isLast);
    } catch (err) {
      console.error("Failed to load more posts:", err);
    } finally {
      setPostsLoadingMore(false);
    }
  };

  const handleUpdate = async (formDataFromModal) => {
    try {
      setLoading(true);
      const userId = getEntityId(loggedInUser);

      const localUpdatedData = {};
      for (let [key, value] of formDataFromModal.entries()) {
        if (!(value instanceof File) && !(value instanceof Blob)) {
          localUpdatedData[key] = value;
        }
      }

      const endpoint = userId ? `/users/update-profile/${userId}` : "/users/update-profile";
      const res = await axios.put(
        endpoint,
        formDataFromModal
      );

      const serverData = res.data?.user || res.data?.data || res.data || {};

      const newAvatarUrl =
        serverData.profileImageUrl ||
        serverData.profilePicture ||
        localUpdatedData.profileImageUrl ||
        loggedInUser?.profileImageUrl ||
        loggedInUser?.profilePicture;

      const updatedUserObj = {
        ...loggedInUser,
        ...localUpdatedData,
        ...serverData,
        profileImageUrl: newAvatarUrl,
        profilePicture: newAvatarUrl,
        updatedAt: Date.now(),
      };

      profileCache.clear();
      setSearchedUser((prev) => (prev ? { ...prev, ...updatedUserObj } : null));

      if (setUser) {
        setUser(updatedUserObj);
      }
      if (typeof checkAuth === "function") {
        checkAuth(true);
      }

      showProfileUpdatedToast("Profile details updated!");
      setShowEditModal(false);

      if (serverData.hotdropId && serverData.hotdropId.toLowerCase() !== (loggedInUser?.hotdropId || "").toLowerCase()) {
        navigate(`/user/userprofile/${serverData.hotdropId}`, { replace: true });
      }
    } catch (err) {
      if (err.response?.status !== 429) {
        const errorData = err.response?.data;
        const msg = errorData?.validationErrors?.hotdropId || errorData?.message || errorData?.error || "Update failed";
        showErrorToast(msg);
      }
    } finally {
      setLoading(false);
    }
  };

  if (isCheckingAuth || (!isOwnProfile && fetchingUser)) {
    return (
      <div className="flex flex-col justify-center items-center h-80 gap-3">
        <Loader2 className="animate-spin text-blue-600" size={32} />
        <span className="text-xs font-black uppercase tracking-wider text-slate-400">Loading Creator Profile...</span>
      </div>
    );
  }

  if (!isOwnProfile && fetchError) {
    return (
      <div className="flex flex-col items-center justify-center min-h-[40vh] p-4 text-center">
        <div className="bg-white rounded-2xl p-6 border border-slate-200 shadow-sm max-w-xs w-full space-y-3">
          <p className="text-slate-500 text-xs font-semibold">{fetchError}</p>
          <button
            onClick={() => navigate("/")}
            className="w-full py-2 bg-blue-600 text-white rounded-xl text-xs font-bold hover:bg-blue-700 transition cursor-pointer"
          >
            Go to Feed
          </button>
        </div>
      </div>
    );
  }

  if (isOwnProfile && !loggedInUser && !isLoggedIn) {
    return (
      <div className="flex flex-col items-center justify-center min-h-[40vh] p-4 text-center">
        <div className="bg-white rounded-2xl p-6 border border-slate-200 shadow-sm max-w-xs w-full space-y-3">
          <p className="text-slate-500 text-xs font-semibold">Please sign in to view profile</p>
          <Link
            to="/login"
            className="block w-full py-2 bg-blue-600 text-white rounded-xl text-xs font-bold hover:bg-blue-700 transition text-center"
          >
            Login
          </Link>
        </div>
      </div>
    );
  }

  const rawAvatar =
    displayUser?.profileImageUrl ||
    displayUser?.profilePicture ||
    displayUser?.avatar;

  const profileAvatar = rawAvatar || dp;

  const fullName = displayUser?.firstName
    ? `${displayUser.firstName} ${displayUser.lastName || ""}`.trim()
    : displayUser?.username || displayUser?.hotdropId || "HotDrop Creator";

  const rawDate =
    displayUser?.createdAt ||
    displayUser?.created_at ||
    displayUser?.registeredAt ||
    displayUser?.createdDate ||
    displayUser?.joinDate ||
    displayUser?.userResponseDto?.createdAt;

  const getFormattedJoinedDate = (dateVal) => {
    if (!dateVal) {
      return new Date().toLocaleDateString("en-US", { month: "short", year: "numeric" });
    }
    try {
      const d = new Date(dateVal);
      if (Number.isNaN(Number(d.getTime()))) {
        return new Date().toLocaleDateString("en-US", { month: "short", year: "numeric" });
      }
      return d.toLocaleDateString("en-US", { month: "short", year: "numeric" });
    } catch {
      return new Date().toLocaleDateString("en-US", { month: "short", year: "numeric" });
    }
  };

  const formattedJoinedDate = getFormattedJoinedDate(rawDate);

  const creatorPosts = displayUser?.posts || [];

  const stats = [
    {
      label: "projects",
      count: displayUser?.postCount ?? creatorPosts.length ?? 0,
      action: null,
      icon: Flame,
      color: "text-orange-500 bg-orange-50"
    },
    {
      label: "followers",
      count: displayUser?.followerCount ?? displayUser?.followers?.length ?? 0,
      action: () => setShowFollowers(true),
      icon: Users,
      color: "text-blue-600 bg-blue-50"
    },
    {
      label: "following",
      count: displayUser?.followingCount ?? displayUser?.following?.length ?? 0,
      action: () => setShowFollowing(true),
      icon: UserCheckIcon,
      color: "text-indigo-600 bg-indigo-50"
    },
  ];

  return (
    <div className="w-full min-h-screen bg-[#f8fafc] px-2 sm:px-4 py-3 sm:py-5 select-none font-sans space-y-6">

      <div className="max-w-4xl mx-auto w-full">
        <div className="bg-white rounded-3xl border border-slate-200/80 shadow-sm hover:shadow-md transition-all overflow-hidden relative">

          <div className="h-20 sm:h-32 bg-gradient-to-r from-slate-950 via-indigo-950 to-slate-900 relative p-3 sm:p-4 flex justify-between items-start overflow-hidden">
            <div className="absolute inset-0 bg-[radial-gradient(ellipse_at_top_right,_var(--tw-gradient-stops))] from-blue-600/30 via-indigo-500/10 to-transparent opacity-70" />
            <div className="absolute -right-16 -bottom-16 w-44 h-44 bg-orange-500/15 rounded-full blur-3xl pointer-events-none" />

            <Link to="/" className="relative z-10 flex items-center gap-1.5 select-none cursor-pointer transition active:scale-95 hover:opacity-85">
              <span className="w-2 h-2 rounded-full bg-orange-500 animate-pulse" />
              <span className="text-xs font-black uppercase tracking-tight text-white flex items-center gap-1">
                <span className="text-orange-400">HOT</span>
                <span className="text-blue-400">DROP</span>
              </span>
            </Link>

            <div className="relative z-10">
              <button
                onClick={() => setShowShareModal(true)}
                className="flex items-center gap-1 px-2.5 py-1 rounded-xl text-xs font-bold text-white bg-white/10 hover:bg-white/20 backdrop-blur-md border border-white/20 transition active:scale-95 cursor-pointer shadow-sm"
                title="Share Profile"
              >
                <Share2 size={13} />
                <span className="hidden sm:inline-block">Share</span>
              </button>
            </div>
          </div>

          <div className="px-4 sm:px-6 pb-4 sm:pb-5 relative">

            <div className="flex flex-col sm:flex-row items-center sm:items-end justify-between gap-3 -mt-14 sm:-mt-18 mb-3">

              <div 
                className="relative shrink-0 select-none group z-20"
              >
                <div className="absolute -inset-1 bg-gradient-to-tr from-orange-500 via-indigo-500 to-blue-600 rounded-full blur-md opacity-40 group-hover:opacity-80 transition duration-500 animate-pulse" />
                <div
                  onClick={() => {
                    setShowFullImage(true);
                  }}
                  className="relative w-28 h-28 sm:w-36 sm:h-36 rounded-full p-1 bg-white ring-4 ring-white shadow-xl overflow-hidden group-hover:scale-105 transition duration-300 cursor-pointer"
                  title="Click to view avatar in 1:1 ratio"
                >
                  <img
                    src={profileAvatar}
                    alt={fullName}
                    onError={(e) => {
                      e.target.onerror = null;
                      e.target.src = dp;
                    }}
                    className="w-full h-full object-cover rounded-full group-hover:scale-110 transition duration-500 pointer-events-none"
                  />
                </div>
                {isOwnProfile ? (
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      setShowEditModal(true);
                    }}
                    className="absolute bottom-1 right-1 bg-gradient-to-tr from-blue-600 to-indigo-600 hover:from-blue-700 hover:to-indigo-700 text-white p-2 sm:p-2.5 rounded-full shadow-lg border-2 border-white active:scale-95 transition cursor-pointer z-30"
                    title="Change profile picture"
                    aria-label="Change profile picture"
                  >
                    <Camera size={14} className="sm:w-4 sm:h-4" />
                  </button>
                ) : (
                  <div className="absolute bottom-1 right-1 bg-gradient-to-tr from-blue-600 to-indigo-600 text-white p-1 rounded-full shadow-lg border-2 border-white" title="Verified Creator">
                    <CheckCircle2 size={14} className="fill-white text-blue-600" />
                  </div>
                )}
              </div>

              <div className="hidden sm:flex items-center gap-2">
                {isOwnProfile ? (
                  <button
                    onClick={() => setShowEditModal(true)}
                    className="flex items-center gap-1.5 px-4 py-1.5 rounded-xl text-xs font-black uppercase tracking-wider text-white bg-gradient-to-r from-blue-600 via-indigo-600 to-blue-700 hover:from-blue-700 hover:to-indigo-700 shadow-sm shadow-blue-500/20 transition hover:scale-[1.02] active:scale-95 cursor-pointer"
                  >
                    <Edit size={13} />
                    <span>Edit Profile</span>
                  </button>
                ) : (
                  <button
                    onClick={handleFollowToggle}
                    className={`flex items-center gap-1.5 px-4 py-1.5 rounded-xl text-xs font-black uppercase tracking-wider transition shadow-sm active:scale-95 cursor-pointer ${
                      isFollowing
                        ? "bg-slate-100 text-slate-700 hover:bg-rose-50 hover:text-rose-600 border border-slate-200"
                        : "bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-700 hover:to-indigo-700 text-white shadow-blue-500/20 hover:scale-[1.02]"
                    }`}
                  >
                    {isFollowing ? (
                      <>
                        <UserMinus size={13} />
                        <span>Following</span>
                      </>
                    ) : isFollower ? (
                      <>
                        <UserPlus size={13} />
                        <span>Follow Back</span>
                      </>
                    ) : (
                      <>
                        <UserPlus size={13} />
                        <span>Follow Creator</span>
                      </>
                    )}
                  </button>
                )}

                <button
                  onClick={() => setShowEmailModal(true)}
                  className="flex items-center gap-1.5 px-4 py-1.5 rounded-xl text-xs font-extrabold uppercase tracking-wider text-blue-600 bg-blue-50 hover:bg-blue-600 hover:text-white border border-blue-200/80 transition hover:scale-[1.02] active:scale-95 cursor-pointer shadow-2xs"
                >
                  <Mail size={13} />
                  <span>Contact</span>
                </button>
              </div>

            </div>

            <div className="space-y-2 text-center sm:text-left">
              <div>
                <div className="flex flex-col sm:flex-row sm:items-center gap-1.5">
                  <h1 className="text-lg sm:text-xl font-black text-slate-900 tracking-tight">
                    {fullName}
                  </h1>
                </div>

                <div className="self-center sm:self-auto inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[13px] font-black lowercase tracking-wider">
                  <span className="text-blue-600 lowercase">@{displayUser?.hotdropId || "hotdrop"}</span>
                </div>
              </div>

              {displayUser?.bio && (
                <p className="text-xs text-slate-600 leading-relaxed font-bold max-w-xl whitespace-pre-line">
                  {displayUser.bio}
                </p>
              )}
            </div>

            <div className="pt-2.5 border-t border-slate-100 flex flex-col sm:flex-row items-center justify-between gap-2.5">

              <div className="hidden sm:grid grid-cols-3 gap-2 max-w-xs">
                {stats.map((stat, i) => (
                  <button
                    key={`${stat.label}-${i}`}
                    onClick={stat.action}
                    disabled={!stat.action}
                    className={`flex items-center justify-center gap-1.5 px-2.5 py-1 rounded-xl transition border ${
                      stat.action
                        ? "bg-slate-50 hover:bg-blue-50 border-slate-200/80 cursor-pointer active:scale-95"
                        : "bg-slate-50 border-slate-200/80 cursor-default"
                    }`}
                  >
                    <span className="text-xs font-black text-slate-900">{stat.count}</span>
                    <span className="text-[10px] font-extrabold text-slate-400 uppercase">{stat.label}</span>
                  </button>
                ))}
              </div>

              <div className="flex sm:hidden flex-col gap-2 w-full pt-1">

                <div className="flex items-center justify-center gap-1.5 w-full">
                  {stats.map((stat, i) => (
                    <button
                      key={`${stat.label}-${i}`}
                      onClick={stat.action}
                      disabled={!stat.action}
                      className={`flex-1 flex items-center justify-center gap-1 py-1.5 px-2 rounded-xl border transition ${
                        stat.action
                          ? "bg-slate-50 hover:bg-blue-50 border-slate-200/80 cursor-pointer active:scale-95"
                          : "bg-slate-50 border-slate-200/80 cursor-default"
                      }`}
                    >
                      <span className="text-xs font-black text-slate-900 leading-none">{stat.count}</span>
                      <span className="text-[10px] font-extrabold uppercase text-slate-400">{stat.label}</span>
                    </button>
                  ))}
                </div>

                <div className="flex items-center gap-2 w-full">
                  {isOwnProfile ? (
                    <button
                      onClick={() => setShowEditModal(true)}
                      className="flex-1 flex items-center justify-center gap-1 px-3 py-1.5 rounded-xl text-xs font-black uppercase tracking-wider text-white bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-700 hover:to-indigo-700 shadow-sm active:scale-95 transition cursor-pointer"
                    >
                      <Edit size={13} />
                      <span>Edit Profile</span>
                    </button>
                  ) : (
                    <button
                      onClick={handleFollowToggle}
                      className={`flex-1 flex items-center justify-center gap-1 px-3 py-1.5 rounded-xl text-xs font-black uppercase tracking-wider transition shadow-sm active:scale-95 cursor-pointer ${
                        isFollowing
                          ? "bg-slate-100 text-slate-700 hover:bg-rose-50 border border-slate-200"
                          : "bg-gradient-to-r from-blue-600 to-indigo-600 text-white"
                      }`}
                    >
                      {isFollowing ? (
                        <>
                          <UserMinus size={13} />
                          <span>Following</span>
                        </>
                      ) : isFollower ? (
                        <>
                          <UserPlus size={13} />
                          <span>Follow Back</span>
                        </>
                      ) : (
                        <>
                          <UserPlus size={13} />
                          <span>Follow</span>
                        </>
                      )}
                    </button>
                  )}

                  <button
                    onClick={() => setShowEmailModal(true)}
                    className="flex-1 flex items-center justify-center gap-1 px-3 py-1.5 rounded-xl text-xs font-extrabold uppercase tracking-wider text-blue-600 bg-blue-50 border border-blue-200/80 hover:bg-blue-100 transition active:scale-95 cursor-pointer"
                  >
                    <Mail size={13} />
                    <span>Contact</span>
                  </button>
                </div>

              </div>

              <div className="flex items-center justify-center sm:justify-end gap-2 text-xs font-bold text-slate-600 shrink-0 w-full sm:w-auto pt-1 sm:pt-0">
                <span className="flex items-center gap-1 bg-slate-50 px-2.5 py-1 rounded-xl border border-slate-200/80">
                  📍 India
                </span>
                <span className="flex items-center gap-1 bg-slate-50 px-2.5 py-1 rounded-xl border border-slate-200/80">
                  <Calendar size={13} className="text-blue-600" /> Joined {formattedJoinedDate}
                </span>
              </div>

            </div>

          </div>
        </div>
      </div>

      <div className="max-w-7xl mx-auto w-full space-y-4">
        <UserPost
          postsOverride={displayUser?.posts}
          hideOptions={!isOwnProfile}
          ownerOverride={displayUser}
          hasMore={postsHasMore}
          loadingMore={postsLoadingMore}
          onLoadMore={handleLoadMorePosts}
        />
      </div>

      {showFullImage && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4">
          <button
            type="button"
            aria-label="Close image preview"
            className="fixed inset-0 bg-slate-950/90 backdrop-blur-md animate-in fade-in duration-200 cursor-pointer border-0 p-0"
            onClick={() => setShowFullImage(false)}
            onKeyDown={(e) => {
              if (e.key === "Enter" || e.key === " " || e.key === "Escape") {
                setShowFullImage(false);
              }
            }}
          />
          <button
            type="button"
            onClick={() => setShowFullImage(false)}
            className="absolute top-6 right-6 text-white/70 hover:text-white p-2 rounded-full hover:bg-white/10 transition cursor-pointer z-10"
          >
            <X size={24} />
          </button>
          <div className="relative z-10 w-full max-w-[340px] sm:max-w-[420px] aspect-square rounded-3xl overflow-hidden shadow-2xl ring-4 ring-white/20 bg-slate-900 flex items-center justify-center animate-in zoom-in-95 duration-200">
            <img
              src={profileAvatar}
              onError={(e) => {
                e.target.onerror = null;
                e.target.src = dp;
              }}
              className="w-full h-full object-cover"
              alt="Profile Preview"
            />
          </div>
        </div>
      )}

      {isOwnProfile && (
        <EditProfileModal
          key={showEditModal ? "open" : "closed"}
          isOpen={showEditModal}
          onClose={() => setShowEditModal(false)}
          user={displayUser}
          handleUpdate={handleUpdate}
          loading={loading}
        />
      )}

      <FollowersModal
        isOpen={showFollowers}
        onClose={() => setShowFollowers(false)}
        userId={getEntityId(displayUser)}
        followersList={displayUser?.followers}
        onFollowStatusChange={(targetUserId, isNowFollowing) => {
          useAuthStore.setState((prev) => {
            if (!prev.user) return prev;
            const currentList = Array.isArray(prev.user.following) ? prev.user.following : [];
            let updatedList;
            if (isNowFollowing) {
              updatedList = currentList.some((f) => getEntityId(f) === String(targetUserId))
                ? currentList
                : [...currentList, targetUserId];
            } else {
              updatedList = currentList.filter((f) => getEntityId(f) !== String(targetUserId));
            }
            const prevCount = prev.user.followingCount ?? currentList.length;
            const nextCount = isNowFollowing ? prevCount + 1 : Math.max(0, prevCount - 1);
            return {
              user: {
                ...prev.user,
                following: updatedList,
                followingCount: nextCount,
              },
            };
          });

          const pageUserId = getEntityId(displayUser);
          if (targetUserId && pageUserId && String(targetUserId) === String(pageUserId)) {
            setIsFollowing(isNowFollowing);
            setSearchedUser((prev) => {
              if (!prev) return prev;
              const prevFollowersCount = prev.followerCount ?? (Array.isArray(prev.followers) ? prev.followers.length : 0);
              const nextFollowersCount = isNowFollowing ? prevFollowersCount + 1 : Math.max(0, prevFollowersCount - 1);
              return {
                ...prev,
                isFollowing: isNowFollowing,
                isFollowedByMe: isNowFollowing,
                followerCount: nextFollowersCount,
              };
            });
          }
        }}
      />

      <FollowingModal
        isOpen={showFollowing}
        onClose={() => setShowFollowing(false)}
        userId={getEntityId(displayUser)}
        followingList={displayUser?.following}
        onFollowStatusChange={(targetUserId, isNowFollowing) => {
          useAuthStore.setState((prev) => {
            if (!prev.user) return prev;
            const currentList = Array.isArray(prev.user.following) ? prev.user.following : [];
            let updatedList;
            if (isNowFollowing) {
              updatedList = currentList.some((f) => getEntityId(f) === String(targetUserId))
                ? currentList
                : [...currentList, targetUserId];
            } else {
              updatedList = currentList.filter((f) => getEntityId(f) !== String(targetUserId));
            }
            const prevCount = prev.user.followingCount ?? currentList.length;
            const nextCount = isNowFollowing ? prevCount + 1 : Math.max(0, prevCount - 1);
            return {
              user: {
                ...prev.user,
                following: updatedList,
                followingCount: nextCount,
              },
            };
          });

          setSearchedUser((prev) => {
            if (!prev) return prev;
            const pageUserId = getEntityId(prev);
            const myUserId = getEntityId(loggedInUser);

            if (pageUserId && String(pageUserId) === String(targetUserId)) {
              const prevFollowersCount = prev.followerCount ?? (Array.isArray(prev.followers) ? prev.followers.length : 0);
              const nextFollowersCount = isNowFollowing ? prevFollowersCount + 1 : Math.max(0, prevFollowersCount - 1);
              return {
                ...prev,
                isFollowing: isNowFollowing,
                isFollowedByMe: isNowFollowing,
                followerCount: nextFollowersCount,
              };
            }

            if (myUserId && String(pageUserId) === String(myUserId)) {
              const currentList = Array.isArray(prev.following) ? prev.following : [];
              let updatedList;
              if (isNowFollowing) {
                updatedList = currentList.some((f) => getEntityId(f) === String(targetUserId))
                  ? currentList
                  : [...currentList, targetUserId];
              } else {
                updatedList = currentList.filter((f) => getEntityId(f) !== String(targetUserId));
              }
              const prevCount = prev.followingCount ?? currentList.length;
              const nextCount = isNowFollowing ? prevCount + 1 : Math.max(0, prevCount - 1);
              return {
                ...prev,
                following: updatedList,
                followingCount: nextCount,
              };
            }

            return prev;
          });
        }}
      />

      <EmailModal
        isOpen={showEmailModal}
        onClose={() => setShowEmailModal(false)}
        user={displayUser}
        email={displayUser?.email}
      />

      <ShareProfileModal
        isOpen={showShareModal}
        onClose={() => setShowShareModal(false)}
        user={displayUser}
      />
    </div>
  );
}

function UserCheckIcon({ size = 14, className = "" }) {
  return (
    <svg role="img" aria-label="Following" className={className} width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
      <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
      <circle cx="9" cy="7" r="4" />
      <polyline points="16 11 18 13 22 9" />
    </svg>
  );
}

export default EditUserProfile;
