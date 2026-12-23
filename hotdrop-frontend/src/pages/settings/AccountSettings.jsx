import { useState, useEffect, useCallback, useRef, useMemo } from "react";
import { useNavigate, useLocation, Link } from "react-router-dom";
import { motion, AnimatePresence } from "framer-motion";
import {
  ArrowLeft,
  KeyRound,
  Lock,
  Unlock,
  CheckCircle2,
  AlertCircle,
  Loader2,
  LogOut,
  Mail,
  Eye,
  EyeOff,
  ShieldCheck,
  RefreshCw,
  ExternalLink,
  ShieldAlert,
  Fingerprint,
  Check,
  X,
  Sparkles,
} from "lucide-react";
import API from "../../api/Api";
import { useAuthStore } from "../../store/useAuthStore";
import {
  showSuccessToast,
  showErrorToast,
  showSuccessToastForLogout,
} from "../../toast/Toast";
import { GoogleIcon, GithubIcon } from "../../components/auth/SocialAuthButtons";
import dp from "../../assets/dp.jpg";

const BACKEND_URL = import.meta.env.VITE_BACKEND_URL || "http://localhost:8080";

const calculatePasswordStrength = (pass) => {
  if (!pass) return { score: 0, label: "", color: "bg-slate-200" };
  if (pass.length < 6)
    return { score: 1, label: "Too Short", color: "bg-rose-500", text: "text-rose-600" };

  let score = 1;
  if (pass.length >= 8) score++;
  if (/[0-9]/.test(pass)) score++;
  if (/[^A-Za-z0-9]/.test(pass)) score++;

  if (score <= 2)
    return { score: 2, label: "Moderate", color: "bg-amber-500", text: "text-amber-600" };
  if (score === 3)
    return { score: 3, label: "Good", color: "bg-blue-500", text: "text-blue-600" };
  return { score: 4, label: "Strong", color: "bg-emerald-500", text: "text-emerald-600" };
};

let cachedAccountSummary = null;

