import { useState, useEffect, useCallback } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  ArrowLeft,
  ChevronDown,
  Globe,
  Mail,
} from "lucide-react";
import "../../styles/landing.css";
import WhyHotDropSection from "../../components/common/WhyHotDropSection";
import LandingIntro from "../../components/landing/LandingIntro";
import { shouldPlayLandingIntro } from "../../components/landing/introState";
import RevealSection from "../../components/landing/RevealSection";
import { useAuthStore, useUIStore } from "../../store/useAuthStore";
import { markAsVisited } from "../../utils/visitor";

const NAV_ITEMS = [
  { id: "what-is-hotdrop", label: "About" },
  { id: "how-it-works", label: "How It Works" },
  { id: "features", label: "Features" },
  { id: "faq", label: "FAQ" },
];

const FAQS = [
  {
    q: "What is HotDrop?",
    a: "A platform for developers to publish live, deployed web apps with HTTP reachability checks, detected technology tags, and peer feedback.",
  },
  {
    q: "How is it different from GitHub and LinkedIn?",
    a: "GitHub hosts source code and LinkedIn focuses on career networking. HotDrop focuses on showcasing running web apps; you can link your GitHub profile on your account and share HotDrop links on LinkedIn.",
  },
  {
    q: "How do I publish a project?",
    a: "Create a free account with a unique @handle, select Publish Project, verify your live URL, and submit a title, description, tags, and 1 to 4 screenshots.",
  },
  {
    q: "How does URL verification work?",
    a: (
      <>
        HotDrop sends an SSRF-protected <code className="font-mono text-[0.9em] text-slate-700">HEAD</code> request (falling back to <code className="font-mono text-[0.9em] text-slate-700">GET</code>) and accepts HTTP <code className="font-mono text-[0.9em] tabular-nums text-slate-700">2xx/3xx</code> responses. Links must pass verification before publishing. Private IPs, loopback, and metadata addresses are blocked.
      </>
    ),
  },
  {
    q: "How are technologies detected?",
    a: (
      <>
        The detector checks response headers (such as <code className="font-mono text-[0.9em] text-slate-700">Server</code> and <code className="font-mono text-[0.9em] text-slate-700">X-Powered-By</code>), cookies, the final URL, and initial HTML markup—plus a <code className="font-mono text-[0.9em] tabular-nums text-slate-700">404</code> probe for Spring Boot—to tag supported frameworks, runtimes, UI libraries, and hosting platforms.
      </>
    ),
  },
  {
    q: "What happens if a project goes offline?",
    a: "A scheduled job checks active project URLs again 10 minutes after each previous check finishes. If a link stops responding, its status changes to unreachable and you receive both an in-app notification and an email alert (and another when it recovers).",
  },
  {
    q: "Can I share projects on my resume or portfolio?",
    a: (
      <>
        Yes. Every project gets a public share link (<code className="font-mono text-[0.9em] text-slate-700">/posts/share/...</code>) and a QR code. Anyone with a shared project link can view the URL and open the preview; signing in is required for likes, comments, and feed previews.
      </>
    ),
  },
  {
    q: "Is HotDrop free to use?",
    a: "Yes. Accounts, publishing, reachability checks, and developer analytics are currently free.",
  },
  {
    q: "Can I edit or remove a published project?",
    a: "Yes. You can edit or delete your own projects from your profile. Deleting a project immediately removes the post, its likes, and its comments from public listings.",
  },
];

