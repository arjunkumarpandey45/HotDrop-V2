import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link, Navigate } from "react-router-dom";
import {
  ArrowDown,
  ArrowLeft,
  ArrowUp,
  ArrowUpDown,
  Ban,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  ChevronsLeft,
  ChevronsRight,
  Clock,
  ExternalLink,
  Eye,
  Filter,
  Loader2,
  MapPin,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldAlert,
  ShieldCheck,
  UserCheck,
  Users,
  X,
  XCircle,
} from "lucide-react";
import API from "../../api/Api";
import dp from "../../assets/dp.jpg";
import { isAdminUser, useAuthStore } from "../../store/useAuthStore";
import {
  ACCOUNT_STATUS_OPTIONS,
  AUTH_PROVIDER_OPTIONS,
  DEFAULT_PAGE_SIZE,
  DEFAULT_SORT_KEY,
  MAX_LOCATION_LENGTH,
  MAX_SEARCH_LENGTH,
  PAGE_SIZE_OPTIONS,
  ROLE_OPTIONS,
  SEARCH_DEBOUNCE_MS,
  SORT_GROUPS,
  VERIFICATION_OPTIONS,
  buildAdminUsersParams,
  createDefaultFilters,
  formatDateTime,
  formatLastLogin,
  getActiveFilterChips,
  getFullName,
  getPaginationMeta,
  getSafeCount,
  getSafeHttpUrl,
  normalizePageResponse,
  resolveSortOption,
  toggleSortDirection,
  validateDateRanges,
} from "../../utils/adminUsers";

const isAbortError = (err) =>
  err?.code === "ERR_CANCELED" || err?.name === "CanceledError" || err?.name === "AbortError";

const STAT_CARDS_CONFIG = [
  {
    key: "totalUsers",
    label: "Total Users",
    icon: Users,
    badgeClass: "bg-blue-50 text-blue-600 border-blue-100",
  },
  {
    key: "activeUsers",
    label: "Active Users",
    icon: UserCheck,
    badgeClass: "bg-emerald-50 text-emerald-600 border-emerald-100",
  },
  {
    key: "bannedUsers",
    label: "Banned Users",
    icon: Ban,
    badgeClass: "bg-rose-50 text-rose-600 border-rose-100",
  },
  {
    key: "adminUsers",
    label: "Admin Users",
    icon: ShieldCheck,
    badgeClass: "bg-violet-50 text-violet-600 border-violet-100",
  },
  {
    key: "emailVerifiedUsers",
    label: "Email Verified",
    icon: CheckCircle2,
    badgeClass: "bg-sky-50 text-sky-600 border-sky-100",
  },
];