const AccountSettings = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { user, isLoggedIn, isCheckingAuth, logout } = useAuthStore();

  const [loading, setLoading] = useState(() => !cachedAccountSummary);
  const [refreshing, setRefreshing] = useState(false);
  const [summary, setSummary] = useState(() => cachedAccountSummary);
  const [fetchError, setFetchError] = useState(null);

  // Set Password Form
  const [setPasswordForm, setSetPasswordForm] = useState({
    newPassword: "",
    confirmPassword: "",
  });
  const [showSetNewPass, setShowSetNewPass] = useState(false);
  const [showSetConfirmPass, setShowSetConfirmPass] = useState(false);
  const [isSubmittingSetPass, setIsSubmittingSetPass] = useState(false);
  const [setPasswordError, setSetPasswordError] = useState("");

  // Change Password Form
  const [changePasswordForm, setChangePasswordForm] = useState({
    currentPassword: "",
    newPassword: "",
    confirmPassword: "",
  });
  const [showCurrentPass, setShowCurrentPass] = useState(false);
  const [showChangeNewPass, setShowChangeNewPass] = useState(false);
  const [showChangeConfirmPass, setShowChangeConfirmPass] = useState(false);
  const [isSubmittingChangePass, setIsSubmittingChangePass] = useState(false);
  const [changePasswordError, setChangePasswordError] = useState("");

  // Provider unlinking state & confirmation modal
  const [unlinkingProvider, setUnlinkingProvider] = useState(null);
  const [unlinkModalProvider, setUnlinkModalProvider] = useState(null); // 'GOOGLE' | 'GITHUB' | null
  const [unlinkPassword, setUnlinkPassword] = useState("");
  const [showUnlinkPassword, setShowUnlinkPassword] = useState(false);
  const [unlinkError, setUnlinkError] = useState("");
  const [isLoggingOut, setIsLoggingOut] = useState(false);

  const authMethodsRef = useRef(null);

  // Fetch linked accounts summary
  const fetchSummary = useCallback(
    async (isRefresh = false) => {
      try {
        if (isRefresh) {
          setRefreshing(true);
        } else if (!cachedAccountSummary) {
          setLoading(true);
        }
        setFetchError(null);

        const res = await API.get("/users/oauth2/accounts");
        const data = res.data?.data || res.data;
        cachedAccountSummary = data;
        setSummary(data);
      } catch (err) {
        console.error("Failed to load account settings:", err);
        if (err.response?.status === 401) {
          navigate("/login", { replace: true });
          return;
        }
        const msg =
          err.response?.data?.message ||
          err.response?.data?.error ||
          "Failed to load account settings.";
        setFetchError(msg);
        showErrorToast(msg);
      } finally {
        setLoading(false);
        setRefreshing(false);
      }
    },
    [navigate]
  );

  useEffect(() => {
    const clearCachedSummary = () => {
      cachedAccountSummary = null;
      setSummary(null);
    };
    window.addEventListener("hotdrop:session-expired", clearCachedSummary);
    window.addEventListener("hotdrop:banned", clearCachedSummary);
    return () => {
      window.removeEventListener("hotdrop:session-expired", clearCachedSummary);
      window.removeEventListener("hotdrop:banned", clearCachedSummary);
    };
  }, []);

  useEffect(() => {
    if (!isCheckingAuth) {
      if (!isLoggedIn) {
        cachedAccountSummary = null;
        navigate("/login", { replace: true });
        return;
      }
      // eslint-disable-next-line react-hooks/set-state-in-effect
      fetchSummary();
    }
  }, [isLoggedIn, isCheckingAuth, fetchSummary, navigate]);

  // Handle URL hash anchor e.g. #auth-methods
  useEffect(() => {
    if (location.hash === "#auth-methods" && authMethodsRef.current) {
      setTimeout(() => {
        authMethodsRef.current?.scrollIntoView({
          behavior: "smooth",
          block: "start",
        });
      }, 250);
    }
  }, [location.hash, loading]);

  // Set password strength and match checks
  const setPassStrength = useMemo(
    () => calculatePasswordStrength(setPasswordForm.newPassword),
    [setPasswordForm.newPassword]
  );
  const setPassMatches = useMemo(
    () =>
      Boolean(
        setPasswordForm.newPassword &&
          setPasswordForm.confirmPassword &&
          setPasswordForm.newPassword === setPasswordForm.confirmPassword
      ),
    [setPasswordForm.newPassword, setPasswordForm.confirmPassword]
  );

  // Change password strength and match checks
  const changePassStrength = useMemo(
    () => calculatePasswordStrength(changePasswordForm.newPassword),
    [changePasswordForm.newPassword]
  );
  const changePassMatches = useMemo(
    () =>
      Boolean(
        changePasswordForm.newPassword &&
          changePasswordForm.confirmPassword &&
          changePasswordForm.newPassword === changePasswordForm.confirmPassword
      ),
    [changePasswordForm.newPassword, changePasswordForm.confirmPassword]
  );

  // Handle Set Password Submit
  const handleSetPassword = async (e) => {
    e.preventDefault();
    setSetPasswordError("");

    const { newPassword, confirmPassword } = setPasswordForm;

    if (!newPassword || newPassword.length < 6) {
      const err = "Password must be at least 6 characters long.";
      setSetPasswordError(err);
      showErrorToast(err);
      return;
    }

    if (newPassword !== confirmPassword) {
      const err = "New password and confirm password do not match.";
      setSetPasswordError(err);
      showErrorToast(err);
      return;
    }

    try {
      setIsSubmittingSetPass(true);
      await API.post("/auth/set-password", {
        newPassword,
        confirmPassword,
      });

      showSuccessToast("Password configured successfully!");
      setSetPasswordForm({ newPassword: "", confirmPassword: "" });
      setSummary((prev) => (prev ? { ...prev, hasPassword: true } : prev));
      await fetchSummary(true);
    } catch (err) {
      console.error("Set password failed:", err);
      const msg =
        err.response?.data?.message ||
        err.response?.data?.error ||
        "Failed to set password.";
      setSetPasswordError(msg);
      showErrorToast(msg);
    } finally {
      setIsSubmittingSetPass(false);
    }
  };

  // Handle Change Password Submit
  const handleChangePassword = async (e) => {
    e.preventDefault();
    setChangePasswordError("");

    const { currentPassword, newPassword, confirmPassword } = changePasswordForm;

    if (!currentPassword) {
      const err = "Please enter your current password.";
      setChangePasswordError(err);
      showErrorToast(err);
      return;
    }

    if (!newPassword || newPassword.length < 6) {
      const err = "New password must be at least 6 characters long.";
      setChangePasswordError(err);
      showErrorToast(err);
      return;
    }

    if (newPassword !== confirmPassword) {
      const err = "New password and confirm password do not match.";
      setChangePasswordError(err);
      showErrorToast(err);
      return;
    }

    try {
      setIsSubmittingChangePass(true);
      await API.post("/auth/change-password", {
        currentPassword,
        newPassword,
        confirmPassword,
      });

      showSuccessToast("Password changed successfully!");
      setChangePasswordForm({
        currentPassword: "",
        newPassword: "",
        confirmPassword: "",
      });
    } catch (err) {
      console.error("Change password failed:", err);
      const msg =
        err.response?.data?.message ||
        err.response?.data?.error ||
        "Failed to change password. Please check your current password.";
      setChangePasswordError(msg);
      showErrorToast(msg);
    } finally {
      setIsSubmittingChangePass(false);
    }
  };

  // Connect Social Provider
  const handleConnectProvider = (provider) => {
    const providerName = provider?.toUpperCase() === "GOOGLE" ? "Google" : "GitHub";
    showErrorToast(`To connect ${providerName}, sign out and continue from the login page.`);
  };

  // Unlink / Disconnect Social Provider
  const handleUnlinkProvider = (provider) => {
    const isGoogle = provider.toUpperCase() === "GOOGLE";
    const providerName = isGoogle ? "Google" : "GitHub";

    const hasPassword = Boolean(summary?.hasPassword);
    const linkedCount = Array.isArray(summary?.linkedAccounts)
      ? summary.linkedAccounts.length
      : 0;

    // Frontend lockout safeguard
    if (!hasPassword && linkedCount <= 1) {
      const warnMsg = `You cannot disconnect your only login method. Please set a password before unlinking ${providerName}.`;
      showErrorToast(warnMsg);
      if (authMethodsRef.current) {
        authMethodsRef.current.scrollIntoView({ behavior: "smooth" });
      }
      return;
    }

    if (hasPassword) {
      // Require password confirmation via modal
      setUnlinkModalProvider(provider.toUpperCase());
      setUnlinkPassword("");
      setShowUnlinkPassword(false);
      setUnlinkError("");
    } else {
      // No password set, but user has multiple OAuth accounts
      const confirmed = window.confirm(
        `Are you sure you want to disconnect ${providerName}? You will no longer be able to log in with this ${providerName} account.`
      );
      if (!confirmed) return;
      executeUnlink(provider, null);
    }
  };

  const executeUnlink = async (provider, password) => {
    const isGoogle = provider?.toUpperCase() === "GOOGLE";
    const providerName = isGoogle ? "Google" : "GitHub";

    try {
      setUnlinkingProvider(provider?.toUpperCase());
      setUnlinkError("");

      const payload = password ? { data: { password } } : undefined;
      const res = await API.delete(
        `/users/oauth2/unlink/${provider.toLowerCase()}`,
        payload
      );
      const msg = res.data?.message || `Successfully disconnected ${providerName}`;
      showSuccessToast(msg);
      setUnlinkModalProvider(null);
      setUnlinkPassword("");
      await fetchSummary(true);
    } catch (err) {
      console.error(`Unlink ${provider} error:`, err);
      const msg =
        err.response?.data?.message ||
        err.response?.data?.error ||
        `Failed to disconnect ${providerName}. Please check your password.`;
      setUnlinkError(msg);
      showErrorToast(msg);
    } finally {
      setUnlinkingProvider(null);
    }
  };

  const handleConfirmUnlinkWithPassword = async (e) => {
    e.preventDefault();
    if (!unlinkPassword) {
      setUnlinkError("Please enter your password to confirm disconnection.");
      return;
    }
    await executeUnlink(unlinkModalProvider, unlinkPassword);
  };

  // Logout
  const handleLogout = async () => {
    if (isLoggingOut) return;
    setIsLoggingOut(true);
    try {
      await logout();
      showSuccessToastForLogout();
      navigate("/login", { replace: true });
    } catch (err) {
      console.error("Logout error:", err);
      navigate("/login", { replace: true });
    } finally {
      setTimeout(() => {
        setIsLoggingOut(false);
      }, 4000);
    }
  };

  const userAvatar = user?.profileImageUrl || user?.profilePicture || user?.avatar || dp;

  const linkedAccounts = summary?.linkedAccounts || [];
  const googleAccount = linkedAccounts.find((a) => a.provider === "GOOGLE");
  const githubAccount = linkedAccounts.find((a) => a.provider === "GITHUB");
  const hasAnySocialLinked = Boolean(googleAccount || githubAccount);
  const hasPassword = Boolean(summary?.hasPassword);
  const totalLoginMethods = (hasPassword ? 1 : 0) + linkedAccounts.length;
  const isSingleMethodOAuth = !hasPassword && linkedAccounts.length <= 1;

  if (loading || isCheckingAuth) {
    return (
      <div className="min-h-screen bg-[#F8FAFC] flex flex-col items-center justify-center p-4">
        <div className="flex flex-col items-center gap-4">
          <div className="relative">
            <div className="h-12 w-12 rounded-2xl bg-blue-600/10 flex items-center justify-center animate-pulse">
              <Loader2 className="h-6 w-6 text-blue-600 animate-spin" />
            </div>
          </div>
          <p className="text-xs sm:text-sm font-bold text-slate-600">
            Loading your security & account settings...
          </p>
        </div>
      </div>
    );
  }

  return (
    <div className="relative min-h-screen w-full max-w-full overflow-x-hidden bg-[#F8FAFC] font-sans selection:bg-blue-600/20 selection:text-blue-700 pt-4 pb-24 sm:py-10 px-3.5 sm:px-6 lg:px-8">
      {/* Background Ambience Glow clipped to prevent mobile viewport blowout */}
      <div className="pointer-events-none absolute inset-0 overflow-hidden -z-10">
        <div className="absolute top-0 left-1/4 h-96 w-96 rounded-full bg-blue-100/60 blur-[120px]" />
        <div className="absolute top-1/3 right-10 h-80 w-80 rounded-full bg-indigo-100/50 blur-[130px]" />
        <div className="absolute bottom-10 left-10 h-80 w-80 rounded-full bg-emerald-100/40 blur-[120px]" />
      </div>

      <div className="w-full max-w-4xl mx-auto space-y-4 sm:space-y-8">
        {/* Top Header Navigation */}
        <motion.div
          initial={{ opacity: 0, y: -10 }}
          animate={{ opacity: 1, y: 0 }}
          className="flex items-center gap-2.5 sm:gap-3 pb-3 sm:pb-4 border-b border-slate-200/90"
        >
          <button
            onClick={() => navigate(-1)}
            className="p-2 rounded-2xl border border-slate-200/80 bg-white/80 hover:bg-white text-slate-600 hover:text-slate-900 shadow-2xs transition-all active:scale-95 cursor-pointer shrink-0"
            aria-label="Back"
          >
            <ArrowLeft className="h-4 w-4" />
          </button>
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-1.5 sm:gap-2.5">
              <h1 className="text-lg sm:text-2xl font-black text-slate-900 tracking-tight">
                Account Settings
              </h1>
              <span className="inline-flex items-center gap-1 px-2 sm:px-2.5 py-0.5 rounded-full text-[9px] sm:text-[10px] font-black uppercase tracking-wider bg-blue-50 text-blue-700 border border-blue-200/90 shrink-0">
                <Fingerprint className="h-2.5 w-2.5 sm:h-3 sm:w-3" />
                Security Hub
              </span>
            </div>
            <p className="text-[11px] sm:text-xs text-slate-500 font-medium mt-0.5 line-clamp-1 sm:line-clamp-none">
              Manage your credentials, password setup, and connected OAuth providers
            </p>
          </div>
        </motion.div>

        {/* Global Error Banner */}
        <AnimatePresence>
          {fetchError && (
            <motion.div
              initial={{ opacity: 0, height: 0 }}
              animate={{ opacity: 1, height: "auto" }}
              exit={{ opacity: 0, height: 0 }}
              className="rounded-2xl border border-rose-200 bg-rose-50/90 p-3.5 sm:p-4 flex items-start gap-3 shadow-xs"
            >
              <AlertCircle className="h-5 w-5 text-rose-600 shrink-0 mt-0.5" />
              <div className="flex-1 min-w-0">
                <h4 className="text-xs sm:text-sm font-bold text-rose-900">
                  Unable to synchronize account details
                </h4>
                <p className="text-xs text-rose-700 mt-0.5">{fetchError}</p>
              </div>
              <button
                onClick={() => fetchSummary(true)}
                className="text-xs font-bold text-rose-800 underline hover:no-underline cursor-pointer shrink-0"
              >
                Retry
              </button>
            </motion.div>
          )}
        </AnimatePresence>

        {/* 1. Profile & Account Overview Hero Card */}
        <motion.div
          initial={{ opacity: 0, y: 15 }}
          animate={{ opacity: 1, y: 0 }}
          className="relative overflow-hidden rounded-2xl sm:rounded-3xl border border-slate-200/80 bg-white/90 backdrop-blur-xl p-4 sm:p-7 shadow-[0_8px_30px_rgba(0,0,0,0.03)]"
        >
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 sm:gap-6">
            <div className="flex items-start sm:items-center gap-3.5 sm:gap-5 min-w-0 flex-1">
              <div className="relative h-14 w-14 sm:h-20 sm:w-20 rounded-2xl overflow-hidden border-2 border-slate-100 shadow-md shrink-0 bg-slate-50">
                <img
                  src={userAvatar}
                  alt={summary?.hotdropId || "User"}
                  className="h-full w-full object-cover"
                  onError={(e) => {
                    e.target.onerror = null;
                    e.target.src = dp;
                  }}
                />
                <span className="absolute bottom-1 right-1 h-3 w-3 sm:h-3.5 sm:w-3.5 rounded-full bg-emerald-500 ring-2 ring-white" />
              </div>

              <div className="space-y-1 min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-1.5 sm:gap-2">
                  <h2 className="text-base sm:text-xl font-black text-slate-900 tracking-tight truncate">
                    @{summary?.hotdropId || user?.hotdropId || user?.username || "user"}
                  </h2>
                  <span className="px-1.5 sm:px-2 py-0.5 rounded-md text-[9px] sm:text-[10px] font-black uppercase tracking-wider bg-slate-100 text-slate-700 border border-slate-200 shrink-0">
                    {user?.role || "Developer"}
                  </span>
                </div>

                <div className="flex flex-wrap items-center gap-1.5 text-xs text-slate-600 min-w-0">
                  <div className="flex items-center gap-1.5 min-w-0 max-w-full">
                    <Mail className="h-3.5 w-3.5 text-slate-400 shrink-0" />
                    <span className="truncate font-medium text-xs">
                      {summary?.email || user?.email || "No email linked"}
                    </span>
                  </div>
                  <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-bold bg-emerald-50 text-emerald-700 border border-emerald-200 shrink-0">
                    <CheckCircle2 className="h-3 w-3 text-emerald-600" />
                    Verified
                  </span>
                </div>

                <div className="flex flex-wrap items-center gap-1 sm:gap-1.5 pt-0.5 text-[10px] sm:text-[11px]">
                  <span className="text-slate-400 font-medium">Methods:</span>
                  {hasPassword && (
                    <span className="inline-flex items-center gap-1 px-1.5 sm:px-2 py-0.5 rounded-md bg-emerald-50 text-emerald-700 border border-emerald-200 font-semibold text-[10px]">
                      <KeyRound className="h-2.5 w-2.5" /> Password
                    </span>
                  )}
                  {googleAccount && (
                    <span className="inline-flex items-center gap-1 px-1.5 sm:px-2 py-0.5 rounded-md bg-blue-50 text-blue-700 border border-blue-200 font-semibold text-[10px]">
                      <GoogleIcon /> Google
                    </span>
                  )}
                  {githubAccount && (
                    <span className="inline-flex items-center gap-1 px-1.5 sm:px-2 py-0.5 rounded-md bg-slate-900 text-white font-semibold text-[10px]">
                      <GithubIcon className="h-2.5 w-2.5 fill-current text-white" /> GitHub
                    </span>
                  )}
                </div>
              </div>
            </div>

            <div className="flex flex-col sm:flex-col items-stretch sm:items-end justify-between sm:justify-center border-t sm:border-t-0 pt-3 sm:pt-0 border-slate-100 gap-2 shrink-0">
              <Link
                to={`/user/userprofile/${summary?.hotdropId || user?.hotdropId || user?.username}`}
                className="w-full sm:w-auto inline-flex items-center justify-center gap-1.5 px-3.5 py-2 rounded-xl border border-blue-200 bg-blue-50/70 hover:bg-blue-100/70 text-xs font-bold text-blue-600 transition-all active:scale-95 text-center"
              >
                <span>View Public Profile</span>
                <ExternalLink className="h-3.5 w-3.5" />
              </Link>
              <span className="text-[11px] font-bold text-slate-500 text-center sm:text-right">
                {totalLoginMethods} login method{totalLoginMethods === 1 ? "" : "s"} active
              </span>
            </div>
          </div>
        </motion.div>

        {/* 2. Authentication Methods & Security (All Visible) */}
        <div ref={authMethodsRef} id="auth-methods" className="space-y-6 sm:space-y-8">
          {/* Lockout Warning Banner if user has only 1 OAuth method and no password */}
          {isSingleMethodOAuth && (
            <motion.div
              initial={{ opacity: 0, scale: 0.98 }}
              animate={{ opacity: 1, scale: 1 }}
              className="rounded-3xl border border-amber-300 bg-amber-50/90 p-5 sm:p-6 shadow-sm flex items-start gap-4"
            >
              <div className="p-2.5 rounded-2xl bg-amber-200/60 text-amber-900 shrink-0 mt-0.5">
                <ShieldAlert className="h-6 w-6 text-amber-700" />
              </div>
              <div className="space-y-1.5">
                <div className="flex items-center gap-2">
                  <h3 className="text-sm font-black text-amber-900">
                    Lockout Prevention Safeguard Active
                  </h3>
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-black bg-amber-200 text-amber-900 uppercase">
                    Important
                  </span>
                </div>
                <p className="text-xs text-amber-800 leading-relaxed font-medium">
                  Your account currently only has one login method connected (
                  <span className="font-bold underline">{googleAccount ? "Google" : "GitHub"}</span>)
                  and <span className="font-bold">no password</span>. To protect you from accidental lockout,
                  disconnecting this provider is blocked until you create a password below or connect another provider.
                </p>
              </div>
            </motion.div>
          )}

          {/* Card A: Password Security & Management */}
          <motion.div
            initial={{ opacity: 0, y: 15 }}
            animate={{ opacity: 1, y: 0 }}
            className="rounded-2xl sm:rounded-3xl border border-slate-200/80 bg-white/90 backdrop-blur-xl p-4 sm:p-7 shadow-[0_8px_30px_rgba(0,0,0,0.03)] space-y-5 sm:space-y-6"
          >
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 sm:pb-4 border-b border-slate-100">
              <div className="flex items-center gap-3">
                <div
                  className={`p-2 sm:p-2.5 rounded-xl sm:rounded-2xl ${
                    hasPassword ? "bg-emerald-100 text-emerald-700" : "bg-amber-100 text-amber-700"
                  }`}
                >
                  <KeyRound className="h-5 w-5" />
                </div>
                <div>
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="text-sm sm:text-base font-black text-slate-900">
                      {hasPassword ? "Password Authentication" : "Set Initial Password"}
                    </h3>
                    <span
                      className={`inline-flex items-center px-2 py-0.5 rounded-full text-[9px] sm:text-[10px] font-black uppercase tracking-wider ${
                        hasPassword
                          ? "bg-emerald-50 text-emerald-700 border border-emerald-200"
                          : "bg-amber-50 text-amber-700 border border-amber-200"
                      }`}
                    >
                      {hasPassword ? "Active & Configured" : "Action Required"}
                    </span>
                  </div>
                  <p className="text-xs text-slate-500 font-medium mt-0.5">
                    {hasPassword
                      ? "You can sign in with your email/username and password. Update your password anytime."
                      : "You signed up via OAuth social login. Create a password to enable traditional login."}
                  </p>
                </div>
              </div>
            </div>

            {/* Case 1: User does NOT have password -> Set Password Form Visible */}
            {!hasPassword && (
              <form onSubmit={handleSetPassword} className="space-y-4">
                <div className="rounded-2xl border border-blue-200/80 bg-blue-50/50 p-4 space-y-2">
                  <div className="flex items-center gap-2 text-xs font-black text-blue-900">
                    <Sparkles className="h-4 w-4 text-blue-600" />
                    <span>Create Your Local Account Password</span>
                  </div>
                  <p className="text-xs text-blue-800 leading-relaxed font-medium">
                    Setting a password allows you to sign in with your email and password, and unlocks the ability to safely disconnect your Google or GitHub account anytime.
                  </p>
                </div>

                {setPasswordError && (
                  <div className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700 font-bold flex items-center gap-2">
                    <AlertCircle className="h-4 w-4 shrink-0 text-rose-600" />
                    <span>{setPasswordError}</span>
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  {/* New Password */}
                  <div className="space-y-1.5">
                    <label className="text-xs font-bold text-slate-700 flex items-center justify-between">
                      <span>New Password</span>
                      {setPasswordForm.newPassword && (
                        <span className={`text-[10px] font-black ${setPassStrength.text}`}>
                          {setPassStrength.label}
                        </span>
                      )}
                    </label>
                    <div className="relative">
                      <input
                        type={showSetNewPass ? "text" : "password"}
                        value={setPasswordForm.newPassword}
                        onChange={(e) =>
                          setSetPasswordForm((prev) => ({
                            ...prev,
                            newPassword: e.target.value,
                          }))
                        }
                        placeholder="Minimum 6 characters"
                        disabled={isSubmittingSetPass}
                        className="w-full rounded-xl sm:rounded-2xl border border-slate-200 bg-white px-3.5 py-2.5 pr-10 text-sm sm:text-xs font-medium text-slate-900 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none focus:ring-4 focus:ring-blue-500/10 transition"
                        required
                        minLength={6}
                      />
                      <button
                        type="button"
                        onClick={() => setShowSetNewPass((prev) => !prev)}
                        className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 cursor-pointer"
                        aria-label="Toggle password visibility"
                      >
                        {showSetNewPass ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                      </button>
                    </div>

                    {/* Password Strength Bar */}
                    {setPasswordForm.newPassword && (
                      <div className="flex items-center gap-1 pt-1">
                        {[1, 2, 3, 4].map((step) => (
                          <div
                            key={step}
                            className={`h-1.5 flex-1 rounded-full transition-all duration-300 ${
                              step <= setPassStrength.score ? setPassStrength.color : "bg-slate-200"
                            }`}
                          />
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Confirm Password */}
                  <div className="space-y-1.5">
                    <label className="text-xs font-bold text-slate-700 flex items-center justify-between">
                      <span>Confirm New Password</span>
                      {setPasswordForm.confirmPassword && (
                        <span
                          className={`text-[10px] font-black flex items-center gap-0.5 ${
                            setPassMatches ? "text-emerald-600" : "text-rose-500"
                          }`}
                        >
                          {setPassMatches ? (
                            <>
                              <Check className="h-3 w-3" /> Matches
                            </>
                          ) : (
                            <>
                              <X className="h-3 w-3" /> Mismatch
                            </>
                          )}
                        </span>
                      )}
                    </label>
                    <div className="relative">
                      <input
                        type={showSetConfirmPass ? "text" : "password"}
                        value={setPasswordForm.confirmPassword}
                        onChange={(e) =>
                          setSetPasswordForm((prev) => ({
                            ...prev,
                            confirmPassword: e.target.value,
                          }))
                        }
                        placeholder="Re-enter password"
                        disabled={isSubmittingSetPass}
                        className={`w-full rounded-xl sm:rounded-2xl border px-3.5 py-2.5 pr-10 text-sm sm:text-xs font-medium text-slate-900 placeholder:text-slate-400 focus:outline-none transition ${
                          setPasswordForm.confirmPassword
                            ? setPassMatches
                              ? "border-emerald-300 focus:border-emerald-500 focus:ring-4 focus:ring-emerald-500/10"
                              : "border-rose-300 focus:border-rose-500 focus:ring-4 focus:ring-rose-500/10"
                            : "border-slate-200 focus:border-blue-500 focus:ring-4 focus:ring-blue-500/10"
                        }`}
                        required
                        minLength={6}
                      />
                      <button
                        type="button"
                        onClick={() => setShowSetConfirmPass((prev) => !prev)}
                        className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 cursor-pointer"
                        aria-label="Toggle confirm password visibility"
                      >
                        {showSetConfirmPass ? (
                          <EyeOff className="h-4 w-4" />
                        ) : (
                          <Eye className="h-4 w-4" />
                        )}
                      </button>
                    </div>
                  </div>
                </div>

                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-2">
                  <span className="text-[11px] text-slate-400 font-medium">
                    Must be at least 6 characters long
                  </span>
                  <button
                    type="submit"
                    disabled={isSubmittingSetPass || !setPasswordForm.newPassword || !setPassMatches}
                    className="w-full sm:w-auto flex items-center justify-center gap-2 rounded-xl sm:rounded-2xl bg-blue-600 hover:bg-blue-700 px-5 py-2.5 text-xs font-bold text-white shadow-md shadow-blue-600/20 disabled:opacity-50 transition-all active:scale-95 cursor-pointer"
                  >
                    {isSubmittingSetPass ? (
                      <>
                        <Loader2 className="h-4 w-4 animate-spin" />
                        <span>Saving Password...</span>
                      </>
                    ) : (
                      <>
                        <Lock className="h-4 w-4" />
                        <span>Set Password</span>
                      </>
                    )}
                  </button>
                </div>
              </form>
            )}

            {/* Case 2: User HAS a password -> Change Password Form Always Visible & Clean */}
            {hasPassword && (
              <form onSubmit={handleChangePassword} className="space-y-4">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-1">
                  <div className="flex items-center gap-2 text-xs font-black text-slate-800">
                    <Unlock className="h-4 w-4 text-emerald-600" />
                    <span>Change Existing Password</span>
                  </div>
                  <div className="flex items-center gap-3">
                    <span className="text-[11px] text-slate-400 font-medium hidden sm:inline">
                      Enter your current password to authorize updates
                    </span>
                    <Link
                      to="/auth/forgot-password"
                      className="text-[11px] font-bold text-blue-600 hover:text-blue-700 hover:underline"
                    >
                      Forgot Password?
                    </Link>
                  </div>
                </div>

                {changePasswordError && (
                  <div className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700 font-bold flex items-center gap-2">
                    <AlertCircle className="h-4 w-4 shrink-0 text-rose-600" />
                    <span>{changePasswordError}</span>
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                  {/* Current Password */}
                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between">
                      <label className="text-xs font-bold text-slate-700">
                        Current Password
                      </label>

                    </div>
                    <div className="relative">
                      <input
                        type={showCurrentPass ? "text" : "password"}
                        value={changePasswordForm.currentPassword}
                        onChange={(e) =>
                          setChangePasswordForm((prev) => ({
                            ...prev,
                            currentPassword: e.target.value,
                          }))
                        }
                        placeholder="Current password"
                        disabled={isSubmittingChangePass}
                        className="w-full rounded-xl sm:rounded-2xl border border-slate-200 bg-white px-3.5 py-2.5 pr-10 text-sm sm:text-xs font-medium text-slate-900 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none focus:ring-4 focus:ring-blue-500/10 transition"
                        required
                      />
                      <button
                        type="button"
                        onClick={() => setShowCurrentPass((prev) => !prev)}
                        className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 cursor-pointer"
                        aria-label="Toggle current password visibility"
                      >
                        {showCurrentPass ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                      </button>
                    </div>
                  </div>

                  {/* New Password */}
                  <div className="space-y-1.5">
                    <label className="text-xs font-bold text-slate-700 flex items-center justify-between">
                      <span>New Password</span>
                      {changePasswordForm.newPassword && (
                        <span className={`text-[10px] font-black ${changePassStrength.text}`}>
                          {changePassStrength.label}
                        </span>
                      )}
                    </label>
                    <div className="relative">
                      <input
                        type={showChangeNewPass ? "text" : "password"}
                        value={changePasswordForm.newPassword}
                        onChange={(e) =>
                          setChangePasswordForm((prev) => ({
                            ...prev,
                            newPassword: e.target.value,
                          }))
                        }
                        placeholder="Minimum 6 characters"
                        disabled={isSubmittingChangePass}
                        className="w-full rounded-xl sm:rounded-2xl border border-slate-200 bg-white px-3.5 py-2.5 pr-10 text-sm sm:text-xs font-medium text-slate-900 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none focus:ring-4 focus:ring-blue-500/10 transition"
                        required
                        minLength={6}
                      />
                      <button
                        type="button"
                        onClick={() => setShowChangeNewPass((prev) => !prev)}
                        className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 cursor-pointer"
                        aria-label="Toggle new password visibility"
                      >
                        {showChangeNewPass ? (
                          <EyeOff className="h-4 w-4" />
                        ) : (
                          <Eye className="h-4 w-4" />
                        )}
                      </button>
                    </div>

                    {/* Password Strength Bar */}
                    {changePasswordForm.newPassword && (
                      <div className="flex items-center gap-1 pt-1">
                        {[1, 2, 3, 4].map((step) => (
                          <div
                            key={step}
                            className={`h-1.5 flex-1 rounded-full transition-all duration-300 ${
                              step <= changePassStrength.score
                                ? changePassStrength.color
                                : "bg-slate-200"
                            }`}
                          />
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Confirm New Password */}
                  <div className="space-y-1.5">
                    <label className="text-xs font-bold text-slate-700 flex items-center justify-between">
                      <span>Confirm New</span>
                      {changePasswordForm.confirmPassword && (
                        <span
                          className={`text-[10px] font-black flex items-center gap-0.5 ${
                            changePassMatches ? "text-emerald-600" : "text-rose-500"
                          }`}
                        >
                          {changePassMatches ? (
                            <>
                              <Check className="h-3 w-3" /> Matches
                            </>
                          ) : (
                            <>
                              <X className="h-3 w-3" /> Mismatch
                            </>
                          )}
                        </span>
                      )}
                    </label>
                    <div className="relative">
                      <input
                        type={showChangeConfirmPass ? "text" : "password"}
                        value={changePasswordForm.confirmPassword}
                        onChange={(e) =>
                          setChangePasswordForm((prev) => ({
                            ...prev,
                            confirmPassword: e.target.value,
                          }))
                        }
                        placeholder="Re-enter new password"
                        disabled={isSubmittingChangePass}
                        className={`w-full rounded-xl sm:rounded-2xl border px-3.5 py-2.5 pr-10 text-sm sm:text-xs font-medium text-slate-900 placeholder:text-slate-400 focus:outline-none transition ${
                          changePasswordForm.confirmPassword
                            ? changePassMatches
                              ? "border-emerald-300 focus:border-emerald-500 focus:ring-4 focus:ring-emerald-500/10"
                              : "border-rose-300 focus:border-rose-500 focus:ring-4 focus:ring-rose-500/10"
                            : "border-slate-200 focus:border-blue-500 focus:ring-4 focus:ring-blue-500/10"
                        }`}
                        required
                        minLength={6}
                      />
                      <button
                        type="button"
                        onClick={() => setShowChangeConfirmPass((prev) => !prev)}
                        className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 cursor-pointer"
                        aria-label="Toggle confirm new password visibility"
                      >
                        {showChangeConfirmPass ? (
                          <EyeOff className="h-4 w-4" />
                        ) : (
                          <Eye className="h-4 w-4" />
                        )}
                      </button>
                    </div>
                  </div>
                </div>

                <div className="flex flex-col sm:flex-row sm:items-center justify-end gap-3 pt-2">
                  <button
                    type="submit"
                    disabled={
                      isSubmittingChangePass ||
                      !changePasswordForm.currentPassword?.trim() ||
                      !changePasswordForm.newPassword?.trim() ||
                      !changePasswordForm.confirmPassword?.trim() ||
                      changePasswordForm.newPassword.length < 6 ||
                      !changePassMatches
                    }
                    className="w-full sm:w-auto flex items-center justify-center gap-2 rounded-xl sm:rounded-2xl bg-slate-900 hover:bg-slate-800 px-5 py-2.5 text-xs font-bold text-white shadow-md shadow-slate-900/10 disabled:opacity-50 disabled:cursor-not-allowed transition-all active:scale-95 cursor-pointer"
                  >
                    {isSubmittingChangePass ? (
                      <>
                        <Loader2 className="h-4 w-4 animate-spin" />
                        <span>Updating Password...</span>
                      </>
                    ) : (
                      <>
                        <CheckCircle2 className="h-4 w-4 text-emerald-400" />
                        <span>Update Password</span>
                      </>
                    )}
                  </button>
                </div>
              </form>
            )}
          </motion.div>

          {/* Card B: Connected OAuth Social Accounts & Account Linking Guide */}
          <motion.div
            initial={{ opacity: 0, y: 15 }}
            animate={{ opacity: 1, y: 0 }}
            className="rounded-2xl sm:rounded-3xl border border-slate-200/80 bg-white/90 backdrop-blur-xl p-4 sm:p-7 shadow-[0_8px_30px_rgba(0,0,0,0.03)] space-y-5 sm:space-y-6"
          >
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 sm:pb-4 border-b border-slate-100">
              <div className="flex items-center gap-3">
                <div className="p-2 sm:p-2.5 rounded-xl sm:rounded-2xl bg-indigo-100 text-indigo-700">
                  <ShieldCheck className="h-5 w-5" />
                </div>
                <div>
                  <h3 className="text-sm sm:text-base font-black text-slate-900">
                    Connected Social Accounts
                  </h3>
                  <p className="text-xs text-slate-500 font-medium mt-0.5">
                    Manage your linked social accounts or connect Google and GitHub
                  </p>
                </div>
              </div>
            </div>

            {hasAnySocialLinked ? (
              <div className="space-y-4">
                <div
                  className={`w-full grid grid-cols-1 ${
                    googleAccount && githubAccount ? "md:grid-cols-2" : "w-full"
                  } gap-4 sm:gap-5`}
                >
                {/* Google Card - Only visible when linked */}
                {googleAccount && (
                  <div className="rounded-2xl sm:rounded-3xl border border-slate-200/90 bg-white p-4 sm:p-5 space-y-3 sm:space-y-4 shadow-sm hover:shadow-md hover:border-slate-300 transition-all">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-3">
                        <div className="flex h-10 w-10 sm:h-11 sm:w-11 items-center justify-center rounded-xl sm:rounded-2xl bg-slate-50 border border-slate-200/80 shadow-2xs shrink-0">
                          <GoogleIcon />
                        </div>
                        <div>
                          <h4 className="text-sm font-black text-slate-900">Google</h4>
                          <p className="text-[11px] text-slate-400 font-medium">
                            Google SSO Login
                          </p>
                        </div>
                      </div>
                      <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-black uppercase tracking-wider bg-emerald-50 text-emerald-700 border border-emerald-200 shrink-0">
                        Connected
                      </span>
                    </div>

                    <div className="space-y-2.5 sm:space-y-3 pt-2 border-t border-slate-100">
                      <div className="space-y-1.5 text-xs">
                        <div className="flex items-center justify-between text-slate-600">
                          <span className="text-[11px] font-semibold text-slate-400">
                            Email
                          </span>
                          <span className="font-bold text-slate-900 truncate max-w-[160px] sm:max-w-[200px]">
                            {googleAccount.providerEmail || "Linked Account"}
                          </span>
                        </div>
                        {googleAccount.displayName && (
                          <div className="flex items-center justify-between text-slate-600">
                            <span className="text-[11px] font-semibold text-slate-400">
                              Name
                            </span>
                            <span className="font-medium text-slate-700 truncate max-w-[160px] sm:max-w-[200px]">
                              {googleAccount.displayName}
                            </span>
                          </div>
                        )}
                        {googleAccount.linkedAt && (
                          <div className="flex items-center justify-between text-slate-500 text-[11px]">
                            <span className="text-slate-400 font-medium">Linked on</span>
                            <span className="font-semibold text-slate-600">
                              {new Date(googleAccount.linkedAt).toLocaleDateString()}
                            </span>
                          </div>
                        )}
                      </div>

                      <div className="pt-2">
                        <button
                          type="button"
                          onClick={() => handleUnlinkProvider("GOOGLE")}
                          disabled={unlinkingProvider === "GOOGLE"}
                          className={`w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl sm:rounded-2xl text-xs font-bold transition-all active:scale-95 cursor-pointer ${
                            isSingleMethodOAuth
                              ? "bg-slate-100 text-slate-400 border border-slate-200 cursor-not-allowed"
                              : "bg-rose-50 text-rose-600 hover:bg-rose-100 border border-rose-200"
                          }`}
                          title={
                            isSingleMethodOAuth
                              ? "You must set a password before disconnecting your only login method."
                              : "Disconnect Google"
                          }
                        >
                          {unlinkingProvider === "GOOGLE" ? (
                            <>
                              <Loader2 className="h-3.5 w-3.5 animate-spin" />
                              <span>Disconnecting...</span>
                            </>
                          ) : (
                            <span>Disconnect Google</span>
                          )}
                        </button>
                      </div>
                    </div>
                  </div>
                )}

                {/* GitHub Card - Only visible when linked */}
                {githubAccount && (
                  <div className="rounded-2xl sm:rounded-3xl border border-slate-200/90 bg-white p-4 sm:p-5 space-y-3 sm:space-y-4 shadow-sm hover:shadow-md hover:border-slate-300 transition-all">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-3">
                        <div className="flex h-10 w-10 sm:h-11 sm:w-11 items-center justify-center rounded-xl sm:rounded-2xl bg-slate-900 border border-slate-900 shadow-2xs text-white shrink-0">
                          <GithubIcon className="h-5 w-5 fill-current text-white" />
                        </div>
                        <div>
                          <h4 className="text-sm font-black text-slate-900">GitHub</h4>
                          <p className="text-[11px] text-slate-400 font-medium">
                            Developer Git OAuth
                          </p>
                        </div>
                      </div>
                      <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-black uppercase tracking-wider bg-emerald-50 text-emerald-700 border border-emerald-200 shrink-0">
                        Connected
                      </span>
                    </div>

                    <div className="space-y-2.5 sm:space-y-3 pt-2 border-t border-slate-100">
                      <div className="space-y-1.5 text-xs">
                        <div className="flex items-center justify-between text-slate-600">
                          <span className="text-[11px] font-semibold text-slate-400">
                            Account
                          </span>
                          <span className="font-bold text-slate-900 truncate max-w-[160px] sm:max-w-[200px]">
                            {githubAccount.providerEmail ||
                              githubAccount.displayName ||
                              "Linked GitHub"}
                          </span>
                        </div>
                        {githubAccount.displayName && (
                          <div className="flex items-center justify-between text-slate-600">
                            <span className="text-[11px] font-semibold text-slate-400">
                              Name
                            </span>
                            <span className="font-medium text-slate-700 truncate max-w-[160px] sm:max-w-[200px]">
                              {githubAccount.displayName}
                            </span>
                          </div>
                        )}
                        {githubAccount.linkedAt && (
                          <div className="flex items-center justify-between text-slate-500 text-[11px]">
                            <span className="text-slate-400 font-medium">Linked on</span>
                            <span className="font-semibold text-slate-600">
                              {new Date(githubAccount.linkedAt).toLocaleDateString()}
                            </span>
                          </div>
                        )}
                      </div>

                      <div className="pt-2">
                        <button
                          type="button"
                          onClick={() => handleUnlinkProvider("GITHUB")}
                          disabled={unlinkingProvider === "GITHUB"}
                          className={`w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl sm:rounded-2xl text-xs font-bold transition-all active:scale-95 cursor-pointer ${
                            isSingleMethodOAuth
                              ? "bg-slate-100 text-slate-400 border border-slate-200 cursor-not-allowed"
                              : "bg-rose-50 text-rose-600 hover:bg-rose-100 border border-rose-200"
                          }`}
                          title={
                            isSingleMethodOAuth
                              ? "You must set a password before disconnecting your only login method."
                              : "Disconnect GitHub"
                          }
                        >
                          {unlinkingProvider === "GITHUB" ? (
                            <>
                              <Loader2 className="h-3.5 w-3.5 animate-spin" />
                              <span>Disconnecting...</span>
                            </>
                          ) : (
                            <span>Disconnect GitHub</span>
                          )}
                        </button>
                      </div>
                    </div>
                  </div>
                )}
              </div>

              {/* If one provider is not connected, show instructions to link it */}
              {(!googleAccount || !githubAccount) && (
                <div className="rounded-xl sm:rounded-2xl border border-indigo-100 bg-indigo-50/70 p-3.5 sm:p-4 flex items-start gap-3">
                  <Sparkles className="h-4 w-4 text-indigo-600 shrink-0 mt-0.5" />
                  <div className="space-y-1 text-xs">
                    <p className="font-bold text-indigo-950">
                      Want to connect {!googleAccount ? "Google" : "GitHub"}?
                    </p>
                    <p className="text-indigo-900 leading-relaxed font-medium">
                      Sign out and continue with <strong>{!googleAccount ? "Google" : "GitHub"}</strong> from the login page using your account&apos;s registered email. Enter your HotDrop password when prompted to link it automatically.
                    </p>
                  </div>
                </div>
              )}
            </div>
          ) : (
            /* When neither Google nor GitHub is linked */
            <div className="rounded-2xl sm:rounded-3xl border border-indigo-100 bg-gradient-to-br from-indigo-50/80 via-white to-sky-50/50 p-4 sm:p-6 space-y-4">
              <div className="flex items-start gap-3 sm:gap-3.5">
                <div className="p-2 sm:p-2.5 rounded-xl sm:rounded-2xl bg-indigo-600 text-white shadow-md shadow-indigo-600/20 shrink-0 mt-0.5">
                  <Sparkles className="h-4 w-4 sm:h-5 sm:w-5" />
                </div>
                <div className="space-y-1">
                  <h4 className="text-xs sm:text-sm font-black text-slate-900">
                    Link Google or GitHub to Your Account
                  </h4>
                  <p className="text-xs text-slate-600 leading-relaxed font-normal">
                    If your Google or GitHub account is not connected, follow these steps to link it:
                  </p>
                </div>
              </div>

              <div className="rounded-xl sm:rounded-2xl bg-white border border-slate-200/80 p-3.5 sm:p-4 space-y-2.5 shadow-2xs">
                <div className="flex items-start gap-2.5 text-xs text-slate-700 font-medium">
                  <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-indigo-100 text-[11px] font-bold text-indigo-700">
                    1
                  </span>
                  <span>
                    <strong>Sign Out</strong> of your current account.
                  </span>
                </div>
                <div className="flex items-start gap-2.5 text-xs text-slate-700 font-medium">
                  <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-indigo-100 text-[11px] font-bold text-indigo-700">
                    2
                  </span>
                  <span>
                    On the login page, select <strong className="text-slate-900">&quot;Continue with Google&quot;</strong> or <strong className="text-slate-900">&quot;Continue with GitHub&quot;</strong> (using the same email address registered with your HotDrop account).
                  </span>
                </div>
                <div className="flex items-start gap-2.5 text-xs text-slate-700 font-medium">
                  <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-indigo-100 text-[11px] font-bold text-indigo-700">
                    3
                  </span>
                  <span>
                    When prompted, enter your HotDrop account password — your account will be linked automatically!
                  </span>
                </div>
              </div>

              <div className="pt-1">
                <p className="text-[11px] text-slate-400 font-medium">
                  Note: For maximum security, account linking requires password verification from the login page.
                </p>
              </div>
            </div>
          )}
        </motion.div>

          {/* Card C: Session Management & Sign Out */}
          <motion.div
            initial={{ opacity: 0, y: 15 }}
            animate={{ opacity: 1, y: 0 }}
            className="rounded-2xl sm:rounded-3xl border border-slate-200/80 bg-white/90 backdrop-blur-xl p-4 sm:p-7 shadow-[0_8px_30px_rgba(0,0,0,0.03)] space-y-3 sm:space-y-4"
          >
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="space-y-1">
                <h3 className="text-sm sm:text-base font-black text-slate-900">
                  Current Session & Sign Out
                </h3>
                <p className="text-xs text-slate-500 font-medium">
                  Securely terminate your current device session. Your refresh token cookie will be invalidated immediately.
                </p>
              </div>

              <button
                type="button"
                disabled={isLoggingOut}
                onClick={handleLogout}
                className={`w-full sm:w-auto flex items-center justify-center gap-2 px-5 py-2.5 rounded-xl sm:rounded-2xl text-white text-xs font-bold transition-all shrink-0 ${
                  isLoggingOut
                    ? "bg-rose-400 cursor-not-allowed opacity-75 shadow-none"
                    : "bg-rose-600 hover:bg-rose-700 shadow-md shadow-rose-600/20 active:scale-95 cursor-pointer"
                }`}
              >
                {isLoggingOut ? (
                  <>
                    <Loader2 className="h-4 w-4 animate-spin" />
                    <span>Signing Out...</span>
                  </>
                ) : (
                  <>
                    <LogOut className="h-4 w-4" />
                    <span>Sign Out This Device</span>
                  </>
                )}
              </button>
            </div>
          </motion.div>
        </div>
      </div>

      {/* Unlink Provider Password Confirmation Modal */}
      <AnimatePresence>
        {unlinkModalProvider && (
          <div className="fixed inset-0 z-[100] flex items-center justify-center p-3 sm:p-4">
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => unlinkingProvider !== unlinkModalProvider && setUnlinkModalProvider(null)}
              className="fixed inset-0 bg-slate-950/60 backdrop-blur-sm cursor-pointer"
            />

            <motion.div
              initial={{ opacity: 0, scale: 0.95, y: 10 }}
              animate={{ opacity: 1, scale: 1, y: 0 }}
              exit={{ opacity: 0, scale: 0.95, y: 10 }}
              transition={{ duration: 0.2 }}
              className="relative z-10 w-full max-w-md rounded-2xl sm:rounded-3xl border border-slate-200/90 bg-white p-4 sm:p-6 shadow-2xl space-y-4 sm:space-y-5"
            >
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-3">
                  <div className="flex h-10 w-10 sm:h-11 sm:w-11 items-center justify-center rounded-xl sm:rounded-2xl bg-rose-50 border border-rose-100 text-rose-600 shrink-0">
                    <ShieldAlert className="h-5 w-5 sm:h-6 sm:w-6" />
                  </div>
                  <div>
                    <h3 className="text-sm sm:text-base font-black text-slate-900">
                      Disconnect {unlinkModalProvider === "GOOGLE" ? "Google" : "GitHub"}
                    </h3>
                    <p className="text-xs text-slate-500 font-medium mt-0.5">
                      Confirm your password to disconnect this account
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  disabled={unlinkingProvider === unlinkModalProvider}
                  onClick={() => setUnlinkModalProvider(null)}
                  className="p-1.5 rounded-full text-slate-400 hover:text-slate-600 hover:bg-slate-100 transition cursor-pointer"
                  aria-label="Close modal"
                >
                  <X className="h-4 w-4 sm:h-5 sm:w-5" />
                </button>
              </div>

              <p className="text-xs text-slate-600 font-normal leading-relaxed">
                You are about to disconnect your {unlinkModalProvider === "GOOGLE" ? "Google" : "GitHub"} account. You will no longer be able to log in with this provider. For your security, please verify your account password.
              </p>

              {unlinkError && (
                <div className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700 font-bold flex items-center gap-2">
                  <AlertCircle className="h-4 w-4 shrink-0 text-rose-600" />
                  <span>{unlinkError}</span>
                </div>
              )}

              <form onSubmit={handleConfirmUnlinkWithPassword} className="space-y-4">
                <div className="space-y-1.5">
                  <div className="flex items-center justify-between">
                    <label className="text-xs font-bold text-slate-700">
                      Account Password
                    </label>
                    <Link
                      to="/auth/forgot-password"
                      className="text-[11px] font-bold text-blue-600 hover:text-blue-700 hover:underline"
                    >
                      Forgot Password?
                    </Link>
                  </div>
                  <div className="relative">
                    <input
                      type={showUnlinkPassword ? "text" : "password"}
                      value={unlinkPassword}
                      onChange={(e) => setUnlinkPassword(e.target.value)}
                      placeholder="Enter your current password"
                      disabled={unlinkingProvider === unlinkModalProvider}
                      autoFocus
                      required
                      className="w-full rounded-xl sm:rounded-2xl border border-slate-200 bg-white px-3.5 py-2.5 pr-10 text-sm sm:text-xs font-medium text-slate-900 placeholder:text-slate-400 focus:border-rose-500 focus:outline-none focus:ring-4 focus:ring-rose-500/10 transition"
                    />
                    <button
                      type="button"
                      onClick={() => setShowUnlinkPassword((prev) => !prev)}
                      className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 cursor-pointer"
                      aria-label="Toggle password visibility"
                    >
                      {showUnlinkPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                    </button>
                  </div>
                </div>

                <div className="flex flex-col-reverse sm:flex-row sm:items-center justify-end gap-2 sm:gap-3 pt-2">
                  <button
                    type="button"
                    disabled={unlinkingProvider === unlinkModalProvider}
                    onClick={() => setUnlinkModalProvider(null)}
                    className="w-full sm:w-auto px-4 py-2.5 rounded-xl sm:rounded-2xl border border-slate-200 hover:bg-slate-50 text-slate-700 text-xs font-bold transition active:scale-95 cursor-pointer text-center"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    disabled={unlinkingProvider === unlinkModalProvider || !unlinkPassword.trim()}
                    className="w-full sm:w-auto flex items-center justify-center gap-2 px-5 py-2.5 rounded-xl sm:rounded-2xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-bold shadow-md shadow-rose-600/20 disabled:opacity-50 transition active:scale-95 cursor-pointer"
                  >
                    {unlinkingProvider === unlinkModalProvider ? (
                      <>
                        <Loader2 className="h-4 w-4 animate-spin" />
                        <span>Disconnecting...</span>
                      </>
                    ) : (
                      <span>Confirm Disconnect</span>
                    )}
                  </button>
                </div>
              </form>
            </motion.div>
          </div>
        )}
      </AnimatePresence>
    </div>
  );
};

export default AccountSettings;
