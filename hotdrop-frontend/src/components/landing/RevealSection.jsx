import { useEffect, useRef, useState } from "react";

export default function RevealSection({
  id,
  className = "",
  children,
}) {
  const sectionRef = useRef(null);
  const [isVisible, setIsVisible] = useState(() => {
    if (typeof window === "undefined") return true;
    if (window.matchMedia?.("(prefers-reduced-motion: reduce)").matches) {
      return true;
    }
    return typeof IntersectionObserver === "undefined";
  });

  useEffect(() => {
    if (isVisible) return undefined;
    const node = sectionRef.current;
    if (!node) return undefined;

    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          setIsVisible(true);
          observer.disconnect();
        }
      },
      { threshold: 0.08, rootMargin: "0px 0px -36px 0px" }
    );

    observer.observe(node);
    return () => observer.disconnect();
  }, [isVisible]);

  return (
    <section
      ref={sectionRef}
      id={id}
      className={`hd-reveal ${isVisible ? "is-visible" : ""} ${className}`}
    >
      {children}
    </section>
  );
}
