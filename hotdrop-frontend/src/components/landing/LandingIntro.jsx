import { useEffect, useState } from "react";
import { markLandingIntroPlayed, shouldPlayLandingIntro } from "./introState";

const WORDMARK_LETTERS = [
  { char: "H", className: "text-orange-500" },
  { char: "O", className: "text-orange-500" },
  { char: "T", className: "text-orange-500" },
  { char: "D", className: "text-blue-600" },
  { char: "R", className: "text-blue-600" },
  { char: "O", className: "text-blue-600" },
  { char: "P", className: "text-blue-600" },
];

const EXIT_START_MS = 1040;
const UNMOUNT_MS = 1380;

export default function LandingIntro({ onExitStart, onDone }) {
  const [phase, setPhase] = useState(() =>
    shouldPlayLandingIntro() ? "visible" : "done"
  );

  useEffect(() => {
    if (phase === "done") {
      onDone?.();
      return undefined;
    }

    markLandingIntroPlayed();

    const exitTimer = window.setTimeout(() => {
      setPhase("exiting");
      onExitStart?.();
    }, EXIT_START_MS);

    const unmountTimer = window.setTimeout(() => {
      setPhase("done");
      onDone?.();
    }, UNMOUNT_MS);

    return () => {
      window.clearTimeout(exitTimer);
      window.clearTimeout(unmountTimer);
    };
    // Run once on mount for the initial intro lifecycle
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  if (phase === "done") return null;

  return (
    <div
      className={`hd-intro-overlay ${phase === "exiting" ? "hd-intro-overlay--exit" : ""}`}
      aria-hidden="true"
    >
      <div className="hd-intro-content">
        <div className="hd-intro-wordmark">
          {WORDMARK_LETTERS.map((item, idx) => (
            <span
              key={`${item.char}-${idx}`}
              className={`hd-intro-letter ${item.className}`}
              style={{ "--hd-i": idx }}
            >
              {item.char}
            </span>
          ))}
        </div>

        <div className="hd-intro-track">
          <div className="hd-intro-bar" />
        </div>
      </div>
    </div>
  );
}
