const VISITOR_KEY = 'hotdrop_has_visited';

export const hasVisitedBefore = () => {
  if (typeof window === 'undefined') return false;
  try {
    return localStorage.getItem(VISITOR_KEY) === 'true';
  } catch {
    return false;
  }
};

export const markAsVisited = () => {
  if (typeof window === 'undefined') return;
  try {
    localStorage.setItem(VISITOR_KEY, 'true');
  } catch {
    // Ignore storage errors in restricted/private browsing modes
  }
};