export default function WhyHotDrop() {
  useEffect(() => {
    markAsVisited();
  }, []);

  const navigate = useNavigate();
  const { isLoggedIn, user } = useAuthStore();
  const { openCreatePost } = useUIStore();
  const [openFaq, setOpenFaq] = useState(null);
  const [activeSection, setActiveSection] = useState("");
  const [heroDelayBase] = useState(() => (shouldPlayLandingIntro() ? 1020 : 0));

  useEffect(() => {
    if (typeof IntersectionObserver === "undefined") return undefined;
    const sectionIds = NAV_ITEMS.map((item) => item.id);
    const elements = sectionIds
      .map((id) => document.getElementById(id))
      .filter(Boolean);
    if (elements.length === 0) return undefined;

    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((entry) => entry.isIntersecting)
          .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top);
        if (visible.length > 0) {
          setActiveSection(visible[0].target.id);
        }
      },
      { rootMargin: "-25% 0px -60% 0px", threshold: 0 }
    );

    elements.forEach((el) => observer.observe(el));
    return () => observer.disconnect();
  }, []);

  const handleAnchorClick = useCallback((e, targetId) => {
    const el = document.getElementById(targetId);
    if (!el) return;
    e.preventDefault();
    const reduceMotion = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    el.scrollIntoView({ behavior: reduceMotion ? "auto" : "smooth", block: "start" });
    setActiveSection(targetId);
    window.history.replaceState(null, "", `#${targetId}`);
  }, []);

  const toggleFaq = (idx) => {
    setOpenFaq((prev) => (prev === idx ? null : idx));
  };

  return (
    <div className="min-h-screen bg-[#f8fafc] font-body antialiased text-[15px] leading-[1.6] text-slate-900">
      <LandingIntro />

      <header className="sticky top-0 z-40 border-b border-slate-200/80 bg-white/95 backdrop-blur-md">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-3 sm:px-6">
          <div className="flex items-center gap-2.5 shrink-0">
            <button
              onClick={() => navigate(-1)}
              type="button"
              className="hd-btn-interactive flex h-8 w-8 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-600 hover:border-slate-300 hover:bg-slate-100 hover:text-slate-900 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
              aria-label="Go back to previous page"
            >
              <ArrowLeft className="h-4 w-4" />
            </button>

            <Link
              to="/"
              className="flex items-center tracking-tight rounded-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 transition-opacity hover:opacity-85"
            >
              <span className="text-lg sm:text-xl font-black uppercase text-orange-500">HOT</span>
              <span className="text-lg sm:text-xl font-black uppercase text-blue-600">DROP</span>
            </Link>
          </div>

          <nav
            className="hidden lg:flex items-center gap-7 text-[13px] font-medium tracking-[-0.005em] text-slate-600"
            aria-label="Page sections"
          >
            {NAV_ITEMS.map((item) => (
              <a
                key={item.id}
                href={`#${item.id}`}
                aria-current={activeSection === item.id ? "true" : undefined}
                onClick={(e) => handleAnchorClick(e, item.id)}
                className="hd-nav-link hover:text-slate-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 rounded-sm"
              >
                {item.label}
              </a>
            ))}
          </nav>

          <div className="flex items-center gap-2 shrink-0">
            <Link
              to={isLoggedIn ? "/" : "/feed"}
              className="hd-btn-interactive hidden sm:inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3.5 py-1.5 text-[13px] font-semibold tracking-[-0.01em] text-slate-700 hover:bg-slate-50 hover:border-slate-300 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
            >
              <span>Explore Projects</span>
            </Link>

            {isLoggedIn ? (
              <button
                type="button"
                onClick={openCreatePost}
                className="hd-btn-interactive inline-flex items-center rounded-lg bg-blue-600 px-3.5 py-1.5 text-[13px] font-semibold tracking-[-0.01em] text-white hover:bg-blue-700 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
              >
                Publish Project
              </button>
            ) : (
              <Link
                to="/signup"
                className="hd-btn-interactive inline-flex items-center rounded-lg bg-blue-600 px-3.5 py-1.5 text-[13px] font-semibold tracking-[-0.01em] text-white hover:bg-blue-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
              >
                Publish Project
              </Link>
            )}
          </div>
        </div>
      </header>

      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <section id="hero" className="py-16 sm:py-24 lg:py-28">
          <div className="mx-auto max-w-3xl text-center space-y-6">
            <h1
              className="hd-hero-item font-display text-[2.125rem] sm:text-[3.25rem] lg:text-[3.5rem] font-bold tracking-[-0.03em] text-slate-900 leading-[1.08] [text-wrap:balance]"
              style={{ "--hd-hero-delay": `${heroDelayBase}ms` }}
            >
              Showcase live software.{" "}
              <br className="hidden sm:block" />
              <span className="text-blue-600">Not just repositories.</span>
            </h1>

            <p
              className="hd-hero-item text-[15px] sm:text-[17px] font-normal tracking-[-0.005em] text-slate-600 leading-[1.65] max-w-[54ch] mx-auto"
              style={{ "--hd-hero-delay": `${heroDelayBase + 80}ms` }}
            >
              Publish deployed web apps with verified HTTP reachability, detected tech-stack tags, and direct feedback from other developers.
            </p>

            <div
              className="hd-hero-item flex flex-col sm:flex-row items-center justify-center gap-3 pt-2"
              style={{ "--hd-hero-delay": `${heroDelayBase + 160}ms` }}
            >
              <Link
                to={isLoggedIn ? "/" : "/feed"}
                className="hd-btn-interactive w-full sm:w-auto inline-flex items-center justify-center gap-2 rounded-lg bg-blue-600 px-5 py-2.5 text-sm font-semibold tracking-[-0.01em] text-white hover:bg-blue-700 hover:shadow-md hover:shadow-blue-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
              >
                <Globe className="h-4 w-4" />
                <span>Explore Projects</span>
              </Link>

              {isLoggedIn ? (
                <button
                  type="button"
                  onClick={openCreatePost}
                  className="hd-btn-interactive w-full sm:w-auto inline-flex items-center justify-center rounded-lg border border-slate-300 bg-white px-5 py-2.5 text-sm font-semibold tracking-[-0.01em] text-slate-800 hover:bg-slate-50 hover:border-slate-400 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-400"
                >
                  Publish Project
                </button>
              ) : (
                <Link
                  to="/signup"
                  className="hd-btn-interactive w-full sm:w-auto inline-flex items-center justify-center rounded-lg border border-slate-300 bg-white px-5 py-2.5 text-sm font-semibold tracking-[-0.01em] text-slate-800 hover:bg-slate-50 hover:border-slate-400 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-400"
                >
                  Publish Project
                </Link>
              )}
            </div>
          </div>
        </section>

        <WhyHotDropSection showCta={false} />

        <RevealSection id="faq" className="scroll-mt-24 border-t border-slate-200 py-14 sm:py-18 space-y-8">
          <div className="max-w-2xl space-y-2">
            <h2 className="font-display text-[1.5rem] sm:text-[1.75rem] font-bold tracking-[-0.025em] leading-[1.2] text-slate-900">
              FAQ
            </h2>
            <p className="text-[14px] sm:text-[15px] leading-[1.6] text-slate-500 max-w-[60ch]">
              Common questions about publishing, verification, and accounts.
            </p>
          </div>

          <div
            className="divide-y divide-slate-100 rounded-xl border border-slate-200 bg-white overflow-hidden"
            role="region"
            aria-label="Frequently Asked Questions"
          >
            {FAQS.map((faq, idx) => {
              const isOpen = openFaq === idx;
              const questionId = `faq-question-${idx}`;
              const answerId = `faq-answer-${idx}`;

              return (
                <div key={faq.q}>
                  <button
                    id={questionId}
                    type="button"
                    aria-expanded={isOpen}
                    aria-controls={answerId}
                    onClick={() => toggleFaq(idx)}
                    className="font-display flex w-full items-center justify-between gap-4 px-5 py-4 text-left text-[14.5px] sm:text-[15px] font-semibold tracking-[-0.01em] leading-[1.45] text-slate-800 hover:text-blue-600 hover:bg-slate-50/70 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-blue-600"
                  >
                    <span>{faq.q}</span>
                    <ChevronDown
                      className={`h-4 w-4 shrink-0 text-slate-400 transition-transform duration-200 ${
                        isOpen ? "rotate-180 text-blue-600" : ""
                      }`}
                    />
                  </button>

                  {isOpen && (
                    <div
                      id={answerId}
                      role="region"
                      aria-labelledby={questionId}
                      className="hd-faq-answer px-5 pb-5 text-[13.5px] sm:text-[14px] font-normal text-slate-600 leading-[1.65] max-w-[70ch]"
                    >
                      {faq.a}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </RevealSection>
      </div>

      <footer className="border-t border-slate-200 bg-white py-12">
        <div className="mx-auto max-w-6xl px-4 sm:px-6 space-y-8">
          <div className="grid gap-8 sm:grid-cols-2 lg:grid-cols-4">
            <div className="space-y-3">
              <Link to="/" className="inline-flex items-center tracking-tight">
                <span className="text-base font-black uppercase text-orange-500">HOT</span>
                <span className="text-base font-black uppercase text-blue-600">DROP</span>
              </Link>
              <p className="text-[13px] text-slate-600 leading-[1.6] max-w-[30ch]">
                Showcase live, deployed web software with reachability checks and peer feedback.
              </p>
              <p className="text-xs text-slate-500 tabular-nums">
                Status checks run 10 minutes after each cycle completes.
              </p>
            </div>

            <div className="space-y-3">
              <h3 className="font-display text-[11px] font-semibold uppercase tracking-[0.07em] text-slate-900">
                Platform
              </h3>
              <ul className="space-y-2.5 text-[13px] font-medium text-slate-600">
                <li><Link to={isLoggedIn ? "/" : "/feed"} className="hover:text-blue-600 transition">Global Feed</Link></li>
                <li><Link to="/search" className="hover:text-blue-600 transition">Search & Filter</Link></li>
                <li><Link to="/analytics" className="hover:text-blue-600 transition">Analytics</Link></li>
                <li><Link to="/why-hotdrop" className="hover:text-blue-600 transition">About HotDrop</Link></li>
              </ul>
            </div>

            <div className="space-y-3">
              <h3 className="font-display text-[11px] font-semibold uppercase tracking-[0.07em] text-slate-900">
                Account
              </h3>
              <ul className="space-y-2.5 text-[13px] font-medium text-slate-600">
                {isLoggedIn ? (
                  <>
                    <li><Link to={`/user/userprofile/${user?.hotdropId || user?.username}`} className="hover:text-blue-600 transition">My Profile</Link></li>
                    <li><Link to="/settings" className="hover:text-blue-600 transition">Account Settings</Link></li>
                  </>
                ) : (
                  <>
                    <li><Link to="/signup" className="hover:text-blue-600 transition">Create Profile</Link></li>
                    <li><Link to="/login" className="hover:text-blue-600 transition">Sign In</Link></li>
                  </>
                )}
                <li><Link to="/contact" className="hover:text-blue-600 transition">Contact Us</Link></li>
              </ul>
            </div>

            <div className="space-y-3">
              <h3 className="font-display text-[11px] font-semibold uppercase tracking-[0.07em] text-slate-900">
                Trust
              </h3>
              <p className="text-[13px] text-slate-600 leading-[1.6]">
                Verification tests HTTP reachability only; it does not confirm domain ownership or internal application health.
              </p>
              <Link
                to="/contact"
                className="inline-flex items-center gap-1.5 text-[13px] font-semibold text-blue-600 hover:underline"
              >
                <Mail className="h-3.5 w-3.5" /> Report an issue
              </Link>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row items-center justify-between gap-2 border-t border-slate-100 pt-6 text-xs text-slate-500">
            <p className="tabular-nums">© {new Date().getFullYear()} HotDrop</p>
            <div className="flex items-center gap-5 font-medium">
              <Link to="/contact" className="hover:text-slate-700 transition">Contact</Link>
              <a
                href="#hero"
                onClick={(e) => handleAnchorClick(e, "hero")}
                className="hover:text-slate-700 transition"
              >
                Back to top
              </a>
            </div>
          </div>
        </div>
      </footer>
    </div>
  );
}
