import { Link } from "react-router-dom";
import {
  Flame,
  Rocket,
  Activity,
  Sparkles,
  TrendingUp,
  ShieldCheck,
  CheckCircle2,
  Cpu,
  Globe,
  Users,
  Share2,
  Layers,
  MessageSquare,
  BarChart3,
  Lock,
  Clock,
  Terminal,
  Laptop,
  Info,
} from "lucide-react";
import { useAuthStore, useUIStore } from "../../store/useAuthStore";

export default function WhyHotDropSection({ showCta = true }) {
  const { isLoggedIn } = useAuthStore();
  const { openCreatePost } = useUIStore();

  const PILLARS = [
    {
      badge: "What is HotDrop?",
      title: "The Live Builder Launchpad",
      subtitle: "Beyond code repositories — showcase living, deployed software.",
      icon: Rocket,
      iconBg: "bg-blue-50 text-blue-600 border-blue-200",
      gradient: "from-blue-600 via-indigo-600 to-cyan-500",
      accentBorder: "hover:border-blue-300",
      points: [
        "Traditional resumes and repository links often get skimmed. HotDrop gives builders a dedicated stage to present live, functional web applications.",
        "Allow visitors, peers, and recruiters to test user flows in real time without needing to clone repositories, configure environment files, or resolve dependencies.",
        "Link your live deployment directly to your optional GitHub repository so viewers can experience the product and inspect the source code in one place.",
      ],
    },
    {
      badge: "What Does It Do?",
      title: "Automated Reachability & Stack Detection",
      subtitle: "Automated URL reachability checks and technology identification.",
      icon: Activity,
      iconBg: "bg-purple-50 text-purple-600 border-purple-200",
      gradient: "from-purple-600 via-indigo-600 to-blue-600",
      accentBorder: "hover:border-purple-300",
      points: [
        "Pre-Publish Verification: Checks that submitted project URLs answer with active HTTP status codes before appearing on the public feed.",
        "Periodic Status Monitoring: A background scheduler checks active links every 10 minutes and notifies you via email and in-app alerts if your deployment stops responding.",
        "Automated Tech-Stack Detection: Analyzes response headers (Server, X-Powered-By) and HTML DOM signatures to automatically detect frameworks like React, Spring Boot, Next.js, TailwindCSS, and Docker.",
      ],
    },
    {
      badge: "What are the Practical Benefits?",
      title: "Authentic Proof of Execution & Feedback",
      subtitle: "Gain peer insights and present tangible evidence of shipped software.",
      icon: TrendingUp,
      iconBg: "bg-emerald-50 text-emerald-600 border-emerald-200",
      gradient: "from-emerald-600 via-teal-600 to-blue-600",
      accentBorder: "hover:border-emerald-300",
      points: [
        "Proof of Delivery: Demonstrate that your software actually runs in a production environment (Vercel, Render, AWS, Docker), proving end-to-end execution.",
        "Constructive Peer Reviews: Receive technical suggestions, UI/UX feedback, and bug reports from fellow engineers building with similar technology stacks.",
        "Developer Analytics: Track engagement metrics including live vs. unreachable project health ratios, like counts, comments, and top technologies used.",
      ],
    },
    {
      badge: "Why Join the Community?",
      title: "Built by Developers, for Developers",
      subtitle: "A focused space dedicated to software craft and production delivery.",
      icon: Users,
      iconBg: "bg-orange-50 text-orange-600 border-orange-200",
      gradient: "from-orange-500 via-rose-500 to-pink-500",
      accentBorder: "hover:border-orange-300",
      points: [
        "Claim Your Developer Handle: Secure your unique @handle to establish a unified digital portfolio for all your current and future software drops.",
        "Shareable Project Pages & QR Codes: Every project drop has a dedicated link and auto-generated QR code designed for sharing in portfolios, resumes, and technical threads.",
        "Free for Builders: HotDrop is currently free for developers to publish projects, verify links, and access analytics with no hidden showcase paywalls.",
      ],
    },
  ];

  const HOW_IT_WORKS = [
    {
      step: "01",
      title: "Create Your Profile",
      description: "Sign up in seconds, claim your unique @handle, and set up your public developer profile.",
      icon: Users,
      color: "from-blue-500 to-indigo-600",
    },
    {
      step: "02",
      title: "Publish Your Live Project",
      description: "Submit your live deployment URL, project overview, optional GitHub repo, and screenshots.",
      icon: Laptop,
      color: "from-indigo-500 to-purple-600",
    },
    {
      step: "03",
      title: "Automated Reachability & Stack Check",
      description: "HotDrop verifies the HTTP response status securely and inspects DOM/headers to detect supported tech stacks.",
      icon: Cpu,
      color: "from-purple-500 to-pink-600",
    },
    {
      step: "04",
      title: "Share & Engage with Builders",
      description: "Share your dedicated project page or QR code, track periodic uptime status, and receive feedback from peers.",
      icon: Sparkles,
      color: "from-orange-500 to-rose-600",
    },
  ];

  const KEY_FEATURES = [
    {
      title: "Live Project Showcases",
      desc: "Dedicated, shareable project pages featuring live action buttons, project descriptions, and responsive screenshots.",
      icon: Globe,
      tag: "Live Showcase",
    },
    {
      title: "Automated Reachability Checks",
      desc: "SSRF-protected connection checks verify that submitted URLs return active HTTP status codes before publishing.",
      icon: CheckCircle2,
      tag: "Verification",
    },
    {
      title: "Periodic Status Monitoring",
      desc: "A background service checks active project URLs every 10 minutes and sends alerts if a deployment goes offline.",
      icon: Clock,
      tag: "Health Tracking",
    },
    {
      title: "Automated Tech-Stack Detection",
      desc: "Scans live HTTP response headers and DOM markup to detect tools like React, Next.js, Spring Boot, TailwindCSS, and Docker.",
      icon: Layers,
      tag: "Smart Tagging",
    },
    {
      title: "Developer Profiles & Handles",
      desc: "Claim a unique @handle with a public portfolio showcasing all your shipped applications and deployment health metrics.",
      icon: Terminal,
      tag: "Identity",
    },
    {
      title: "Community Discussions & Likes",
      desc: "Exchange constructive technical feedback with threaded comments, stars, follows, and real-time in-app notifications.",
      icon: MessageSquare,
      tag: "Feedback",
    },
    {
      title: "Developer Analytics Dashboard",
      desc: "Monitor your deployment health ratio (live vs. unreachable), total likes, community comments, and top technologies.",
      icon: BarChart3,
      tag: "Analytics",
    },
    {
      title: "Live Previews & QR Code Sharing",
      desc: "In-app iframe preview modal allows immediate on-site testing, alongside instant QR codes for mobile device verification.",
      icon: Share2,
      tag: "Sharing",
    },
  ];

  const USE_CASES = [
    {
      title: "Students & Early-Career Developers",
      benefit: "Tangible Proof of Work",
      desc: "Demonstrate to hiring teams that your code actually runs on production hosting (Vercel, Render, AWS), going beyond static screenshots.",
      note: "Helps communicate practical deployment skills without making unrealistic employment guarantees.",
    },
    {
      title: "Open-Source & Tool Creators",
      benefit: "Instant Interactive Sandbox",
      desc: "Allow prospective users and contributors to test your utility or UI library live before they spend time cloning the repository.",
      note: "Increases exploration and reduces friction for developers evaluating your work.",
    },
    {
      title: "Indie Hackers & Solo Founders",
      benefit: "Early Feedback on Working MVPs",
      desc: "Showcase functional prototypes to an appreciative audience of fellow engineers who can test edge cases and critique usability.",
      note: "Focuses on technical feedback and validation rather than generic marketing noise.",
    },
    {
      title: "Job Seekers Sharing with Reviewers",
      benefit: "Zero-Friction Review Experience",
      desc: "Provide recruiters and engineering leads with a single link that opens your working application in one click without setup steps.",
      note: "Eliminates build breakages and missing environment variables during candidate evaluations.",
    },
    {
      title: "Builders Seeking Peer Review",
      benefit: "Constructive Code & UX Insights",
      desc: "Get real bug catches, responsiveness suggestions, and architectural tips from developers familiar with your specific stack.",
      note: "Encourages mutual learning through constructive technical exchange.",
    },
  ];

  const COMPARISONS = [
    {
      platform: "GitHub",
      role: "Source Code & Version Control",
      focus: "Code repository, commit history, pull requests, and issue tracking.",
      liveExperience: "Requires cloning, installing dependencies, and building locally.",
      hotdropRelationship: "Complementary: Link your GitHub repo directly to your HotDrop post so visitors can inspect the code behind the live demo.",
    },
    {
      platform: "LinkedIn",
      role: "Professional Networking & Resume Identity",
      focus: "Corporate networking, job boards, business credentials, and career updates.",
      liveExperience: "Optimized for status updates and text articles, not live application testing.",
      hotdropRelationship: "Complementary: Feature your HotDrop live project links and @handle on your LinkedIn profile to prove hands-on execution.",
    },
    {
      platform: "HotDrop",
      role: "The Live Software Showcase",
      focus: "Discovering, testing, and verifying deployed applications in production.",
      liveExperience: "Immediate one-click testing, automated reachability checks, and auto-detected tech stacks.",
      hotdropRelationship: "The dedicated execution layer: Bridges repository code with living application experience.",
    },
  ];

  return (
    <div className="space-y-16 sm:space-y-24">
      {/* SECTION B: What Is HotDrop? */}
      <section id="what-is-hotdrop" className="space-y-6">
        <div className="mx-auto max-w-3xl text-center space-y-3">
          <div className="inline-flex items-center gap-2 rounded-full border border-blue-200/90 bg-blue-50/90 px-3.5 py-1 text-xs font-bold text-blue-700 shadow-2xs">
            <Flame className="h-3.5 w-3.5 text-blue-600 fill-blue-600" />
            <span>The Platform for Builders</span>
          </div>

          <h2 className="text-2xl font-black tracking-tight text-slate-900 sm:text-4xl">
            What Is <span className="text-orange-500 uppercase">HOT</span><span className="text-blue-600 uppercase">DROP</span>?
          </h2>

          <p className="text-xs text-slate-600 sm:text-sm font-medium leading-relaxed max-w-2xl mx-auto">
            HotDrop is a community platform built for developers to showcase live, deployed software applications. Instead of leaving working applications hidden in repository folders, HotDrop allows you to publish live URLs, verify their reachability, highlight auto-detected tech stacks, and receive meaningful feedback from other builders.
          </p>
        </div>

        {/* 4 Core Pillars Grid */}
        <div className="grid gap-6 md:grid-cols-2 pt-4">
          {PILLARS.map((pillar) => {
            const IconComponent = pillar.icon;
            return (
              <div
                key={pillar.badge}
                className={`group relative overflow-hidden rounded-3xl border border-slate-200/90 bg-white p-6 sm:p-7 shadow-sm transition-all duration-300 hover:shadow-xl hover:shadow-slate-200/50 ${pillar.accentBorder}`}
              >
                <div className={`absolute inset-x-0 top-0 h-1.5 bg-gradient-to-r ${pillar.gradient}`} />

                <div className="flex items-start justify-between gap-3 mb-4">
                  <span className="inline-flex items-center rounded-xl border border-slate-200/80 bg-slate-50 px-2.5 py-1 text-[11px] font-black uppercase tracking-wider text-slate-600">
                    {pillar.badge}
                  </span>

                  <div className={`flex h-11 w-11 items-center justify-center rounded-2xl border shadow-2xs ${pillar.iconBg} transition-transform group-hover:scale-110`}>
                    <IconComponent className="h-5 w-5" />
                  </div>
                </div>

                <h3 className="text-lg font-black text-slate-900 sm:text-xl tracking-tight">
                  {pillar.title}
                </h3>
                <p className="mt-1 text-xs font-semibold text-slate-500">
                  {pillar.subtitle}
                </p>

                <div className="mt-5 space-y-3 border-t border-slate-100 pt-4">
                  {pillar.points.map((point, pIdx) => (
                    <div key={pIdx} className="flex items-start gap-2.5 text-xs text-slate-600 leading-relaxed font-medium">
                      <CheckCircle2 className="h-4 w-4 text-emerald-500 shrink-0 mt-0.5" />
                      <span>{point}</span>
                    </div>
                  ))}
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* SECTION C: How It Works */}
      <section id="how-it-works" className="space-y-8">
        <div className="text-center max-w-2xl mx-auto space-y-2">
          <div className="inline-flex items-center gap-1.5 rounded-full bg-purple-50 border border-purple-200 px-3 py-0.5 text-[11px] font-bold text-purple-700">
            <Activity className="h-3.5 w-3.5 text-purple-600" />
            <span>Workflow</span>
          </div>
          <h2 className="text-2xl font-black text-slate-900 sm:text-3xl tracking-tight">
            How HotDrop Works
          </h2>
          <p className="text-xs sm:text-sm text-slate-500 font-medium">
            From deployed URL to verified public showcase in four simple steps.
          </p>
        </div>

        <div className="grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
          {HOW_IT_WORKS.map((step) => {
            const Icon = step.icon;
            return (
              <div
                key={step.step}
                className="relative rounded-3xl border border-slate-200/90 bg-white p-6 shadow-sm hover:shadow-md transition-all flex flex-col justify-between"
              >
                <div>
                  <div className="flex items-center justify-between mb-4">
                    <span className="text-2xl font-black text-slate-300 font-mono">
                      {step.step}
                    </span>
                    <div className={`h-10 w-10 rounded-2xl bg-gradient-to-br ${step.color} flex items-center justify-center text-white shadow-sm`}>
                      <Icon className="h-5 w-5" />
                    </div>
                  </div>
                  <h3 className="text-base font-black text-slate-900 mb-2">
                    {step.title}
                  </h3>
                  <p className="text-xs text-slate-600 leading-relaxed font-medium">
                    {step.description}
                  </p>
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* SECTION D: Key Features */}
      <section id="features" className="space-y-8">
        <div className="text-center max-w-2xl mx-auto space-y-2">
          <div className="inline-flex items-center gap-1.5 rounded-full bg-indigo-50 border border-indigo-200 px-3 py-0.5 text-[11px] font-bold text-indigo-700">
            <Cpu className="h-3.5 w-3.5 text-indigo-600" />
            <span>Core Capabilities</span>
          </div>
          <h2 className="text-2xl font-black text-slate-900 sm:text-3xl tracking-tight">
            Key Platform Features
          </h2>
          <p className="text-xs sm:text-sm text-slate-500 font-medium">
            Engineered specifically to support the real lifecycle of deployed web software.
          </p>
        </div>

        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          {KEY_FEATURES.map((feat) => {
            const Icon = feat.icon;
            return (
              <div
                key={feat.title}
                className="rounded-3xl border border-slate-200/90 bg-white p-5 sm:p-6 shadow-sm hover:border-slate-300 transition-all flex flex-col justify-between"
              >
                <div>
                  <div className="flex items-center justify-between mb-3.5">
                    <div className="h-10 w-10 rounded-2xl bg-slate-50 border border-slate-200/80 text-blue-600 flex items-center justify-center shadow-2xs">
                      <Icon className="h-5 w-5" />
                    </div>
                    <span className="text-[10px] font-bold uppercase tracking-wider text-slate-500 bg-slate-100 px-2 py-0.5 rounded-md">
                      {feat.tag}
                    </span>
                  </div>
                  <h3 className="text-sm font-black text-slate-900 mb-1.5">
                    {feat.title}
                  </h3>
                  <p className="text-xs text-slate-600 leading-relaxed font-medium">
                    {feat.desc}
                  </p>
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* SECTION E: Why Developers Use HotDrop */}
      <section id="use-cases" className="space-y-8">
        <div className="text-center max-w-2xl mx-auto space-y-2">
          <div className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 border border-emerald-200 px-3 py-0.5 text-[11px] font-bold text-emerald-700">
            <Users className="h-3.5 w-3.5 text-emerald-600" />
            <span>Builder Use Cases</span>
          </div>
          <h2 className="text-2xl font-black text-slate-900 sm:text-3xl tracking-tight">
            Why Developers Use HotDrop
          </h2>
          <p className="text-xs sm:text-sm text-slate-500 font-medium">
            Practical, real-world value for builders across every stage of development.
          </p>
        </div>

        <div className="grid gap-5 md:grid-cols-2 lg:grid-cols-3">
          {USE_CASES.map((uc) => (
            <div
              key={uc.title}
              className="rounded-3xl border border-slate-200/90 bg-white p-6 shadow-sm flex flex-col justify-between space-y-4"
            >
              <div className="space-y-2">
                <span className="text-[10px] font-black uppercase tracking-wider text-emerald-700 bg-emerald-50 border border-emerald-200 px-2 py-0.5 rounded-md inline-block">
                  {uc.benefit}
                </span>
                <h3 className="text-base font-black text-slate-900">
                  {uc.title}
                </h3>
                <p className="text-xs text-slate-600 leading-relaxed font-medium">
                  {uc.desc}
                </p>
              </div>

              <div className="border-t border-slate-100 pt-3">
                <p className="text-[11px] text-slate-400 font-medium italic">
                  💡 {uc.note}
                </p>
              </div>
            </div>
          ))}
        </div>
      </section>

      {/* SECTION F: HotDrop vs. GitHub and LinkedIn */}
      <section id="comparison" className="rounded-3xl border border-slate-200/90 bg-white p-6 sm:p-10 shadow-sm space-y-8">
        <div className="text-center max-w-2xl mx-auto space-y-2">
          <span className="text-[10px] font-black uppercase tracking-widest text-slate-400">
            Clear, Factual Perspective
          </span>
          <h2 className="text-2xl font-black text-slate-900 sm:text-3xl tracking-tight">
            HotDrop vs. GitHub & LinkedIn
          </h2>
          <p className="text-xs sm:text-sm text-slate-500 font-medium">
            HotDrop does not replace GitHub or LinkedIn. It is designed to work alongside them as the dedicated live execution layer.
          </p>
        </div>

        <div className="grid gap-6 md:grid-cols-3">
          {COMPARISONS.map((comp) => {
            const isHotDrop = comp.platform === "HotDrop";
            return (
              <div
                key={comp.platform}
                className={`rounded-2xl border p-5 sm:p-6 flex flex-col justify-between transition-all ${
                  isHotDrop
                    ? "border-blue-300 bg-gradient-to-b from-blue-50/70 via-white to-indigo-50/40 shadow-md ring-1 ring-blue-200"
                    : "border-slate-200 bg-slate-50/50 text-slate-700"
                }`}
              >
                <div className="space-y-3">
                  <div className="flex items-center justify-between">
                    <span className={`text-base font-black ${isHotDrop ? "text-blue-700" : "text-slate-900"}`}>
                      {comp.platform}
                    </span>
                    <span className="text-[10px] font-bold uppercase tracking-wider text-slate-500 bg-white border border-slate-200 px-2 py-0.5 rounded-md">
                      {comp.role}
                    </span>
                  </div>

                  <div className="space-y-2 text-xs">
                    <div>
                      <span className="font-bold text-slate-800">Primary Focus:</span>
                      <p className="text-slate-600 mt-0.5 font-medium">{comp.focus}</p>
                    </div>

                    <div className="pt-2 border-t border-slate-200/60">
                      <span className="font-bold text-slate-800">Live Experience:</span>
                      <p className="text-slate-600 mt-0.5 font-medium">{comp.liveExperience}</p>
                    </div>
                  </div>
                </div>

                <div className="mt-5 pt-3 border-t border-slate-200/70">
                  <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 block mb-1">
                    How it complements:
                  </span>
                  <p className="text-[11px] font-medium leading-relaxed text-slate-600">
                    {comp.hotdropRelationship}
                  </p>
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* SECTION G: Verification and Trust */}
      <section id="verification" className="rounded-3xl border border-slate-200/90 bg-white p-6 sm:p-10 shadow-sm space-y-6">
        <div className="text-center max-w-2xl mx-auto space-y-2">
          <div className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 border border-emerald-200 px-3 py-0.5 text-[11px] font-bold text-emerald-700">
            <ShieldCheck className="h-3.5 w-3.5 text-emerald-600" />
            <span>Transparency First</span>
          </div>
          <h2 className="text-2xl font-black text-slate-900 sm:text-3xl tracking-tight">
            Verification & Trust Philosophy
          </h2>
          <p className="text-xs sm:text-sm text-slate-500 font-medium">
            Clear, honest boundaries around what HotDrop verifies and how our security works.
          </p>
        </div>

        <div className="grid gap-5 md:grid-cols-2 pt-2">
          <div className="rounded-2xl border border-slate-200 bg-slate-50/50 p-5 space-y-2.5">
            <div className="flex items-center gap-2">
              <Info className="h-4 w-4 text-blue-600 shrink-0" />
              <h3 className="text-sm font-black text-slate-900">
                URL Reachability ≠ Domain Ownership
              </h3>
            </div>
            <p className="text-xs text-slate-600 leading-relaxed font-medium">
              HotDrop automated checks confirm that a web server responds with an active HTTP status (such as 200 OK) at the provided deployment URL. This test confirms network availability, but does not constitute proof of copyright, domain registration ownership, or code authorship.
            </p>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-slate-50/50 p-5 space-y-2.5">
            <div className="flex items-center gap-2">
              <Activity className="h-4 w-4 text-purple-600 shrink-0" />
              <h3 className="text-sm font-black text-slate-900">
                HTTP Response ≠ Complete App Health
              </h3>
            </div>
            <p className="text-xs text-slate-600 leading-relaxed font-medium">
              An active HTTP response indicates that the web server answered our check. It does not guarantee that every backend database query, third-party API integration, or authenticated user workflow inside the application is bug-free.
            </p>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-slate-50/50 p-5 space-y-2.5">
            <div className="flex items-center gap-2">
              <Clock className="h-4 w-4 text-indigo-600 shrink-0" />
              <h3 className="text-sm font-black text-slate-900">
                Periodic Checks, Not Continuous Monitoring
              </h3>
            </div>
            <p className="text-xs text-slate-600 leading-relaxed font-medium">
              Active project URLs are pinged periodically by our scheduled background service (every 10 minutes), not through continuous real-time telemetry. If a link fails to respond, owners receive email and in-app notifications.
            </p>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-slate-50/50 p-5 space-y-2.5">
            <div className="flex items-center gap-2">
              <Lock className="h-4 w-4 text-emerald-600 shrink-0" />
              <h3 className="text-sm font-black text-slate-900">
                Connection-Layer SSRF Defense
              </h3>
            </div>
            <p className="text-xs text-slate-600 leading-relaxed font-medium">
              All outbound verification requests are protected by hardened DNS resolution and connection-level IP filters that reject private IPs, loopback interfaces (127.0.0.1, localhost), and cloud metadata endpoints to prevent SSRF vulnerabilities.
            </p>
          </div>
        </div>
      </section>

      {/* SECTION I: Final Call To Action */}
      {showCta && (
        <section id="cta" className="relative overflow-hidden rounded-3xl bg-gradient-to-r from-slate-900 via-blue-950 to-slate-900 p-8 sm:p-12 text-white shadow-xl shadow-slate-900/10">
          <div className="absolute right-0 top-0 -mt-10 -mr-10 h-64 w-64 rounded-full bg-blue-500/20 blur-3xl pointer-events-none" />

          <div className="relative z-10 flex flex-col md:flex-row items-center justify-between gap-6 text-center md:text-left">
            <div className="space-y-2 max-w-xl">
              <div className="inline-flex items-center gap-1.5 rounded-full bg-blue-500/20 border border-blue-400/30 px-3 py-0.5 text-[11px] font-bold text-blue-300">
                <Sparkles className="h-3 w-3" />
                <span>Ready to show what you built?</span>
              </div>
              <h2 className="text-2xl sm:text-3xl font-black tracking-tight text-white">
                Drop your next project on HotDrop.
              </h2>
              <p className="text-xs sm:text-sm text-slate-300 font-medium leading-relaxed">
                Join a community of builders sharing deployed applications, verifying reachability, and receiving authentic technical feedback.
              </p>
            </div>

            <div className="flex flex-col sm:flex-row items-center gap-3 shrink-0 w-full sm:w-auto">
              <Link
                to={isLoggedIn ? "/" : "/feed"}
                className="w-full sm:w-auto text-center rounded-2xl bg-white px-5 py-3 text-xs font-bold text-slate-900 shadow-md transition-all hover:bg-slate-100 hover:scale-[1.02] active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white"
              >
                Explore Projects
              </Link>
              {isLoggedIn ? (
                <button
                  type="button"
                  onClick={openCreatePost}
                  className="w-full sm:w-auto text-center rounded-2xl bg-gradient-to-r from-blue-600 to-indigo-600 px-5 py-3 text-xs font-bold text-white shadow-md shadow-blue-500/30 transition-all hover:scale-[1.02] active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-400 cursor-pointer"
                >
                  Publish a Project
                </button>
              ) : (
                <Link
                  to="/signup"
                  className="w-full sm:w-auto text-center rounded-2xl bg-gradient-to-r from-blue-600 to-indigo-600 px-5 py-3 text-xs font-bold text-white shadow-md shadow-blue-500/30 transition-all hover:scale-[1.02] active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-400"
                >
                  Create Your Profile
                </Link>
              )}
            </div>
          </div>
        </section>
      )}
    </div>
  );
}
