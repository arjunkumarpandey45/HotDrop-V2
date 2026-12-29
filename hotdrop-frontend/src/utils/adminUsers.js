export const PAGE_SIZE_OPTIONS = [10, 20, 50, 100];
export const DEFAULT_PAGE_SIZE = 20;
export const DEFAULT_SORT_KEY = "created_at_desc";
export const MAX_SEARCH_LENGTH = 100;
export const MAX_LOCATION_LENGTH = 150;
export const SEARCH_DEBOUNCE_MS = 350;

export const SORT_GROUPS = [
  {
    label: "Date & Activity",
    options: [
      { key: "created_at_desc", label: "Recently registered first", sortBy: "CREATED_AT", sortDir: "DESC" },
      { key: "created_at_asc", label: "Oldest registered first", sortBy: "CREATED_AT", sortDir: "ASC" },
      { key: "updated_at_desc", label: "Recently updated first", sortBy: "UPDATED_AT", sortDir: "DESC" },
      { key: "updated_at_asc", label: "Oldest updated first", sortBy: "UPDATED_AT", sortDir: "ASC" },
      { key: "last_login_at_desc", label: "Recently logged in / active first", sortBy: "LAST_LOGIN_AT", sortDir: "DESC" },
      { key: "last_login_at_asc", label: "Least recently logged in first", sortBy: "LAST_LOGIN_AT", sortDir: "ASC" },
      { key: "never_logged_in_asc", label: "Never logged in first", sortBy: "NEVER_LOGGED_IN", sortDir: "ASC" },
      { key: "never_logged_in_desc", label: "Logged-in users first", sortBy: "NEVER_LOGGED_IN", sortDir: "DESC" },
    ],
  },
  {
    label: "Alphabetical",
    options: [
      { key: "first_name_asc", label: "First name: A–Z", sortBy: "FIRST_NAME", sortDir: "ASC" },
      { key: "first_name_desc", label: "First name: Z–A", sortBy: "FIRST_NAME", sortDir: "DESC" },
      { key: "last_name_asc", label: "Last name: A–Z", sortBy: "LAST_NAME", sortDir: "ASC" },
      { key: "last_name_desc", label: "Last name: Z–A", sortBy: "LAST_NAME", sortDir: "DESC" },
      { key: "full_name_asc", label: "Full name: A–Z", sortBy: "FULL_NAME", sortDir: "ASC" },
      { key: "full_name_desc", label: "Full name: Z–A", sortBy: "FULL_NAME", sortDir: "DESC" },
      { key: "hotdrop_id_asc", label: "HotDrop ID: A–Z", sortBy: "HOTDROP_ID", sortDir: "ASC" },
      { key: "hotdrop_id_desc", label: "HotDrop ID: Z–A", sortBy: "HOTDROP_ID", sortDir: "DESC" },
      { key: "email_asc", label: "Email: A–Z", sortBy: "EMAIL", sortDir: "ASC" },
      { key: "email_desc", label: "Email: Z–A", sortBy: "EMAIL", sortDir: "DESC" },
      { key: "location_asc", label: "Location: A–Z", sortBy: "LOCATION", sortDir: "ASC" },
      { key: "location_desc", label: "Location: Z–A", sortBy: "LOCATION", sortDir: "DESC" },
    ],
  },
  {
    label: "Engagement",
    options: [
      { key: "post_count_desc", label: "Highest post count first", sortBy: "POST_COUNT", sortDir: "DESC" },
      { key: "post_count_asc", label: "Lowest post count first", sortBy: "POST_COUNT", sortDir: "ASC" },
      { key: "follower_count_desc", label: "Highest follower count first", sortBy: "FOLLOWER_COUNT", sortDir: "DESC" },
      { key: "follower_count_asc", label: "Lowest follower count first", sortBy: "FOLLOWER_COUNT", sortDir: "ASC" },
      { key: "following_count_desc", label: "Highest following count first", sortBy: "FOLLOWING_COUNT", sortDir: "DESC" },
      { key: "following_count_asc", label: "Lowest following count first", sortBy: "FOLLOWING_COUNT", sortDir: "ASC" },
    ],
  },
  {
    label: "Account Status",
    options: [
      { key: "role_desc", label: "Admin users first", sortBy: "ROLE", sortDir: "DESC" },
      { key: "role_asc", label: "Normal users first", sortBy: "ROLE", sortDir: "ASC" },
      { key: "banned_desc", label: "Banned users first", sortBy: "BANNED", sortDir: "DESC" },
      { key: "banned_asc", label: "Active users first", sortBy: "BANNED", sortDir: "ASC" },
      { key: "email_verified_desc", label: "Email verified first", sortBy: "EMAIL_VERIFIED", sortDir: "DESC" },
      { key: "email_verified_asc", label: "Email unverified first", sortBy: "EMAIL_VERIFIED", sortDir: "ASC" },
    ],
  },
];

