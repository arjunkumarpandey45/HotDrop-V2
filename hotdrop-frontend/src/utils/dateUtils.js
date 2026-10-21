/**
 * Robust date parsing utility for dates sent from backend.
 * Handles:
 * - ISO strings with timezone offsets (Z or +HH:mm)
 * - ISO strings without timezone offsets (compares UTC vs local distance to current time)
 * - Jackson serialization arrays [year, month, day, hour, min, sec, nano]
 * - Epoch millisecond numbers
 * - JavaScript Date instances
 */
export const parseServerDate = (dateVal) => {
  if (!dateVal) return null;
  if (dateVal instanceof Date) return isNaN(dateVal.getTime()) ? null : dateVal;
  if (typeof dateVal === "number") {
    const d = new Date(dateVal);
    return isNaN(d.getTime()) ? null : d;
  }
  if (Array.isArray(dateVal)) {
    const [year, month = 1, day = 1, hour = 0, minute = 0, second = 0, nano = 0] = dateVal;
    return new Date(Date.UTC(year, month - 1, day, hour, minute, second, Math.floor(nano / 1000000)));
  }
  if (typeof dateVal === "string") {
    const str = dateVal.trim();
    if (!str) return null;

    // If it already has timezone indicator (Z or +/-HH:mm or +/-HHMM)
    if (str.endsWith("Z") || /[+-]\d{2}(?::?\d{2})?$/.test(str)) {
      const d = new Date(str);
      return isNaN(d.getTime()) ? null : d;
    }

    const now = Date.now();
    const utcDate = new Date(`${str}Z`);
    const localDate = new Date(str);
    const validUtc = !isNaN(utcDate.getTime());
    const validLocal = !isNaN(localDate.getTime());

    if (validUtc && validLocal) {
      const diffUtc = Math.abs(now - utcDate.getTime());
      const diffLocal = Math.abs(now - localDate.getTime());
      return diffUtc <= diffLocal ? utcDate : localDate;
    }

    if (validUtc) return utcDate;
    if (validLocal) return localDate;
  }
  return null;
};

/**
 * Returns human-readable relative time for notifications and activity items:
 * "just now", "1m", "5m", "2h", "3d", or formatted date.
 */
export const formatNotificationTime = (dateVal) => {
  const date = parseServerDate(dateVal);
  if (!date) return "just now";

  const now = new Date();
  const diffSec = Math.floor((now.getTime() - date.getTime()) / 1000);

  // If created within the last 60 seconds (or slight future clock skew)
  if (diffSec < 60) return "just now";
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)}m`;
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)}h`;
  if (diffSec < 604800) return `${Math.floor(diffSec / 86400)}d`;

  return date.toLocaleDateString("en-US", { month: "short", day: "numeric" });
};
