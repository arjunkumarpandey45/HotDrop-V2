const REVERSE_GEOCODE_URL = "https://api.bigdatacloud.net/data/reverse-geocode-client";
const MAX_LOCATION_LENGTH = 150;

export function formatReverseGeocodeResult(data, latitude, longitude) {
  if (data && typeof data === "object") {
    const city = typeof data.city === "string" && data.city.trim()
      ? data.city.trim()
      : typeof data.locality === "string" && data.locality.trim()
        ? data.locality.trim()
        : "";
    const region = typeof data.principalSubdivision === "string" ? data.principalSubdivision.trim() : "";
    const country = typeof data.countryName === "string" ? data.countryName.trim() : "";

    const parts = [];
    for (const part of [city, region, country]) {
      if (part && !parts.some((existing) => existing.toLowerCase() === part.toLowerCase())) {
        parts.push(part);
      }
    }

    if (parts.length > 0) {
      return parts.join(", ").slice(0, MAX_LOCATION_LENGTH);
    }
  }

  if (Number.isFinite(latitude) && Number.isFinite(longitude)) {
    return `${latitude.toFixed(4)}, ${longitude.toFixed(4)}`.slice(0, MAX_LOCATION_LENGTH);
  }

  return null;
}

async function reverseGeocode(latitude, longitude, timeoutMs = 4000) {
  if (typeof fetch === "undefined") {
    return formatReverseGeocodeResult(null, latitude, longitude);
  }

  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  const timer = controller ? setTimeout(() => controller.abort(), timeoutMs) : null;

  try {
    const url = `${REVERSE_GEOCODE_URL}?latitude=${encodeURIComponent(latitude)}&longitude=${encodeURIComponent(longitude)}&localityLanguage=en`;
    const response = await fetch(url, controller ? { signal: controller.signal } : undefined);
    if (!response.ok) {
      return formatReverseGeocodeResult(null, latitude, longitude);
    }
    const data = await response.json();
    return formatReverseGeocodeResult(data, latitude, longitude);
  } catch {
    return formatReverseGeocodeResult(null, latitude, longitude);
  } finally {
    if (timer) clearTimeout(timer);
  }
}

export async function getBrowserLocation({ timeoutMs = 8000 } = {}) {
  if (typeof navigator === "undefined" || !navigator.geolocation) {
    return null;
  }

  const coords = await new Promise((resolve) => {
    let settled = false;
    const finish = (value) => {
      if (!settled) {
        settled = true;
        resolve(value);
      }
    };

    const guardTimer = setTimeout(() => finish(null), timeoutMs + 500);

    try {
      navigator.geolocation.getCurrentPosition(
        (position) => {
          clearTimeout(guardTimer);
          const latitude = position?.coords?.latitude;
          const longitude = position?.coords?.longitude;
          if (Number.isFinite(latitude) && Number.isFinite(longitude)) {
            finish({ latitude, longitude });
          } else {
            finish(null);
          }
        },
        () => {
          clearTimeout(guardTimer);
          finish(null);
        },
        {
          enableHighAccuracy: false,
          timeout: timeoutMs,
          maximumAge: 300000,
        }
      );
    } catch {
      clearTimeout(guardTimer);
      finish(null);
    }
  });

  if (!coords) {
    return null;
  }

  return reverseGeocode(coords.latitude, coords.longitude);
}