export const ALL_SORT_OPTIONS = SORT_GROUPS.flatMap((group) => group.options);

export const SORT_OPTION_MAP = Object.fromEntries(
  ALL_SORT_OPTIONS.map((option) => [option.key, option])
);

export const ROLE_OPTIONS = [
  { value: "", label: "All roles" },
  { value: "ADMIN", label: "ADMIN" },
  { value: "USER", label: "USER" },
];

export const ACCOUNT_STATUS_OPTIONS = [
  { value: "", label: "All Users" },
  { value: "true", label: "Banned Users Only" },
  { value: "false", label: "Active Users Only" },
];

export const VERIFICATION_OPTIONS = [
  { value: "", label: "All verification" },
  { value: "true", label: "Verified only" },
  { value: "false", label: "Unverified only" },
];

export const AUTH_PROVIDER_OPTIONS = [
  { value: "", label: "All providers" },
  { value: "LOCAL", label: "LOCAL" },
  { value: "GOOGLE", label: "GOOGLE" },
  { value: "GITHUB", label: "GITHUB" },
];

export const DEFAULT_FILTERS = Object.freeze({
  role: "",
  banned: "",
  emailVerified: "",
  authProvider: "",
  location: "",
  registeredFrom: "",
  registeredTo: "",
  lastLoginFrom: "",
  lastLoginTo: "",
  neverLoggedIn: false,
});

export function createDefaultFilters() {
  return { ...DEFAULT_FILTERS };
}

export function resolveSortOption(sortKey) {
  return SORT_OPTION_MAP[sortKey] || SORT_OPTION_MAP[DEFAULT_SORT_KEY];
}

export function toggleSortDirection(sortKey) {
  const current = resolveSortOption(sortKey);
  const nextDir = current.sortDir === "ASC" ? "DESC" : "ASC";
  const match = ALL_SORT_OPTIONS.find(
    (option) => option.sortBy === current.sortBy && option.sortDir === nextDir
  );
  return match ? match.key : current.key;
}

export function buildAdminUsersParams({
  page = 0,
  size = DEFAULT_PAGE_SIZE,
  sortKey = DEFAULT_SORT_KEY,
  search = "",
  filters = DEFAULT_FILTERS,
} = {}) {
  const safeSize = PAGE_SIZE_OPTIONS.includes(Number(size)) ? Number(size) : DEFAULT_PAGE_SIZE;
  const safePage = Number.isInteger(page) && page >= 0 ? page : 0;
  const sort = resolveSortOption(sortKey);

  const params = {
    page: safePage,
    size: safeSize,
    sortBy: sort.sortBy,
    sortDir: sort.sortDir,
  };

  const trimmedSearch = typeof search === "string" ? search.trim().slice(0, MAX_SEARCH_LENGTH) : "";
  if (trimmedSearch) {
    params.search = trimmedSearch;
  }

  if (filters.role === "ADMIN" || filters.role === "USER") {
    params.role = filters.role;
  }

  if (filters.banned === "true" || filters.banned === "false") {
    params.banned = filters.banned === "true";
  }

  if (filters.emailVerified === "true" || filters.emailVerified === "false") {
    params.emailVerified = filters.emailVerified === "true";
  }

  if (["LOCAL", "GOOGLE", "GITHUB"].includes(filters.authProvider)) {
    params.authProvider = filters.authProvider;
  }

  const trimmedLocation =
    typeof filters.location === "string" ? filters.location.trim().slice(0, MAX_LOCATION_LENGTH) : "";
  if (trimmedLocation) {
    params.location = trimmedLocation;
  }

  if (filters.registeredFrom) {
    params.registeredFrom = filters.registeredFrom;
  }

  if (filters.registeredTo) {
    params.registeredTo = filters.registeredTo;
  }

  if (filters.neverLoggedIn) {
    params.neverLoggedIn = true;
  } else {
    if (filters.lastLoginFrom) {
      params.lastLoginFrom = filters.lastLoginFrom;
    }
    if (filters.lastLoginTo) {
      params.lastLoginTo = filters.lastLoginTo;
    }
  }

  return params;
}