const AdminUsers = () => {
  const user = useAuthStore((state) => state.user);
  const isLoggedIn = useAuthStore((state) => state.isLoggedIn);
  const isCheckingAuth = useAuthStore((state) => state.isCheckingAuth);
  const isAdmin = isAdminUser(user);

  const [page, setPage] = useState(0);
  const [pageSize, setPageSize] = useState(DEFAULT_PAGE_SIZE);
  const [sortKey, setSortKey] = useState(DEFAULT_SORT_KEY);

  const [searchInput, setSearchInput] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");

  const [filters, setFilters] = useState(() => createDefaultFilters());
  const [locationInput, setLocationInput] = useState("");
  const [showFilters, setShowFilters] = useState(true);

  const [usersData, setUsersData] = useState(() => normalizePageResponse(null, 0, DEFAULT_PAGE_SIZE));
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState(null);
  const [forbidden, setForbidden] = useState(false);

  const [stats, setStats] = useState(null);
  const [statsLoading, setStatsLoading] = useState(true);
  const [statsError, setStatsError] = useState(false);

  const [selectedUser, setSelectedUser] = useState(null);
  const [refreshNonce, setRefreshNonce] = useState(0);

  const usersAbortRef = useRef(null);
  const statsAbortRef = useRef(null);

  // Debounce main search query to avoid calling API on every keystroke.
  useEffect(() => {
    const timer = setTimeout(() => {
      const next = searchInput.trim();
      setDebouncedSearch((prev) => {
        if (prev === next) return prev;
        setPage(0);
        return next;
      });
    }, SEARCH_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [searchInput]);

  // Debounce location filter input.
  useEffect(() => {
    const timer = setTimeout(() => {
      const next = locationInput.trim();
      setFilters((prev) => {
        if (prev.location === next) return prev;
        setPage(0);
        return { ...prev, location: next };
      });
    }, SEARCH_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [locationInput]);

  const dateRangeError = useMemo(() => validateDateRanges(filters), [filters]);
  const selectedSort = useMemo(() => resolveSortOption(sortKey), [sortKey]);
  const activeChips = useMemo(
    () => getActiveFilterChips(debouncedSearch, filters),
    [debouncedSearch, filters]
  );

  // Fetch aggregate stats (independent of table search/filters/pagination).
  useEffect(() => {
    if (isCheckingAuth || !isLoggedIn || !isAdmin) return undefined;

    if (statsAbortRef.current) {
      statsAbortRef.current.abort();
    }
    const controller = new AbortController();
    statsAbortRef.current = controller;

    API.get("/admin/users/stats", { signal: controller.signal })
      .then((res) => {
        if (controller.signal.aborted) return;
        const payload = res.data?.data || res.data;
        setStats(payload || null);
        setStatsError(false);
      })
      .catch((err) => {
        if (controller.signal.aborted || isAbortError(err)) return;
        if (err.response?.status === 403) {
          setForbidden(true);
          return;
        }
        setStatsError(true);
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setStatsLoading(false);
        }
      });

    return () => controller.abort();
  }, [isCheckingAuth, isLoggedIn, isAdmin, refreshNonce]);

  useEffect(() => {
    if (isCheckingAuth || !isLoggedIn || !isAdmin) return undefined;

    if (usersAbortRef.current) {
      usersAbortRef.current.abort();
    }

    if (dateRangeError) {
      return undefined;
    }

    const controller = new AbortController();
    usersAbortRef.current = controller;

    const params = buildAdminUsersParams({
      page,
      size: pageSize,
      sortKey,
      search: debouncedSearch,
      filters,
    });

    API.get("/admin/get-all-users", {
      params,
      signal: controller.signal,
    })
      .then((res) => {
        if (controller.signal.aborted) return;
        const payload = res.data?.data || res.data;
        setUsersData(normalizePageResponse(payload, page, pageSize));
        setError(null);
        setForbidden(false);
      })
      .catch((err) => {
        if (controller.signal.aborted || isAbortError(err)) return;
        if (err.response?.status === 403) {
          setForbidden(true);
          return;
        }
        setError(
          err.response?.data?.message ||
            err.response?.data?.error ||
            "Failed to load users. Please try again."
        );
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
          setRefreshing(false);
        }
      });

    return () => controller.abort();
  }, [isCheckingAuth, isLoggedIn, isAdmin, page, pageSize, sortKey, debouncedSearch, filters, dateRangeError, refreshNonce]);

  const handleRefresh = useCallback(() => {
    setRefreshing(true);
    setStatsLoading(true);
    setStatsError(false);
    setError(null);
    setForbidden(false);
    setRefreshNonce((n) => n + 1);
  }, []);

  const handleRetry = useCallback(() => {
    setLoading(true);
    setStatsLoading(true);
    setStatsError(false);
    setError(null);
    setForbidden(false);
    setRefreshNonce((n) => n + 1);
  }, []);

  const handleFilterChange = useCallback((field, value) => {
    setLoading(true);
    setError(null);
    setPage(0);
    setFilters((prev) => {
      if (field === "neverLoggedIn") {
        return value
          ? { ...prev, neverLoggedIn: true, lastLoginFrom: "", lastLoginTo: "" }
          : { ...prev, neverLoggedIn: false };
      }
      return { ...prev, [field]: value };
    });
  }, []);

  const handleSortChange = useCallback((nextSortKey) => {
    setLoading(true);
    setError(null);
    setPage(0);
    setSortKey(nextSortKey);
  }, []);

  const handleToggleSortDirection = useCallback(() => {
    setLoading(true);
    setError(null);
    setPage(0);
    setSortKey((prev) => toggleSortDirection(prev));
  }, []);

  const handlePageSizeChange = useCallback((nextSize) => {
    setLoading(true);
    setError(null);
    setPage(0);
    setPageSize(Number(nextSize));
  }, []);

  const handlePageChange = useCallback((nextPage) => {
    setLoading(true);
    setError(null);
    setPage(nextPage);
  }, []);

  const handleResetFilters = useCallback(() => {
    setLoading(true);
    setError(null);
    setSearchInput("");
    setDebouncedSearch("");
    setLocationInput("");
    setFilters(createDefaultFilters());
    setPage(0);
  }, []);

  const handleRemoveChip = useCallback((chipKey) => {
    setLoading(true);
    setError(null);
    setPage(0);
    if (chipKey === "search") {
      setSearchInput("");
      setDebouncedSearch("");
      return;
    }
    if (chipKey === "location") {
      setLocationInput("");
      setFilters((prev) => ({ ...prev, location: "" }));
      return;
    }
    if (chipKey === "neverLoggedIn") {
      setFilters((prev) => ({ ...prev, neverLoggedIn: false }));
      return;
    }
    setFilters((prev) => ({ ...prev, [chipKey]: "" }));
  }, []);

  if (isCheckingAuth) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#F8FAFC]">
        <Loader2 className="h-8 w-8 animate-spin text-blue-600" />
      </div>
    );
  }

  if (!isLoggedIn) {
    return <Navigate to="/login" replace />;
  }

  if (!isAdmin || forbidden) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#F8FAFC] px-4 py-12">
        <div className="w-full max-w-md rounded-3xl border border-slate-200/80 bg-white p-8 text-center shadow-sm">
          <div className="mx-auto mb-4 flex h-14 w-14 items-center justify-center rounded-2xl border border-rose-100 bg-rose-50 text-rose-600">
            <ShieldAlert className="h-7 w-7" />
          </div>
          <h1 className="text-xl font-black text-slate-900">Access Denied</h1>
          <p className="mt-2 text-sm text-slate-500">
            This page is restricted to HotDrop administrators only.
          </p>
          <Link
            to="/"
            className="mt-6 inline-flex items-center gap-2 rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-bold text-white transition hover:bg-slate-800"
          >
            <ArrowLeft className="h-4 w-4" />
            Back to Global Feed
          </Link>
        </div>
      </div>
    );
  }

  const users = usersData.content;
  const effectiveError = dateRangeError || error;
  const effectiveLoading = dateRangeError ? false : loading;
  const pagination = getPaginationMeta(usersData, effectiveLoading);
  const hasActiveFilters = activeChips.length > 0 || searchInput.trim().length > 0 || locationInput.trim().length > 0;

  return (
    <div className="min-h-screen bg-[#F8FAFC] px-4 py-6 sm:px-6 lg:px-8">
      <div className="mx-auto max-w-7xl space-y-5">
        <div className="flex flex-col gap-4 rounded-3xl border border-slate-200/80 bg-white p-5 shadow-sm sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-start gap-3">
            <Link
              to="/"
              className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-slate-200 bg-slate-50 text-slate-600 transition hover:bg-slate-100 hover:text-slate-900"
              aria-label="Back to Global Feed"
            >
              <ArrowLeft className="h-4 w-4" />
            </Link>
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="text-xl font-black tracking-tight text-slate-900 sm:text-2xl">
                  All Users
                </h1>
                <span className="inline-flex items-center gap-1 rounded-full border border-violet-200 bg-violet-50 px-2.5 py-0.5 text-[10px] font-black uppercase tracking-wider text-violet-700">
                  <ShieldCheck className="h-3 w-3" />
                  Admin Only
                </span>
              </div>
              <p className="mt-1 text-xs font-medium text-slate-500">
                Showing {pagination.startItem}–{pagination.endItem} of {usersData.totalElements} matching users
                {" · "}Sorted by <span className="font-bold text-slate-700">{selectedSort.label}</span>
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={handleRefresh}
            disabled={loading || refreshing}
            className="inline-flex items-center justify-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-xs font-bold text-slate-700 shadow-2xs transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60 cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${refreshing ? "animate-spin" : ""}`} />
            Refresh
          </button>
        </div>

        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5">
          {STAT_CARDS_CONFIG.map(({ key, label, icon: Icon, badgeClass }) => {
            const value = stats && typeof stats[key] === "number" ? stats[key] : null;
            return (
              <div
                key={key}
                className="rounded-2xl border border-slate-200/80 bg-white p-4 shadow-sm"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                    {label}
                  </span>
                  <span
                    className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-xl border ${badgeClass}`}
                  >
                    <Icon className="h-4 w-4" />
                  </span>
                </div>
                {statsLoading ? (
                  <div className="mt-3 h-7 w-16 animate-pulse rounded-lg bg-slate-200" />
                ) : statsError || value === null ? (
                  <p className="mt-2 text-xl font-black text-slate-400">—</p>
                ) : (
                  <p className="mt-2 text-2xl font-black tracking-tight text-slate-900">
                    {value.toLocaleString()}
                  </p>
                )}
              </div>
            );
          })}
        </div>

        <div className="rounded-3xl border border-slate-200/80 bg-white p-4 shadow-sm sm:p-5 space-y-4">
          <div className="flex flex-col gap-3 lg:flex-row lg:items-center">
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
              <input
                type="text"
                value={searchInput}
                maxLength={MAX_SEARCH_LENGTH}
                onChange={(e) => setSearchInput(e.target.value)}
                placeholder="Search by name, HotDrop ID, email, or location..."
                aria-label="Search users"
                className="w-full rounded-xl border border-slate-200 bg-slate-50 py-2.5 pl-10 pr-9 text-xs font-medium text-slate-800 placeholder:text-slate-400 focus:border-blue-400 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100"
              />
              {searchInput && (
                <button
                  type="button"
                  onClick={() => {
                    setSearchInput("");
                    setDebouncedSearch("");
                    setPage(0);
                  }}
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-full p-1 text-slate-400 hover:bg-slate-200 hover:text-slate-700 cursor-pointer"
                  aria-label="Clear search"
                >
                  <X className="h-3.5 w-3.5" />
                </button>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <div className="relative flex items-center">
                <ArrowUpDown className="pointer-events-none absolute left-3 h-3.5 w-3.5 text-slate-400" />
                <select
                  value={sortKey}
                  onChange={(e) => handleSortChange(e.target.value)}
                  aria-label="Sort users"
                  className="rounded-xl border border-slate-200 bg-slate-50 py-2.5 pl-8 pr-8 text-xs font-bold text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100 cursor-pointer"
                >
                  {SORT_GROUPS.map((group) => (
                    <optgroup key={group.label} label={group.label}>
                      {group.options.map((option) => (
                        <option key={option.key} value={option.key}>
                          {option.label}
                        </option>
                      ))}
                    </optgroup>
                  ))}
                </select>
              </div>

              <button
                type="button"
                onClick={handleToggleSortDirection}
                title={`Current order: ${selectedSort.sortDir}. Click to reverse.`}
                aria-label={`Toggle sort direction (${selectedSort.sortDir})`}
                className="inline-flex items-center gap-1 rounded-xl border border-slate-200 bg-white px-3 py-2.5 text-xs font-bold text-slate-700 transition hover:bg-slate-50 cursor-pointer"
              >
                {selectedSort.sortDir === "ASC" ? (
                  <ArrowUp className="h-3.5 w-3.5 text-blue-600" />
                ) : (
                  <ArrowDown className="h-3.5 w-3.5 text-blue-600" />
                )}
                {selectedSort.sortDir}
              </button>

              <button
                type="button"
                onClick={() => setShowFilters((v) => !v)}
                className={`inline-flex items-center gap-1.5 rounded-xl border px-3 py-2.5 text-xs font-bold transition cursor-pointer ${
                  showFilters || activeChips.length > 0
                    ? "border-blue-200 bg-blue-50 text-blue-700"
                    : "border-slate-200 bg-white text-slate-700 hover:bg-slate-50"
                }`}
              >
                <Filter className="h-3.5 w-3.5" />
                Filters
                {activeChips.length > 0 && (
                  <span className="rounded-full bg-blue-600 px-1.5 py-0.5 text-[10px] font-black leading-none text-white">
                    {activeChips.length}
                  </span>
                )}
              </button>

              {hasActiveFilters && (
                <button
                  type="button"
                  onClick={handleResetFilters}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3 py-2.5 text-xs font-bold text-slate-600 transition hover:border-rose-200 hover:bg-rose-50 hover:text-rose-600 cursor-pointer"
                >
                  <RotateCcw className="h-3.5 w-3.5" />
                  Reset
                </button>
              )}
            </div>
          </div>

          {showFilters && (
            <div className="grid grid-cols-1 gap-3 border-t border-slate-100 pt-4 sm:grid-cols-2 lg:grid-cols-4">
              <div>
                <label className="mb-1 block text-[10px] font-black uppercase tracking-wider text-slate-500">
                  Role
                </label>
                <select
                  value={filters.role}
                  onChange={(e) => handleFilterChange("role", e.target.value)}
                  className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none"
                >
                  {ROLE_OPTIONS.map((opt) => (
                    <option key={opt.value || "all"} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label
                  htmlFor="admin-ban-status-filter"
                  className="mb-1 block text-[10px] font-black uppercase tracking-wider text-slate-500"
                >
                  Ban Status
                </label>
                <select
                  id="admin-ban-status-filter"
                  value={filters.banned}
                  onChange={(e) => handleFilterChange("banned", e.target.value)}
                  className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none"
                >
                  {ACCOUNT_STATUS_OPTIONS.map((opt) => (
                    <option key={opt.value || "all"} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="mb-1 block text-[10px] font-black uppercase tracking-wider text-slate-500">
                  Email Verification
                </label>
                <select
                  value={filters.emailVerified}
                  onChange={(e) => handleFilterChange("emailVerified", e.target.value)}
                  className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none"
                >
                  {VERIFICATION_OPTIONS.map((opt) => (
                    <option key={opt.value || "all"} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="mb-1 block text-[10px] font-black uppercase tracking-wider text-slate-500">
                  Auth Provider
                </label>
                <select
                  value={filters.authProvider}
                  onChange={(e) => handleFilterChange("authProvider", e.target.value)}
                  className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none"
                >
                  {AUTH_PROVIDER_OPTIONS.map((opt) => (
                    <option key={opt.value || "all"} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="mb-1 block text-[10px] font-black uppercase tracking-wider text-slate-500">
                  Location
                </label>
                <input
                  type="text"
                  value={locationInput}
                  maxLength={MAX_LOCATION_LENGTH}
                  onChange={(e) => setLocationInput(e.target.value)}
                  placeholder="e.g. India, Mumbai..."
                  className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-700 placeholder:text-slate-400 focus:border-blue-400 focus:bg-white focus:outline-none"
                />
              </div>

              <div>
                <label className="mb-1 block text-[10px] font-black uppercase tracking-wider text-slate-500">
                  Registered Date Range
                </label>
                <div className="grid grid-cols-2 gap-1.5">
                  <input
                    type="date"
                    value={filters.registeredFrom}
                    onChange={(e) => handleFilterChange("registeredFrom", e.target.value)}
                    aria-label="Registered from"
                    className="w-full rounded-xl border border-slate-200 bg-slate-50 px-2 py-2 text-[11px] font-medium text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none"
                  />
                  <input
                    type="date"
                    value={filters.registeredTo}
                    onChange={(e) => handleFilterChange("registeredTo", e.target.value)}
                    aria-label="Registered to"
                    className="w-full rounded-xl border border-slate-200 bg-slate-50 px-2 py-2 text-[11px] font-medium text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none"
                  />
                </div>
              </div>

              <div>
                <label className="mb-1 block text-[10px] font-black uppercase tracking-wider text-slate-500">
                  Last Login Date Range
                </label>
                <div className="grid grid-cols-2 gap-1.5">
                  <input
                    type="date"
                    value={filters.lastLoginFrom}
                    disabled={filters.neverLoggedIn}
                    onChange={(e) => handleFilterChange("lastLoginFrom", e.target.value)}
                    aria-label="Last login from"
                    className="w-full rounded-xl border border-slate-200 bg-slate-50 px-2 py-2 text-[11px] font-medium text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none disabled:cursor-not-allowed disabled:opacity-50"
                  />
                  <input
                    type="date"
                    value={filters.lastLoginTo}
                    disabled={filters.neverLoggedIn}
                    onChange={(e) => handleFilterChange("lastLoginTo", e.target.value)}
                    aria-label="Last login to"
                    className="w-full rounded-xl border border-slate-200 bg-slate-50 px-2 py-2 text-[11px] font-medium text-slate-700 focus:border-blue-400 focus:bg-white focus:outline-none disabled:cursor-not-allowed disabled:opacity-50"
                  />
                </div>
              </div>

              <div className="flex items-end">
                <label className="flex w-full items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-bold text-slate-700 cursor-pointer hover:bg-slate-100">
                  <input
                    type="checkbox"
                    checked={filters.neverLoggedIn}
                    onChange={(e) => handleFilterChange("neverLoggedIn", e.target.checked)}
                    className="h-4 w-4 rounded border-slate-300 text-blue-600 focus:ring-blue-500"
                  />
                  Never logged in only
                </label>
              </div>
            </div>
          )}

          {activeChips.length > 0 && (
            <div className="flex flex-wrap items-center gap-1.5 border-t border-slate-100 pt-3">
              <span className="mr-1 text-[10px] font-black uppercase tracking-wider text-slate-400">
                Active:
              </span>
              {activeChips.map((chip) => (
                <button
                  key={chip.key}
                  type="button"
                  onClick={() => handleRemoveChip(chip.key)}
                  className="inline-flex items-center gap-1 rounded-full border border-blue-200 bg-blue-50 px-2.5 py-1 text-[11px] font-bold text-blue-700 transition hover:bg-blue-100 cursor-pointer"
                >
                  {chip.label}
                  <X className="h-3 w-3" />
                </button>
              ))}
            </div>
          )}
        </div>

        {effectiveLoading ? (
          <div className="overflow-hidden rounded-3xl border border-slate-200/80 bg-white p-4 shadow-sm sm:p-5">
            <div className="space-y-3">
              {Array.from({ length: 6 }).map((_, idx) => (
                <div
                  key={idx}
                  className="flex animate-pulse items-center justify-between gap-4 rounded-2xl border border-slate-100 bg-slate-50/70 p-3.5"
                >
                  <div className="flex items-center gap-3">
                    <div className="h-10 w-10 rounded-full bg-slate-200" />
                    <div className="space-y-1.5">
                      <div className="h-3 w-32 rounded bg-slate-200" />
                      <div className="h-2.5 w-20 rounded bg-slate-200" />
                    </div>
                  </div>
                  <div className="hidden h-3 w-40 rounded bg-slate-200 md:block" />
                  <div className="hidden h-3 w-24 rounded bg-slate-200 lg:block" />
                  <div className="h-7 w-16 rounded-xl bg-slate-200" />
                </div>
              ))}
            </div>
          </div>
        ) : effectiveError ? (
          <div className="rounded-3xl border border-rose-200 bg-white p-8 text-center shadow-sm">
            <p className="text-sm font-bold text-rose-600">{effectiveError}</p>
            <div className="mt-4 flex flex-wrap items-center justify-center gap-2">
              {!dateRangeError && (
                <button
                  type="button"
                  onClick={handleRetry}
                  className="inline-flex items-center gap-2 rounded-xl bg-slate-900 px-4 py-2 text-xs font-bold text-white transition hover:bg-slate-800 cursor-pointer"
                >
                  <RefreshCw className="h-3.5 w-3.5" />
                  Retry
                </button>
              )}
              {hasActiveFilters && (
                <button
                  type="button"
                  onClick={handleResetFilters}
                  className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-xs font-bold text-slate-700 transition hover:bg-slate-50 cursor-pointer"
                >
                  <RotateCcw className="h-3.5 w-3.5" />
                  Reset Filters
                </button>
              )}
            </div>
          </div>
        ) : users.length === 0 ? (
          <div className="rounded-3xl border border-slate-200/80 bg-white p-12 text-center shadow-sm">
            <Users className="mx-auto h-10 w-10 text-slate-300" />
            <p className="mt-3 text-sm font-bold text-slate-700">
              {activeChips.length > 0 ? "No users match your current search or filters" : "No users found"}
            </p>
            {activeChips.length > 0 && (
              <button
                type="button"
                onClick={handleResetFilters}
                className="mt-4 inline-flex items-center gap-2 rounded-xl bg-slate-900 px-4 py-2 text-xs font-bold text-white transition hover:bg-slate-800 cursor-pointer"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Reset Filters
              </button>
            )}
          </div>
        ) : (
          <>
            <div className="hidden overflow-hidden rounded-3xl border border-slate-200/80 bg-white shadow-sm lg:block">
              <div className="overflow-x-auto">
                <table className="w-full border-collapse text-left">
                  <thead>
                    <tr className="border-b border-slate-100 bg-slate-50/80 text-[10px] font-black uppercase tracking-wider text-slate-500">
                      <th className="px-4 py-3.5">User</th>
                      <th className="px-3 py-3.5">Email</th>
                      <th className="px-3 py-3.5">Location</th>
                      <th className="px-3 py-3.5">Roles</th>
                      <th className="px-3 py-3.5">Engagement</th>
                      <th className="px-3 py-3.5">Status</th>
                      <th className="px-3 py-3.5">Joined</th>
                      <th className="px-3 py-3.5">Last Login</th>
                      <th className="px-4 py-3.5 text-right">Details</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 text-xs">
                    {users.map((item) => {
                      const roles = Array.isArray(item.roles) ? item.roles : [];
                      const avatar = item.profileImageUrl || dp;
                      return (
                        <tr key={item.id} className="transition hover:bg-slate-50/70">
                          <td className="px-4 py-3.5">
                            <div className="flex min-w-[180px] items-center gap-3">
                              <img
                                src={avatar}
                                alt={getFullName(item)}
                                className="h-10 w-10 shrink-0 rounded-full object-cover ring-1 ring-slate-200"
                                onError={(e) => {
                                  e.target.onerror = null;
                                  e.target.src = dp;
                                }}
                              />
                              <div className="min-w-0">
                                <p className="truncate font-bold text-slate-900">
                                  {getFullName(item)}
                                </p>
                                <Link
                                  to={`/user/userprofile/${item.hotdropId}`}
                                  className="truncate text-[11px] font-semibold text-blue-600 hover:underline"
                                >
                                  @{item.hotdropId}
                                </Link>
                              </div>
                            </div>
                          </td>
                          <td className="px-3 py-3.5">
                            <p className="max-w-[200px] truncate font-medium text-slate-700">
                              {item.email || "—"}
                            </p>
                            <span className="mt-0.5 inline-block rounded-md bg-slate-100 px-1.5 py-0.5 text-[10px] font-bold text-slate-500">
                              {item.authProvider || "LOCAL"}
                            </span>
                          </td>
                          <td className="px-3 py-3.5">
                            <div className="flex max-w-[160px] items-center gap-1.5 text-slate-600">
                              <MapPin className="h-3.5 w-3.5 shrink-0 text-rose-500" />
                              <span className="truncate font-medium text-slate-700">
                                {item.location || "India"}
                              </span>
                            </div>
                          </td>
                          <td className="px-3 py-3.5">
                            <div className="flex flex-wrap gap-1">
                              {(roles.length > 0 ? roles : ["USER"]).map((role) => (
                                <span
                                  key={role}
                                  className={`rounded-md px-1.5 py-0.5 text-[10px] font-black uppercase ${
                                    String(role).toUpperCase().includes("ADMIN")
                                      ? "border border-violet-200 bg-violet-50 text-violet-700"
                                      : "border border-blue-100 bg-blue-50 text-blue-700"
                                  }`}
                                >
                                  {role}
                                </span>
                              ))}
                            </div>
                          </td>
                          <td className="whitespace-nowrap px-3 py-3.5 text-[11px] font-semibold text-slate-600">
                            <div>{getSafeCount(item.postCount)} posts</div>
                            <div className="text-slate-400">
                              {getSafeCount(item.followerCount)} followers · {getSafeCount(item.followingCount)} following
                            </div>
                          </td>
                          <td className="px-3 py-3.5">
                            <div className="flex flex-wrap gap-1">
                              {item.banned === true ? (
                                <span
                                  title={item.banReason || "Account is banned (no reason recorded)"}
                                  className="inline-flex items-center gap-0.5 rounded-md border border-rose-200 bg-rose-50 px-1.5 py-0.5 text-[10px] font-bold text-rose-700"
                                >
                                  <Ban className="h-2.5 w-2.5" />
                                  Banned
                                </span>
                              ) : (
                                <span className="inline-flex items-center gap-0.5 rounded-md border border-emerald-200 bg-emerald-50 px-1.5 py-0.5 text-[10px] font-bold text-emerald-700">
                                  Active
                                </span>
                              )}
                              {item.emailVerified ? (
                                <span className="inline-flex items-center gap-0.5 rounded-md border border-sky-200 bg-sky-50 px-1.5 py-0.5 text-[10px] font-bold text-sky-700">
                                  <CheckCircle2 className="h-2.5 w-2.5" />
                                  Verified
                                </span>
                              ) : (
                                <span className="inline-flex items-center gap-0.5 rounded-md border border-amber-200 bg-amber-50 px-1.5 py-0.5 text-[10px] font-bold text-amber-700">
                                  <XCircle className="h-2.5 w-2.5" />
                                  Unverified
                                </span>
                              )}
                            </div>
                          </td>
                          <td className="whitespace-nowrap px-3 py-3.5 text-[11px] text-slate-500">
                            {formatDateTime(item.createdAt)}
                          </td>
                          <td className="whitespace-nowrap px-3 py-3.5 text-[11px] text-slate-500">
                            <span className={!item.lastLoginAt ? "font-semibold text-slate-400 italic" : ""}>
                              {formatLastLogin(item.lastLoginAt)}
                            </span>
                          </td>
                          <td className="px-4 py-3.5 text-right">
                            <button
                              type="button"
                              onClick={() => setSelectedUser(item)}
                              className="inline-flex items-center gap-1 rounded-xl border border-slate-200 bg-white px-2.5 py-1.5 text-[11px] font-bold text-slate-700 transition hover:border-blue-200 hover:bg-blue-50 hover:text-blue-600 cursor-pointer"
                            >
                              <Eye className="h-3.5 w-3.5" />
                              View
                            </button>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </div>

            <div className="grid grid-cols-1 gap-3 md:grid-cols-2 lg:hidden">
              {users.map((item) => {
                const roles = Array.isArray(item.roles) ? item.roles : [];
                const avatar = item.profileImageUrl || dp;
                return (
                  <div
                    key={item.id}
                    className="space-y-3 rounded-2xl border border-slate-200/80 bg-white p-4 shadow-sm"
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex min-w-0 items-center gap-3">
                        <img
                          src={avatar}
                          alt={getFullName(item)}
                          className="h-11 w-11 shrink-0 rounded-full object-cover ring-1 ring-slate-200"
                          onError={(e) => {
                            e.target.onerror = null;
                            e.target.src = dp;
                          }}
                        />
                        <div className="min-w-0">
                          <p className="truncate text-sm font-black text-slate-900">
                            {getFullName(item)}
                          </p>
                          <Link
                            to={`/user/userprofile/${item.hotdropId}`}
                            className="truncate text-xs font-semibold text-blue-600 hover:underline"
                          >
                            @{item.hotdropId}
                          </Link>
                        </div>
                      </div>

                      <button
                        type="button"
                        onClick={() => setSelectedUser(item)}
                        className="inline-flex items-center gap-1 rounded-xl border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-[11px] font-bold text-slate-700 cursor-pointer"
                      >
                        <Eye className="h-3.5 w-3.5" />
                        View
                      </button>
                    </div>

                    <div className="space-y-1.5 text-xs text-slate-600">
                      <p className="truncate font-medium text-slate-700">{item.email || "—"}</p>
                      <div className="flex items-center gap-1.5">
                        <MapPin className="h-3.5 w-3.5 shrink-0 text-rose-500" />
                        <span className="font-medium text-slate-700">
                          {item.location || "India"}
                        </span>
                      </div>
                      <div className="flex items-center gap-1.5 text-[11px] text-slate-500">
                        <Clock className="h-3.5 w-3.5 shrink-0 text-slate-400" />
                        <span>Joined {formatDateTime(item.createdAt)}</span>
                      </div>
                      <div className="text-[11px] text-slate-500">
                        Last login:{" "}
                        <span className={!item.lastLoginAt ? "font-semibold text-slate-400 italic" : "font-medium text-slate-600"}>
                          {formatLastLogin(item.lastLoginAt)}
                        </span>
                      </div>
                    </div>

                    <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-2.5">
                      <div className="flex flex-wrap items-center gap-1">
                        {(roles.length > 0 ? roles : ["USER"]).map((role) => (
                          <span
                            key={role}
                            className={`rounded-md px-1.5 py-0.5 text-[10px] font-black uppercase ${
                              String(role).toUpperCase().includes("ADMIN")
                                ? "border border-violet-200 bg-violet-50 text-violet-700"
                                : "border border-blue-100 bg-blue-50 text-blue-700"
                            }`}
                          >
                            {role}
                          </span>
                        ))}
                        <span className="rounded-md bg-slate-100 px-1.5 py-0.5 text-[10px] font-bold text-slate-500">
                          {item.authProvider || "LOCAL"}
                        </span>
                        {item.banned === true ? (
                          <span
                            title={item.banReason || "Account is banned (no reason recorded)"}
                            className="rounded-md border border-rose-200 bg-rose-50 px-1.5 py-0.5 text-[10px] font-bold text-rose-700"
                          >
                            Banned
                          </span>
                        ) : (
                          <span className="rounded-md border border-emerald-200 bg-emerald-50 px-1.5 py-0.5 text-[10px] font-bold text-emerald-700">
                            Active
                          </span>
                        )}
                        {item.emailVerified ? (
                          <span className="rounded-md border border-sky-200 bg-sky-50 px-1.5 py-0.5 text-[10px] font-bold text-sky-700">
                            Verified
                          </span>
                        ) : (
                          <span className="rounded-md border border-amber-200 bg-amber-50 px-1.5 py-0.5 text-[10px] font-bold text-amber-700">
                            Unverified
                          </span>
                        )}
                      </div>
                      <span className="text-[11px] font-semibold text-slate-500">
                        {getSafeCount(item.postCount)}p · {getSafeCount(item.followerCount)}f · {getSafeCount(item.followingCount)}g
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>

            <div className="flex flex-col items-center justify-between gap-3 rounded-2xl border border-slate-200/80 bg-white px-4 py-3 shadow-sm sm:flex-row">
              <div className="flex flex-wrap items-center gap-3 text-xs font-semibold text-slate-500">
                <span>
                  Page {pagination.displayPage} of {usersData.totalPages} · {usersData.totalElements} total
                </span>
                <label className="inline-flex items-center gap-1.5">
                  <span className="text-slate-400">Rows:</span>
                  <select
                    value={pageSize}
                    onChange={(e) => handlePageSizeChange(e.target.value)}
                    aria-label="Users per page"
                    className="rounded-lg border border-slate-200 bg-slate-50 px-2 py-1 text-xs font-bold text-slate-700 focus:border-blue-400 focus:outline-none cursor-pointer"
                  >
                    {PAGE_SIZE_OPTIONS.map((option) => (
                      <option key={option} value={option}>
                        {option}
                      </option>
                    ))}
                  </select>
                </label>
              </div>

              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  disabled={!pagination.canPrev}
                  onClick={() => handlePageChange(0)}
                  aria-label="First page"
                  className="inline-flex items-center rounded-xl border border-slate-200 bg-white p-2 text-slate-700 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
                >
                  <ChevronsLeft className="h-4 w-4" />
                </button>
                <button
                  type="button"
                  disabled={!pagination.canPrev}
                  onClick={() => handlePageChange(Math.max(0, page - 1))}
                  className="inline-flex items-center gap-1 rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs font-bold text-slate-700 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
                >
                  <ChevronLeft className="h-4 w-4" />
                  Prev
                </button>
                <button
                  type="button"
                  disabled={!pagination.canNext}
                  onClick={() => handlePageChange(page + 1)}
                  className="inline-flex items-center gap-1 rounded-xl bg-slate-900 px-3 py-2 text-xs font-bold text-white transition hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
                >
                  Next
                  <ChevronRight className="h-4 w-4" />
                </button>
                <button
                  type="button"
                  disabled={!pagination.canNext}
                  onClick={() => handlePageChange(pagination.lastPageIndex)}
                  aria-label="Last page"
                  className="inline-flex items-center rounded-xl border border-slate-200 bg-white p-2 text-slate-700 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
                >
                  <ChevronsRight className="h-4 w-4" />
                </button>
              </div>
            </div>
          </>
        )}
      </div>

      {selectedUser && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4 backdrop-blur-xs"
          onClick={() => setSelectedUser(null)}
        >
          <div
            className="max-h-[90vh] w-full max-w-lg overflow-y-auto rounded-3xl border border-slate-200 bg-white p-6 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3 border-b border-slate-100 pb-4">
              <div className="flex min-w-0 items-center gap-3">
                <img
                  src={selectedUser.profileImageUrl || dp}
                  alt={getFullName(selectedUser)}
                  className="h-14 w-14 shrink-0 rounded-full object-cover ring-2 ring-slate-200"
                  onError={(e) => {
                    e.target.onerror = null;
                    e.target.src = dp;
                  }}
                />
                <div className="min-w-0">
                  <h2 className="truncate text-lg font-black text-slate-900">
                    {getFullName(selectedUser)}
                  </h2>
                  <Link
                    to={`/user/userprofile/${selectedUser.hotdropId}`}
                    onClick={() => setSelectedUser(null)}
                    className="inline-flex items-center gap-1 text-xs font-bold text-blue-600 hover:underline"
                  >
                    @{selectedUser.hotdropId}
                    <ExternalLink className="h-3 w-3" />
                  </Link>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setSelectedUser(null)}
                className="rounded-full p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700 cursor-pointer"
                aria-label="Close details"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="mt-4 space-y-3 text-xs">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Email</p>
                  <p className="mt-0.5 break-all font-semibold text-slate-800">{selectedUser.email || "—"}</p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Location</p>
                  <p className="mt-0.5 font-semibold text-slate-800">{selectedUser.location || "India"}</p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Provider</p>
                  <p className="mt-0.5 font-semibold text-slate-800">{selectedUser.authProvider || "LOCAL"}</p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Roles</p>
                  <p className="mt-0.5 font-semibold text-slate-800">
                    {Array.isArray(selectedUser.roles) && selectedUser.roles.length > 0
                      ? selectedUser.roles.join(", ")
                      : "USER"}
                  </p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Email Verified</p>
                  <p className="mt-0.5 font-semibold text-slate-800">
                    {selectedUser.emailVerified ? "Yes" : "No"}
                  </p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Ban Status</p>
                  <p className="mt-0.5 font-semibold text-slate-800">
                    {selectedUser.banned === true ? "Banned" : "Active"}
                  </p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Registered At</p>
                  <p className="mt-0.5 font-semibold text-slate-800">{formatDateTime(selectedUser.createdAt)}</p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Last Login</p>
                  <p className="mt-0.5 font-semibold text-slate-800">{formatLastLogin(selectedUser.lastLoginAt)}</p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Updated At</p>
                  <p className="mt-0.5 font-semibold text-slate-800">{formatDateTime(selectedUser.updatedAt)}</p>
                </div>
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Engagement</p>
                  <p className="mt-0.5 font-semibold text-slate-800">
                    {getSafeCount(selectedUser.postCount)} posts · {getSafeCount(selectedUser.followerCount)} followers · {getSafeCount(selectedUser.followingCount)} following
                  </p>
                </div>
              </div>

              {selectedUser.banned === true && (
                <div className="rounded-xl border border-rose-200 bg-rose-50/70 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-rose-600">Ban Details</p>
                  <p className="mt-0.5 font-semibold text-rose-800">
                    {selectedUser.banReason || "No ban reason recorded in the backend."}
                  </p>
                  {selectedUser.bannedAt && (
                    <p className="mt-0.5 text-[11px] text-rose-700">
                      Banned at: {formatDateTime(selectedUser.bannedAt)}
                    </p>
                  )}
                </div>
              )}

              <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">User ID</p>
                <p className="mt-0.5 break-all font-mono text-[11px] text-slate-700">{selectedUser.id}</p>
              </div>

              {selectedUser.bio && (
                <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                  <p className="text-[10px] font-black uppercase tracking-wider text-slate-400">Bio</p>
                  <p className="mt-0.5 text-slate-700">{selectedUser.bio}</p>
                </div>
              )}

              {(() => {
                const links = [
                  { label: "GitHub", url: getSafeHttpUrl(selectedUser.githubUrl) },
                  { label: "LinkedIn", url: getSafeHttpUrl(selectedUser.linkedinUrl) },
                  { label: "LeetCode", url: getSafeHttpUrl(selectedUser.leetcodeUrl) },
                  { label: "Portfolio", url: getSafeHttpUrl(selectedUser.portfolioUrl) },
                ].filter((l) => Boolean(l.url));
                if (links.length === 0) return null;
                return (
                  <div className="rounded-xl border border-slate-100 bg-slate-50 p-3">
                    <p className="mb-1.5 text-[10px] font-black uppercase tracking-wider text-slate-400">Links</p>
                    <div className="flex flex-wrap gap-2">
                      {links.map((link) => (
                        <a
                          key={link.label}
                          href={link.url}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-[11px] font-bold text-blue-600 hover:bg-blue-50"
                        >
                          {link.label}
                          <ExternalLink className="h-3 w-3" />
                        </a>
                      ))}
                    </div>
                  </div>
                );
              })()}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default AdminUsers;
