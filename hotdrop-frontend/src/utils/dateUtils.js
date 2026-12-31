import { formatDistanceToNow } from "date-fns";

export const IST_TIMEZONE = "Asia/Kolkata";
const IST_OFFSET_SUFFIX = "+05:30";
const IST_OFFSET_MS = (5 * 60 + 30) * 60 * 1000;
const DEFAULT_LOCALE = "en-US";

const dateTimeFormatter = new Intl.DateTimeFormat(DEFAULT_LOCALE, {
  timeZone: IST_TIMEZONE,
  year: "numeric",
  month: "short",
  day: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hour12: true,
});

const dateOnlyFormatter = new Intl.DateTimeFormat(DEFAULT_LOCALE, {
  timeZone: IST_TIMEZONE,
  year: "numeric",
  month: "short",
  day: "numeric",
});

const monthYearFormatter = new Intl.DateTimeFormat(DEFAULT_LOCALE, {
  timeZone: IST_TIMEZONE,
  month: "short",
  year: "numeric",
});

const shortDateTimeFormatter = new Intl.DateTimeFormat(DEFAULT_LOCALE, {
  timeZone: IST_TIMEZONE,
  month: "short",
  day: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hour12: true,
});

const shortDateFormatter = new Intl.DateTimeFormat(DEFAULT_LOCALE, {
  timeZone: IST_TIMEZONE,
  month: "short",
  day: "numeric",
});

export const parseServerDate = (dateVal) => {
  if (!dateVal && dateVal !== 0) return null;
  if (dateVal instanceof Date) return Number.isNaN(dateVal.getTime()) ? null : dateVal;
  if (typeof dateVal === "number") {
    if (!Number.isFinite(dateVal)) return null;
    const d = new Date(dateVal);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  if (Array.isArray(dateVal)) {
    if (dateVal.length < 3) return null;
    const [year, month = 1, day = 1, hour = 0, minute = 0, second = 0, nano = 0] = dateVal;
    // Backend LocalDateTime arrays represent IST wall-clock time; convert to UTC epoch without double shifting.
    const istWallMs = Date.UTC(year, month - 1, day, hour, minute, second, Math.floor(nano / 1000000));
    const d = new Date(istWallMs - IST_OFFSET_MS);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  if (typeof dateVal === "string") {
    const raw = dateVal.trim();
    if (!raw) return null;

    // Normalize SQL space separator (e.g. "2026-12-31 08:50:53") to ISO "T".
    let str = /^\d{4}-\d{2}-\d{2} /.test(raw)
      ? `${raw.slice(0, 10)}T${raw.slice(11)}`
      : raw;

    // Normalize compact offsets like "+0530" or "+05" to "+05:30" / "+05:00" for consistent parsing.
    str = str.replace(/([+-]\d{2})(\d{2})$/, "$1:$2");

    // If timestamp already includes an explicit timezone designator (Z or +/-HH:mm), parse directly.
    if (/[zZ]$/.test(str) || /[+-]\d{2}:\d{2}$/.test(str)) {
      const d = new Date(str);
      return Number.isNaN(d.getTime()) ? null : d;
    }

    // Handle date-only strings as midnight IST.
    if (/^\d{4}-\d{2}-\d{2}$/.test(str)) {
      const d = new Date(`${str}T00:00:00${IST_OFFSET_SUFFIX}`);
      return Number.isNaN(d.getTime()) ? null : d;
    }

    // Backend timestamp-without-time-zone values without a suffix are stored as IST wall-clock time.
    const istDate = new Date(`${str}${IST_OFFSET_SUFFIX}`);
    return Number.isNaN(istDate.getTime()) ? null : istDate;
  }
  return null;
};

export const formatDateTimeIST = (dateVal, fallback = "—", { includeZone = false } = {}) => {
  const date = parseServerDate(dateVal);
  if (!date) return fallback;
  const formatted = dateTimeFormatter.format(date);
  return includeZone ? `${formatted} IST` : formatted;
};

export const formatDateIST = (dateVal, fallback = "—") => {
  const date = parseServerDate(dateVal);
  if (!date) return fallback;
  return dateOnlyFormatter.format(date);
};

export const formatMonthYearIST = (dateVal, fallback = "—") => {
  const date = parseServerDate(dateVal);
  if (!date) return fallback;
  return monthYearFormatter.format(date);
};

export const formatShortDateTimeIST = (dateVal, fallback = "just now") => {
  const date = parseServerDate(dateVal);
  if (!date) return fallback;
  return shortDateTimeFormatter.format(date);
};

export const formatRelativeTime = (dateVal, fallback = "just now") => {
  const date = parseServerDate(dateVal);
  if (!date) return fallback;

  const diffSec = Math.floor((Date.now() - date.getTime()) / 1000);
  if (diffSec < 60) return "just now";

  try {
    return formatDistanceToNow(date, { addSuffix: true });
  } catch {
    return fallback;
  }
};

export const formatNotificationTime = (dateVal) => {
  const date = parseServerDate(dateVal);
  if (!date) return "just now";

  const diffSec = Math.floor((Date.now() - date.getTime()) / 1000);

  // If created within the last 60 seconds (or slight future clock skew)
  if (diffSec < 60) return "just now";
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)}m`;
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)}h`;
  if (diffSec < 604800) return `${Math.floor(diffSec / 86400)}d`;

  return shortDateFormatter.format(date);
};

export const compareServerDatesDesc = (a, b) => {
  const timeA = parseServerDate(a)?.getTime() ?? -Infinity;
  const timeB = parseServerDate(b)?.getTime() ?? -Infinity;
  if (timeA === timeB) return 0;
  return timeB - timeA;
};