export function getActiveFilterChips(search = "", filters = DEFAULT_FILTERS) {
  const chips = [];
  const trimmedSearch = typeof search === "string" ? search.trim() : "";
  if (trimmedSearch) {
    chips.push({ key: "search", label: `Search: "${trimmedSearch}"` });
  }
  if (filters.role) {
    chips.push({ key: "role", label: `Role: ${filters.role}` });
  }
  if (filters.banned === "true") {
    chips.push({ key: "banned", label: "Ban Status: Banned Users Only" });
  } else if (filters.banned === "false") {
    chips.push({ key: "banned", label: "Active" });
  }
  if (filters.emailVerified === "true") {
    chips.push({ key: "emailVerified", label: "Email: Verified" });
  } else if (filters.emailVerified === "false") {
    chips.push({ key: "emailVerified", label: "Email: Unverified" });
  }
  if (filters.authProvider) {
    chips.push({ key: "authProvider", label: `Provider: ${filters.authProvider}` });
  }
  const trimmedLocation = typeof filters.location === "string" ? filters.location.trim() : "";
  if (trimmedLocation) {
    chips.push({ key: "location", label: `Location: ${trimmedLocation}` });
  }
  if (filters.registeredFrom) {
    chips.push({ key: "registeredFrom", label: `Joined from: ${filters.registeredFrom}` });
  }
  if (filters.registeredTo) {
    chips.push({ key: "registeredTo", label: `Joined to: ${filters.registeredTo}` });
  }
  if (filters.neverLoggedIn) {
    chips.push({ key: "neverLoggedIn", label: "Never logged in" });
  } else {
    if (filters.lastLoginFrom) {
      chips.push({ key: "lastLoginFrom", label: `Last login from: ${filters.lastLoginFrom}` });
    }
    if (filters.lastLoginTo) {
      chips.push({ key: "lastLoginTo", label: `Last login to: ${filters.lastLoginTo}` });
    }
  }
  return chips;
}

export function validateDateRanges(filters = DEFAULT_FILTERS) {
  if (filters.registeredFrom && filters.registeredTo && filters.registeredFrom > filters.registeredTo) {
    return "Registration 'From' date cannot be after 'To' date.";
  }
  if (!filters.neverLoggedIn && filters.lastLoginFrom && filters.lastLoginTo && filters.lastLoginFrom > filters.lastLoginTo) {
    return "Last login 'From' date cannot be after 'To' date.";
  }
  return null;
}

export function normalizePageResponse(payload, fallbackPage = 0, fallbackSize = DEFAULT_PAGE_SIZE) {
  const content = Array.isArray(payload?.content) ? payload.content : [];
  const pageNumber = typeof payload?.pageNumber === "number" ? payload.pageNumber : fallbackPage;
  const pageSize = typeof payload?.pageSize === "number" ? payload.pageSize : fallbackSize;
  const totalElements = typeof payload?.totalElements === "number" ? payload.totalElements : 0;
  const totalPages = typeof payload?.totalPages === "number" ? payload.totalPages : 0;
  const isLastPage =
    typeof payload?.isLastPage === "boolean"
      ? payload.isLastPage
      : totalPages === 0 || pageNumber >= totalPages - 1;

  return { content, pageNumber, pageSize, totalElements, totalPages, isLastPage };
}

export function getPaginationMeta(usersData, loading = false) {
  const count = Array.isArray(usersData?.content) ? usersData.content.length : 0;
  const totalElements = typeof usersData?.totalElements === "number" ? usersData.totalElements : 0;
  const pageNumber = typeof usersData?.pageNumber === "number" ? usersData.pageNumber : 0;
  const pageSize = typeof usersData?.pageSize === "number" ? usersData.pageSize : DEFAULT_PAGE_SIZE;
  const totalPages = typeof usersData?.totalPages === "number" ? usersData.totalPages : 0;

  const startItem = totalElements === 0 || count === 0 ? 0 : pageNumber * pageSize + 1;
  const endItem = totalElements === 0 || count === 0 ? 0 : Math.min(totalElements, pageNumber * pageSize + count);
  const displayPage = totalPages === 0 ? 0 : pageNumber + 1;
  const lastPageIndex = Math.max(0, totalPages - 1);

  return {
    startItem,
    endItem,
    displayPage,
    lastPageIndex,
    canPrev: !loading && pageNumber > 0,
    canNext: !loading && !usersData?.isLastPage && pageNumber + 1 < totalPages,
  };
}

export function getSafeCount(value) {
  return typeof value === "number" && Number.isFinite(value) ? value : 0;
}

export function formatDateTime(value) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleString(undefined, {
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function formatLastLogin(value) {
  if (!value) return "Never logged in";
  const formatted = formatDateTime(value);
  return formatted === "—" ? "Never logged in" : formatted;
}

export function getSafeHttpUrl(url) {
  if (!url || typeof url !== "string") return null;
  const trimmed = url.trim();
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  return null;
}

export function getFullName(user) {
  const full = [user?.firstName, user?.lastName].filter(Boolean).join(" ").trim();
  return full || user?.hotdropId || "Unknown User";
}

export function createDebouncer(callback, delayMs = SEARCH_DEBOUNCE_MS) {
  let timerId = null;

  const trigger = (...args) => {
    if (timerId !== null) {
      clearTimeout(timerId);
    }
    timerId = setTimeout(() => {
      timerId = null;
      callback(...args);
    }, delayMs);
  };

  const cancel = () => {
    if (timerId !== null) {
      clearTimeout(timerId);
      timerId = null;
    }
  };

  return { trigger, cancel };
}
