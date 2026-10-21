import { useState, useEffect } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  ArrowLeft,
  Mail,
  ChevronDown,
  HelpCircle,
  Globe,
  Rocket,
  Code2,
  Terminal,
  ExternalLink,
  Heart,
  MessageSquare,
  Flame,
} from "lucide-react";
import WhyHotDropSection from "../../components/common/WhyHotDropSection";
import { useAuthStore, useUIStore } from "../../store/useAuthStore";
import { markAsVisited } from "../../utils/visitor";

const FAQS = [
  {
    q: "What is HotDrop?",
    a: "HotDrop is a community platform built for developers to showcase live, deployed software applications. Instead of only sharing static repository links or local screenshots, builders can publish working web apps, verify deployment reachability, highlight auto-detected technologies, and receive technical feedback from fellow developers.",
  },
  {
    q: "How is HotDrop different from GitHub and LinkedIn?",
    a: "GitHub is the essential foundation for source code hosting, version control, and pull requests. LinkedIn focuses on corporate networking and professional career identity. HotDrop is dedicated to the live execution layer: discovering, testing, and verifying running web software. HotDrop complements both platforms by allowing you to link your source repository to a live, testable showcase.",
  },
  {
    q: "How do I publish a project?",
    a: "Once you create a free developer account and choose your unique @handle, click 'Drop Project'. Enter your project's title, description, live deployment URL, optional GitHub repository link, and screenshots. HotDrop validates that the URL is reachable, detects your technology stack, and publishes the project to the Global Feed.",
  },
  {
    q: "How does link verification work?",
    a: "When you submit a project URL, HotDrop makes a secure outbound HTTP request to verify that the destination server responds with an active HTTP status (such as 200 OK). This ensures that broken links or offline servers are not broadcast on the feed. Outbound requests are protected by connection-layer SSRF defenses to prevent access to private IP ranges and internal network resources.",
  },
  {
    q: "How does technology-stack detection work?",
    a: "When HotDrop visits your live application, its automated detector inspects response headers (such as 'Server' and 'X-Powered-By') and scans the initial HTML document for distinctive script tags, meta signatures, and framework footprints. It automatically tags supported technologies like React, Next.js, Spring Boot, TailwindCSS, Docker, and more.",
  },
  {
    q: "Is HotDrop free to use?",
    a: "Yes. HotDrop is currently free for developers. You can register an account, claim your unique @handle, publish project drops, use automated reachability verification, and monitor project health with developer analytics at no charge.",
  },
  {
    q: "Can I share my projects with recruiters?",
    a: "Yes. Every project drop receives a dedicated, publicly accessible share URL and a generated QR code. You can include this link directly on your resume, portfolio website, or social profiles, allowing hiring managers and technical interviewers to interact with your live software in one click without setup steps.",
  },
  {
    q: "What happens when a project becomes unavailable?",
    a: "HotDrop runs a periodic background tracking service that checks active project links every 10 minutes. If a previously reachable application stops responding, its status is updated to unreachable, and HotDrop automatically sends you an in-app alert and email notification so you can resolve the issue with your hosting provider.",
  },
  {
    q: "How can I control or remove my published content?",
    a: "You retain complete control over your content. You can delete any of your published project drops at any time directly from your developer profile page or project menu. Deletion immediately removes the project, its images, and its comments from the Global Feed, search results, and public index.",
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

  const toggleFaq = (idx) => {
    setOpenFaq((prev) => (prev === idx ? null : idx));
  };

  return (
    <div className="min-h-screen bg-gradient-to-b from-slate-50 via-white to-slate-50 font-sans pb-16 selection:bg-blue-100 selection:text-blue-900">
      {/* Top Header Bar */}
      <header className="sticky top-0 z-40 border-b border-slate-200/80 bg-white/90 backdrop-blur-xl">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-3 sm:px-6">
          <div className="flex items-center gap-3">
            <button
              onClick={() => navigate(-1)}
              type="button"
              className="group flex h-9 w-9 items-center justify-center rounded-xl border border-slate-200 bg-white text-slate-600 shadow-2xs transition-all hover:border-slate-300 hover:bg-slate-100 hover:text-slate-900 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
              aria-label="Go back to previous page"
            >
              <ArrowLeft className="h-4 w-4 transition-transform group-hover:-translate-x-0.5" />
            </button>

            <Link to="/" className="flex items-center tracking-tight transition active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 rounded-lg">
              <span className="text-xl font-black uppercase text-orange-500">HOT</span>
              <span className="text-xl font-black uppercase text-blue-600">DROP</span>
            </Link>

            <span className="hidden md:inline-block text-[11px] font-bold text-slate-400 border-l border-slate-200 pl-3 uppercase tracking-wider">
              The Platform for Builders
            </span>
          </div>

          {/* Quick Anchor Links */}
          <nav className="hidden lg:flex items-center gap-6 text-xs font-bold text-slate-600" aria-label="Page Sections">
            <a href="#what-is-hotdrop" className="hover:text-blue-600 transition">What Is HotDrop</a>
            <a href="#how-it-works" className="hover:text-blue-600 transition">How It Works</a>
            <a href="#features" className="hover:text-blue-600 transition">Features</a>
            <a href="#comparison" className="hover:text-blue-600 transition">Comparison</a>
            <a href="#faq" className="hover:text-blue-600 transition">FAQ</a>
          </nav>

          <div className="flex items-center gap-2.5">
            <Link
              to={isLoggedIn ? "/" : "/feed"}
              className="hidden sm:inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-bold text-slate-700 shadow-2xs transition hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
            >
              <Globe className="h-3.5 w-3.5 text-slate-500" />
              <span>Explore Projects</span>
            </Link>

            {isLoggedIn ? (
              <button
                type="button"
                onClick={openCreatePost}
                className="inline-flex items-center gap-1.5 rounded-xl bg-gradient-to-r from-blue-600 to-indigo-600 px-3.5 py-1.5 text-xs font-bold text-white shadow-sm shadow-blue-500/20 transition hover:brightness-105 active:scale-95 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
              >
                <span>Drop Project</span>
              </button>
            ) : (
              <Link
                to="/signup"
                className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-3.5 py-1.5 text-xs font-bold text-white shadow-2xs transition hover:bg-slate-800 active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
              >
                <span>Create Profile</span>
              </Link>
            )}
          </div>
        </div>
      </header>

      {/* Main Content Container */}
      <main className="mx-auto max-w-6xl px-4 pt-8 sm:px-6 sm:pt-14 space-y-20 sm:space-y-28">
        
        {/* SECTION A: Hero Section */}
        <section id="hero" className="text-center space-y-6 sm:space-y-8">
          <div className="inline-flex items-center gap-2 rounded-full border border-orange-200 bg-orange-50 px-3.5 py-1 text-xs font-bold text-orange-700 shadow-2xs">
            <Flame className="h-3.5 w-3.5 text-orange-500 fill-orange-500" />
            <span>The Platform for Builders</span>
          </div>

          <div className="max-w-3xl mx-auto space-y-4">
            <h1 className="text-3xl font-black tracking-tight text-slate-900 sm:text-5xl lg:text-6xl leading-[1.12]">
              Showcase Live Software.{" "}
              <span className="bg-gradient-to-r from-blue-600 via-indigo-600 to-purple-600 bg-clip-text text-transparent">
                Not Just Repositories.
              </span>
            </h1>

            <p className="text-sm text-slate-600 sm:text-base font-medium leading-relaxed max-w-2xl mx-auto">
              HotDrop is where developers publish deployed web applications, verify deployment reachability, highlight auto-detected tech stacks, and receive authentic feedback from other builders.
            </p>
          </div>

          <div className="flex flex-col sm:flex-row items-center justify-center gap-3 pt-2">
            <Link
              to={isLoggedIn ? "/" : "/feed"}
              className="w-full sm:w-auto inline-flex items-center justify-center gap-2 rounded-2xl bg-gradient-to-r from-blue-600 via-blue-500 to-indigo-600 px-6 py-3.5 text-sm font-bold text-white shadow-lg shadow-blue-500/25 transition-all hover:scale-[1.02] active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600"
            >
              <Globe className="h-4 w-4" />
              <span>Explore Projects</span>
            </Link>

            {isLoggedIn ? (
              <button
                type="button"
                onClick={openCreatePost}
                className="w-full sm:w-auto inline-flex items-center justify-center gap-2 rounded-2xl border border-slate-300 bg-white px-6 py-3.5 text-sm font-bold text-slate-800 shadow-2xs transition-all hover:bg-slate-50 hover:scale-[1.02] active:scale-95 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-400"
              >
                <Rocket className="h-4 w-4 text-orange-500" />
                <span>Publish a Project</span>
              </button>
            ) : (
              <Link
                to="/signup"
                className="w-full sm:w-auto inline-flex items-center justify-center gap-2 rounded-2xl border border-slate-300 bg-white px-6 py-3.5 text-sm font-bold text-slate-800 shadow-2xs transition-all hover:bg-slate-50 hover:scale-[1.02] active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-400"
              >
                <Terminal className="h-4 w-4 text-blue-600" />
                <span>Create Your Profile</span>
              </Link>
            )}
          </div>

          {/* Authentic HotDrop Card Preview Mockup */}
          <div className="pt-6 max-w-xl mx-auto">
            <div className="rounded-3xl border border-slate-200/90 bg-white p-5 sm:p-6 shadow-xl shadow-slate-200/50 text-left space-y-4">
              <div className="flex items-center justify-between border-b border-slate-100 pb-3">
                <div className="flex items-center gap-3">
                  <div className="h-9 w-9 rounded-full bg-gradient-to-tr from-blue-600 to-indigo-500 flex items-center justify-center text-white font-bold text-xs ring-2 ring-slate-100">
                    AD
                  </div>
                  <div>
                    <div className="flex items-center gap-1.5">
                      <span className="text-xs font-black text-slate-900">Alex Developer</span>
                      <span className="text-[11px] font-semibold text-slate-400">@alexbuilder</span>
                    </div>
                    <span className="text-[10px] text-slate-400 font-medium">Checked 4m ago</span>
                  </div>
                </div>

                <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 border border-emerald-200 px-2.5 py-0.5 text-[10px] font-bold text-emerald-700">
                  <span className="h-1.5 w-1.5 rounded-full bg-emerald-500 animate-pulse" />
                  <span>Reachable (HTTP 200)</span>
                </span>
              </div>

              <div>
                <h4 className="text-base font-black text-slate-900">
                  DevPulse — Real-Time API Monitor & Latency Dashboard
                </h4>
                <p className="mt-1 text-xs text-slate-600 leading-relaxed font-medium">
                  Lightweight monitoring suite that pings production endpoints and logs latency trends with automated threshold notifications.
                </p>
              </div>

              {/* Detected Tech Stack Tags */}
              <div className="flex flex-wrap gap-1.5 pt-1">
                <span className="inline-flex items-center gap-1 rounded-lg bg-blue-50 border border-blue-200 px-2 py-0.5 text-[10px] font-bold text-blue-700">
                  <Code2 className="h-3 w-3" /> React
                </span>
                <span className="inline-flex items-center gap-1 rounded-lg bg-emerald-50 border border-emerald-200 px-2 py-0.5 text-[10px] font-bold text-emerald-700">
                  Spring Boot
                </span>
                <span className="inline-flex items-center gap-1 rounded-lg bg-indigo-50 border border-indigo-200 px-2 py-0.5 text-[10px] font-bold text-indigo-700">
                  PostgreSQL
                </span>
                <span className="inline-flex items-center gap-1 rounded-lg bg-cyan-50 border border-cyan-200 px-2 py-0.5 text-[10px] font-bold text-cyan-700">
                  TailwindCSS
                </span>
              </div>

              <div className="flex items-center justify-between border-t border-slate-100 pt-3 text-xs font-bold text-slate-500">
                <div className="flex items-center gap-4">
                  <span className="flex items-center gap-1 hover:text-rose-500 transition cursor-pointer">
                    <Heart className="h-3.5 w-3.5 text-rose-500 fill-rose-500/20" /> 28
                  </span>
                  <span className="flex items-center gap-1 hover:text-blue-600 transition cursor-pointer">
                    <MessageSquare className="h-3.5 w-3.5" /> 6
                  </span>
                </div>

                <div className="flex items-center gap-2">
                  <span className="inline-flex items-center gap-1 text-[11px] text-blue-600 hover:underline font-bold cursor-pointer">
                    <ExternalLink className="h-3 w-3" /> Live Demo
                  </span>
                </div>
              </div>
            </div>
            <p className="mt-2 text-[11px] text-slate-400 font-medium text-center">
              Actual representation of a verified project drop on HotDrop
            </p>
          </div>
        </section>

        {/* SECTIONS B through G, plus Final CTA Section (from WhyHotDropSection) */}
        <WhyHotDropSection showCta={true} />

        {/* SECTION H: Frequently Asked Questions (FAQ) */}
        <section id="faq" className="rounded-3xl border border-slate-200/90 bg-white p-6 sm:p-10 shadow-sm space-y-8">
          <div className="text-center max-w-xl mx-auto space-y-2">
            <div className="inline-flex items-center gap-1.5 rounded-full bg-blue-50 border border-blue-200 px-3 py-0.5 text-[11px] font-bold text-blue-700">
              <HelpCircle className="h-3.5 w-3.5 text-blue-600" />
              <span>Questions & Answers</span>
            </div>
            <h2 className="text-2xl font-black text-slate-900 sm:text-3xl tracking-tight">
              Frequently Asked Questions
            </h2>
            <p className="text-xs sm:text-sm text-slate-500 font-medium">
              Everything you need to know about publishing, verification, and sharing on HotDrop.
            </p>
          </div>

          <div className="max-w-3xl mx-auto space-y-3" role="region" aria-label="Frequently Asked Questions Accordion">
            {FAQS.map((faq, idx) => {
              const isOpen = openFaq === idx;
              const questionId = `faq-question-${idx}`;
              const answerId = `faq-answer-${idx}`;

              return (
                <div
                  key={idx}
                  className="rounded-2xl border border-slate-200/80 bg-slate-50/50 transition-all overflow-hidden"
                >
                  <button
                    id={questionId}
                    type="button"
                    aria-expanded={isOpen}
                    aria-controls={answerId}
                    onClick={() => toggleFaq(idx)}
                    className="flex w-full items-center justify-between p-4 sm:p-5 text-left font-bold text-xs sm:text-sm text-slate-800 hover:text-blue-600 transition cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 focus-visible:ring-offset-2"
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
                      className="px-4 pb-4 sm:px-5 sm:pb-5 text-xs text-slate-600 leading-relaxed font-medium border-t border-slate-100 pt-3"
                    >
                      {faq.a}
                    </div>
                  )}
                </div>
              );
            })}
          </div>

          {/* Need help footer note */}
          <div className="text-center border-t border-slate-100 pt-6">
            <p className="text-xs text-slate-500 font-medium">
              Have a specific question not covered here?{" "}
              <Link to="/contact" className="font-bold text-blue-600 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 rounded">
                Contact our support team
              </Link>
            </p>
          </div>
        </section>

      </main>

      {/* SECTION J: Production-Ready Developer Footer */}
      <footer className="mt-20 border-t border-slate-200/90 bg-white pt-12 pb-8">
        <div className="mx-auto max-w-6xl px-4 sm:px-6 space-y-10">
          <div className="grid gap-8 sm:grid-cols-2 lg:grid-cols-4">
            {/* Column 1: Brand & Tagline */}
            <div className="space-y-3">
              <Link to="/" className="flex items-center tracking-tight">
                <span className="text-lg font-black uppercase text-orange-500">HOT</span>
                <span className="text-lg font-black uppercase text-blue-600">DROP</span>
              </Link>
              <p className="text-xs text-slate-500 font-medium leading-relaxed">
                The platform for builders to showcase live, deployed software applications, verify reachability, and connect with other engineers.
              </p>
              <div className="pt-1">
                <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-100 px-2.5 py-1 text-[10px] font-bold text-slate-600 border border-slate-200">
                  <span className="h-1.5 w-1.5 rounded-full bg-emerald-500" />
                  <span>Periodic Checks Active (10m)</span>
                </span>
              </div>
            </div>

            {/* Column 2: Platform Links */}
            <div className="space-y-2.5">
              <h4 className="text-xs font-black uppercase tracking-wider text-slate-900">Platform</h4>
              <ul className="space-y-2 text-xs font-semibold text-slate-600">
                <li><Link to={isLoggedIn ? "/" : "/feed"} className="hover:text-blue-600 transition">Global Feed</Link></li>
                <li><Link to="/search" className="hover:text-blue-600 transition">Search & Filter</Link></li>
                <li><Link to="/why-hotdrop" className="hover:text-blue-600 transition">Why HotDrop?</Link></li>
                <li><Link to="/analytics" className="hover:text-blue-600 transition">Developer Analytics</Link></li>
              </ul>
            </div>

            {/* Column 3: Account & Support */}
            <div className="space-y-2.5">
              <h4 className="text-xs font-black uppercase tracking-wider text-slate-900">Developer Account</h4>
              <ul className="space-y-2 text-xs font-semibold text-slate-600">
                {isLoggedIn ? (
                  <>
                    <li><Link to={`/user/userprofile/${user?.hotdropId || user?.username}`} className="hover:text-blue-600 transition">My Public Profile</Link></li>
                    <li><Link to="/settings" className="hover:text-blue-600 transition">Account Settings</Link></li>
                  </>
                ) : (
                  <>
                    <li><Link to="/signup" className="hover:text-blue-600 transition">Create Your Profile</Link></li>
                    <li><Link to="/login" className="hover:text-blue-600 transition">Sign In</Link></li>
                  </>
                )}
                <li><Link to="/contact" className="hover:text-blue-600 transition">Contact & Feedback</Link></li>
              </ul>
            </div>

            {/* Column 4: Trust & Transparency */}
            <div className="space-y-2.5">
              <h4 className="text-xs font-black uppercase tracking-wider text-slate-900">Trust & Transparency</h4>
              <p className="text-[11px] text-slate-500 font-medium leading-relaxed">
                Project verification tests server reachability via HTTP response status. It does not verify domain ownership or guarantee absence of internal application bugs.
              </p>
              <div className="pt-1">
                <Link to="/contact" className="inline-flex items-center gap-1 text-[11px] font-bold text-blue-600 hover:underline">
                  <Mail className="h-3 w-3" /> Report an Issue
                </Link>
              </div>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row items-center justify-between border-t border-slate-100 pt-6 text-xs text-slate-400 font-medium gap-3">
            <p>© {new Date().getFullYear()} HotDrop. Built for developers.</p>
            <div className="flex items-center gap-4">
              <Link to="/why-hotdrop" className="hover:text-slate-600 transition">About</Link>
              <Link to="/contact" className="hover:text-slate-600 transition">Contact Us</Link>
              <a href="#hero" className="hover:text-slate-600 transition">Back to Top ↑</a>
            </div>
          </div>
        </div>
      </footer>
    </div>
  );
}
