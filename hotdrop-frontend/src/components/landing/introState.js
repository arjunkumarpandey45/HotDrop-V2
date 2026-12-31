// Reset only on full page load/refresh so SPA navigation does not replay the intro.
let hasPlayedLandingIntro = false;

export function prefersReducedMotion() {
  if (typeof window === "undefined" || !window.matchMedia) return false;
  return window.matchMedia("(prefers-reduced-motion: reduce)").matches;
}

export function shouldPlayLandingIntro() {
  return !hasPlayedLandingIntro && !prefersReducedMotion();
}

export function markLandingIntroPlayed() {
  hasPlayedLandingIntro = true;
}
