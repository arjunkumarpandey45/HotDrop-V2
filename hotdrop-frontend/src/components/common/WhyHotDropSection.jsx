import { Link } from "react-router-dom";
import RevealSection from "../landing/RevealSection";
import {
  Activity,
  BarChart3,
  CheckCircle2,
  Clock,
  Cpu,
  Globe,
  Info,
  Laptop,
  Layers,
  Lock,
  MessageSquare,
  Share2,
  Terminal,
  UserPlus,
} from "lucide-react";
import { useAuthStore, useUIStore } from "../../store/useAuthStore";

const HOW_IT_WORKS = [
  {
    step: "01",
    title: "Create a profile",
    description: (
      <>
        Sign up and claim a unique <code className="font-mono text-[0.9em] text-slate-700">@handle</code> for your public developer page.
      </>
    ),
    icon: UserPlus,
  },
  {
    step: "02",
    title: "Verify & submit your project",
    description: "Verify your live URL, then add a title, description, tags, and 1 to 4 screenshots.",
    icon: Laptop,
  },
  {
    step: "03",
    title: "Automated check & tagging",
    description: (
      <>
        HotDrop validates the HTTP response (<code className="font-mono text-[0.9em] tabular-nums text-slate-700">2xx/3xx</code>) and detects supported tech from headers and HTML.
      </>
    ),
    icon: Cpu,
  },
  {
    step: "04",
    title: "Share and collect feedback",
    description: "Publish to the feed, share a project link or QR code, and receive likes and comments.",
    icon: Share2,
  },
];

const CORE_FEATURES = [
  {
    title: "Live project pages",
    desc: "Shareable project pages with 1 to 4 screenshots, descriptions, tech tags, and the live URL.",
    icon: Globe,
  },
  {
    title: "URL reachability checks",
    desc: (
      <>
        Sends a <code className="font-mono text-[0.9em] text-slate-700">HEAD/GET</code> check accepting HTTP <code className="font-mono text-[0.9em] tabular-nums text-slate-700">2xx/3xx</code> responses before a project can be published.
      </>
    ),
    icon: CheckCircle2,
  },
  {
    title: "Periodic status checks",
    desc: "Re-checks active links 10 minutes after each cycle and sends in-app and email alerts on downtime or recovery.",
    icon: Clock,
  },
  {
    title: "Tech-stack detection",
    desc: (
      <>
        Inspects headers, cookies, URLs, and HTML markup (plus a Spring Boot <code className="font-mono text-[0.9em] tabular-nums text-slate-700">404</code> probe) to tag supported stacks.
      </>
    ),
    icon: Layers,
  },
  {
    title: "Developer profiles",
    desc: (
      <>
        One public <code className="font-mono text-[0.9em] text-slate-700">@handle</code> listing your published projects, bio, optional GitHub profile link, and followers.
      </>
    ),
    icon: Terminal,
  },
  {
    title: "Community feedback",
    desc: "Likes, flat comments, follows, and real-time WebSocket notifications (with polling fallback).",
    icon: MessageSquare,
  },
  {
    title: "Analytics dashboard",
    desc: "Calculated stats for total, live, and inactive links, health percentage, likes, comments, and top tags.",
    icon: BarChart3,
  },
  {
    title: "Preview & QR sharing",
    desc: "Sandboxed iframe preview (with Visit Site fallback) plus project share links and QR codes.",
    icon: Share2,
  },
];

const USE_CASES = [
  {
    audience: "Students & job seekers",
    title: "Show working software, not just links",
    desc: "Share a direct project link so recruiters can open your deployed app and see its screenshots and detected stack in one place.",
  },
  {
    audience: "Independent builders",
    title: "Get practical feedback on early builds",
    desc: "Post working MVPs and side projects to collect likes, comments, and status alerts when a deployment goes offline.",
  },
  {
    audience: "Open-source creators",
    title: "Showcase live demos alongside your profile",
    desc: "Publish your deployed project and link your GitHub profile on your developer account so visitors can find both.",
  },
];

const COMPARISONS = [
  {
    platform: "HotDrop",
    role: "Live app showcase",
    focus: "Discovering, sharing, and checking deployed web software",
    liveExperience: "Shared project links, iframe preview (when allowed), reachability status, stack tags",
    relationship: "Highlights the running product alongside your profile",
  },
  {
    platform: "GitHub",
    role: "Code hosting",
    focus: "Source repositories, commit history, pull requests, issues",
    liveExperience: "Requires cloning, installing dependencies, and building locally",
    relationship: "Sign in with GitHub and link your GitHub profile URL on your account",
  },
  {
    platform: "LinkedIn",
    role: "Career networking",
    focus: "Work history, hiring, articles, and professional updates",
    liveExperience: "Built for posts and resumes rather than live testing",
    relationship: "Share your HotDrop project or profile URLs on your profile",
  },
];

const TRUST_ITEMS = [
  {
    title: "Reachability is not domain ownership",
    desc: (
      <>
        Checks confirm a server responds with an HTTP <code className="font-mono text-[0.9em] tabular-nums text-slate-700">2xx</code> or <code className="font-mono text-[0.9em] tabular-nums text-slate-700">3xx</code> status code. They do not verify domain registration, authorship, or copyright.
      </>
    ),
    icon: Info,
  },
  {
    title: "HTTP status is not full app health",
    desc: "A responding URL does not guarantee that database queries, external APIs, or authenticated flows inside the app are free of bugs.",
    icon: Activity,
  },
  {
    title: "Periodic checks, not continuous monitoring",
    desc: "A scheduled job runs again 10 minutes after the previous check finishes—not continuously in real time.",
    icon: Clock,
  },
  {
    title: "SSRF-protected outbound requests",
    desc: "Verification requests use DNS validation and connection-layer IP pinning that block private networks, loopback, and cloud metadata addresses.",
    icon: Lock,
  },
];

export default function WhyHotDropSection({ showCta = false }) {
  const { isLoggedIn } = useAuthStore();
  const { openCreatePost } = useUIStore();

  return (
    <div className="space-y-16 sm:space-y-20">
      <RevealSection id="what-is-hotdrop" className="scroll-mt-24 border-t border-slate-200 pt-14 sm:pt-18">
        <div className="grid gap-6 lg:grid-cols-12 lg:gap-10 items-start">
          <div className="min-w-0 lg:col-span-4 space-y-2">
            <h2 className="font-display text-[1.5rem] sm:text-[1.75rem] font-bold tracking-[-0.025em] leading-[1.2] text-slate-900">
              What is HotDrop?
            </h2>
          </div>
          <div className="min-w-0 lg:col-span-8 space-y-4 text-[15px] font-normal text-slate-600 leading-[1.7] max-w-[65ch]">
            <p>
              HotDrop is a directory and community feed for deployed web applications. Instead of burying working apps inside repository folders or static screenshots, you publish the live URL with screenshots, description, and detected technology tags.
            </p>
            <p>
              Anyone with a shared project link can open the project page and check its current reachability status; signed-in users can also browse full feed previews, like, comment, and follow builders.
            </p>
          </div>
        </div>
      </RevealSection>

      <RevealSection id="how-it-works" className="scroll-mt-24 border-t border-slate-200 pt-14 sm:pt-18 space-y-8">
        <div className="max-w-2xl space-y-2">
          <h2 className="font-display text-[1.5rem] sm:text-[1.75rem] font-bold tracking-[-0.025em] leading-[1.2] text-slate-900">
            How it works
          </h2>
          <p className="text-[14px] sm:text-[15px] leading-[1.6] text-slate-500 max-w-[60ch]">
            Four steps from a deployed URL to a shareable project page.
          </p>
        </div>

        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {HOW_IT_WORKS.map((item, idx) => {
            const Icon = item.icon;
            return (
              <div
                key={item.step}
                style={{ "--hd-idx": idx }}
                className="hd-stagger-item hd-card-interactive rounded-xl border border-slate-200 bg-white p-5 flex flex-col gap-3.5"
              >
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-medium tracking-[0.04em] tabular-nums text-slate-400">
                    {item.step}
                  </span>
                  <Icon className="h-4 w-4 text-slate-500" />
                </div>
                <div className="space-y-1.5">
                  <h3 className="font-display text-[15px] font-semibold tracking-[-0.015em] leading-[1.35] text-slate-900">
                    {item.title}
                  </h3>
                  <p className="text-[13.5px] font-normal text-slate-600 leading-[1.6]">
                    {item.description}
                  </p>
                </div>
              </div>
            );
          })}
        </div>
      </RevealSection>

      <RevealSection id="features" className="scroll-mt-24 border-t border-slate-200 pt-14 sm:pt-18 space-y-8">
        <div className="max-w-2xl space-y-2">
          <h2 className="font-display text-[1.5rem] sm:text-[1.75rem] font-bold tracking-[-0.025em] leading-[1.2] text-slate-900">
            Core features
          </h2>
          <p className="text-[14px] sm:text-[15px] leading-[1.6] text-slate-500 max-w-[60ch]">
            Built around publishing, checking, and sharing running web apps.
          </p>
        </div>

        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {CORE_FEATURES.map((feat, idx) => {
            const Icon = feat.icon;
            return (
              <div
                key={feat.title}
                style={{ "--hd-idx": idx }}
                className="hd-stagger-item hd-card-interactive rounded-xl border border-slate-200 bg-white p-5 space-y-3"
              >
                <div className="flex h-8 w-8 items-center justify-center rounded-lg border border-slate-200 bg-slate-50 text-blue-600">
                  <Icon className="h-4 w-4" />
                </div>
                <div className="space-y-1.5">
                  <h3 className="font-display text-[15px] font-semibold tracking-[-0.015em] leading-[1.35] text-slate-900">
                    {feat.title}
                  </h3>
                  <p className="text-[13.5px] font-normal text-slate-600 leading-[1.6]">
                    {feat.desc}
                  </p>
                </div>
              </div>
            );
          })}
        </div>
      </RevealSection>

      <RevealSection id="use-cases" className="scroll-mt-24 border-t border-slate-200 pt-14 sm:pt-18 space-y-8">
        <div className="max-w-2xl space-y-2">
          <h2 className="font-display text-[1.5rem] sm:text-[1.75rem] font-bold tracking-[-0.025em] leading-[1.2] text-slate-900">
            Why HotDrop
          </h2>
          <p className="text-[14px] sm:text-[15px] leading-[1.6] text-slate-500 max-w-[60ch]">
            Practical use cases for developers sharing deployed work.
          </p>
        </div>

        <div className="grid gap-4 md:grid-cols-3">
          {USE_CASES.map((uc, idx) => (
            <div
              key={uc.audience}
              style={{ "--hd-idx": idx }}
              className="hd-stagger-item hd-card-interactive rounded-xl border border-slate-200 bg-white p-5 space-y-2"
            >
              <span className="block text-[11px] font-semibold uppercase tracking-[0.06em] text-blue-600">
                {uc.audience}
              </span>
              <h3 className="font-display text-[15px] font-semibold tracking-[-0.015em] leading-[1.35] text-slate-900">
                {uc.title}
              </h3>
              <p className="text-[13.5px] font-normal text-slate-600 leading-[1.6]">
                {uc.desc}
              </p>
            </div>
          ))}
        </div>
      </RevealSection>

      <RevealSection id="comparison" className="scroll-mt-24 border-t border-slate-200 pt-14 sm:pt-18 space-y-6">
        <div className="max-w-2xl space-y-2">
          <h2 className="font-display text-[1.5rem] sm:text-[1.75rem] font-bold tracking-[-0.025em] leading-[1.2] text-slate-900 [text-wrap:balance]">
            How it fits with GitHub and LinkedIn
          </h2>
          <p className="text-[14px] sm:text-[15px] leading-[1.6] text-slate-500 max-w-[60ch]">
            HotDrop complements existing developer tools rather than replacing them.
          </p>
        </div>

        <div className="w-full min-w-0 overflow-x-auto rounded-xl border border-slate-200 bg-white">
          <table className="w-full min-w-[640px] border-collapse text-left">
            <thead>
              <tr className="border-b border-slate-200 bg-slate-50 text-[11px] font-semibold uppercase tracking-[0.06em] text-slate-500">
                <th className="px-4 py-3">Platform</th>
                <th className="px-4 py-3">Role</th>
                <th className="px-4 py-3">Primary focus</th>
                <th className="px-4 py-3">Live testing</th>
                <th className="px-4 py-3">Relationship</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 text-[13px] leading-[1.55]">
              {COMPARISONS.map((row) => {
                const isHotDrop = row.platform === "HotDrop";
                return (
                  <tr
                    key={row.platform}
                    className={`transition-colors ${
                      isHotDrop ? "bg-blue-50/40" : "bg-white hover:bg-slate-50/70"
                    }`}
                  >
                    <td className="px-4 py-3.5 font-display text-[13.5px] font-semibold tracking-[-0.01em] text-slate-900 whitespace-nowrap">
                      <span className={isHotDrop ? "text-blue-600" : ""}>
                        {row.platform}
                      </span>
                    </td>
                    <td className="px-4 py-3.5 font-medium text-slate-700 whitespace-nowrap">
                      {row.role}
                    </td>
                    <td className="px-4 py-3.5 text-slate-600">
                      {row.focus}
                    </td>
                    <td className="px-4 py-3.5 text-slate-600">
                      {row.liveExperience}
                    </td>
                    <td className="px-4 py-3.5 text-slate-600">
                      {row.relationship}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </RevealSection>

      <RevealSection id="verification" className="scroll-mt-24 border-t border-slate-200 pt-14 sm:pt-18 space-y-6">
        <div className="max-w-2xl space-y-2">
          <h2 className="font-display text-[1.5rem] sm:text-[1.75rem] font-bold tracking-[-0.025em] leading-[1.2] text-slate-900">
            Trust & verification
          </h2>
          <p className="text-[14px] sm:text-[15px] leading-[1.6] text-slate-500 max-w-[60ch]">
            What HotDrop checks, how requests are secured, and what those checks do not guarantee.
          </p>
        </div>

        <div className="grid gap-4 md:grid-cols-2">
          {TRUST_ITEMS.map((item, idx) => {
            const Icon = item.icon;
            return (
              <div
                key={item.title}
                style={{ "--hd-idx": idx }}
                className="hd-stagger-item hd-card-interactive rounded-xl border border-slate-200 bg-white p-5 flex items-start gap-3"
              >
                <Icon className="h-4 w-4 text-slate-500 shrink-0 mt-1" />
                <div className="space-y-1.5">
                  <h3 className="font-display text-[15px] font-semibold tracking-[-0.015em] leading-[1.35] text-slate-900">
                    {item.title}
                  </h3>
                  <p className="text-[13.5px] font-normal text-slate-600 leading-[1.6]">
                    {item.desc}
                  </p>
                </div>
              </div>
            );
          })}
        </div>
      </RevealSection>

      {showCta && (
        <section className="rounded-xl border border-slate-200 bg-white p-6 sm:p-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
          <div className="space-y-1">
            <h2 className="font-display text-lg font-bold tracking-[-0.02em] text-slate-900">
              Publish your next project
            </h2>
            <p className="text-[13.5px] text-slate-600 leading-[1.55]">
              Share a deployed URL with the HotDrop community.
            </p>
          </div>
          <div className="flex items-center gap-2.5 shrink-0">
            <Link
              to={isLoggedIn ? "/" : "/feed"}
              className="rounded-lg border border-slate-200 bg-white px-4 py-2 text-[13px] font-semibold tracking-[-0.01em] text-slate-700 hover:bg-slate-50 transition"
            >
              Explore Projects
            </Link>
            {isLoggedIn ? (
              <button
                type="button"
                onClick={openCreatePost}
                className="rounded-lg bg-blue-600 px-4 py-2 text-[13px] font-semibold tracking-[-0.01em] text-white hover:bg-blue-700 transition cursor-pointer"
              >
                Publish Project
              </button>
            ) : (
              <Link
                to="/signup"
                className="rounded-lg bg-blue-600 px-4 py-2 text-[13px] font-semibold tracking-[-0.01em] text-white hover:bg-blue-700 transition"
              >
                Publish Project
              </Link>
            )}
          </div>
        </section>
      )}
    </div>
  );
}
