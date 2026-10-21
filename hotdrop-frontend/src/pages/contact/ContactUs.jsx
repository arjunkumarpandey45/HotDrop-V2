import { useState, useEffect } from "react";
import { Link, useNavigate } from "react-router-dom";
import { motion, AnimatePresence } from "framer-motion";
import {
  ArrowLeft,
  Mail,
  User,
  FileText,
  MessageSquare,
  Send,
  CheckCircle2,
  AlertCircle,
  Loader2,
  Clock,
  ShieldCheck,
  Code2,
} from "lucide-react";
import emailjs from "@emailjs/browser";
import confetti from "canvas-confetti";
import { useAuthStore } from "../../store/useAuthStore";
import { showSuccessToast, showErrorToast } from "../../toast/Toast";

const SERVICE_ID = import.meta.env.VITE_EMAILJS_SERVICE_ID || "service_h2mjiam";
const TEMPLATE_ID = import.meta.env.VITE_EMAILJS_TEMPLATE_ID || "template_e5jgz0z";
const PUBLIC_KEY = import.meta.env.VITE_EMAILJS_PUBLIC_KEY || "C7lHFayuK228ZsBvN";

const QUICK_TOPICS = [
  "General Inquiry",
  "Bug Report",
  "Feature Request",
  "Project Link Issue",
  "Feedback",
  "Partnership",
];

export default function ContactUs() {
  const navigate = useNavigate();
  const { user, isLoggedIn } = useAuthStore();

  const [formData, setFormData] = useState({
    name: "",
    email: "",
    subject: "",
    message: "",
  });

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isSent, setIsSent] = useState(false);
  const [errors, setErrors] = useState({});

  useEffect(() => {
    if (PUBLIC_KEY) {
      try {
        emailjs.init(PUBLIC_KEY);
      } catch (err) {
        console.error("EmailJS init error:", err);
      }
    }
  }, []);

  // Pre-fill user data if logged in
  useEffect(() => {
    if (isLoggedIn && user) {
      const fullName = [user.firstName, user.lastName].filter(Boolean).join(" ") || user.username || "";
      // eslint-disable-next-line react-hooks/set-state-in-effect
      setFormData((prev) => ({
        ...prev,
        name: prev.name || fullName,
        email: prev.email || user.email || "",
      }));
    }
  }, [isLoggedIn, user]);

  const validate = () => {
    const newErrors = {};

    if (!formData.name.trim()) {
      newErrors.name = "Please enter your name";
    }

    if (!formData.email.trim()) {
      newErrors.email = "Please enter your email address";
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(formData.email.trim())) {
      newErrors.email = "Please enter a valid email address";
    }

    if (!formData.subject.trim()) {
      newErrors.subject = "Please enter a subject";
    }

    if (!formData.message.trim()) {
      newErrors.message = "Please write your message";
    } else if (formData.message.trim().length < 10) {
      newErrors.message = "Message must be at least 10 characters";
    }

    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({ ...prev, [name]: value }));
    if (errors[name]) {
      setErrors((prev) => ({ ...prev, [name]: "" }));
    }
  };

  const handleTopicSelect = (topic) => {
    setFormData((prev) => ({ ...prev, subject: topic }));
    if (errors.subject) {
      setErrors((prev) => ({ ...prev, subject: "" }));
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();

    if (!validate()) {
      showErrorToast("Please fix the errors in the form.");
      return;
    }

    if (!SERVICE_ID || !TEMPLATE_ID || !PUBLIC_KEY) {
      showErrorToast("EmailJS keys are missing in frontend configuration.");
      return;
    }

    setIsSubmitting(true);

    try {
      // Send parameters covering all standard template variable conventions
      const templateParams = {
        from_name: formData.name.trim(),
        name: formData.name.trim(),
        user_name: formData.name.trim(),

        from_email: formData.email.trim(),
        email: formData.email.trim(),
        user_email: formData.email.trim(),
        reply_to: formData.email.trim(),

        subject: formData.subject.trim(),
        title: formData.subject.trim(),

        message: formData.message.trim(),
        user_message: formData.message.trim(),
        notes: formData.message.trim(),
      };

      const res = await emailjs.send(SERVICE_ID, TEMPLATE_ID, templateParams, PUBLIC_KEY);

      if (res.status === 200 || res.text === "OK") {
        setIsSent(true);
        showSuccessToast("Message sent successfully! We'll reply soon.");

        try {
          confetti({
            particleCount: 80,
            spread: 70,
            origin: { y: 0.6 },
          });
        } catch {
          // Ignore confetti errors if not supported
        }

        setFormData({
          name: isLoggedIn && user ? [user.firstName, user.lastName].filter(Boolean).join(" ") || user.username || "" : "",
          email: isLoggedIn && user ? user.email || "" : "",
          subject: "",
          message: "",
        });
      } else {
        throw new Error(res.text || "Failed to send message");
      }
    } catch (err) {
      console.error("EmailJS send error:", err);
      showErrorToast(
        err?.text || err?.message || "Failed to send email. Please try again later."
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen bg-gradient-to-b from-slate-50 via-white to-slate-50 font-sans pb-16">
      {/* Top Header Bar */}
      <header className="sticky top-0 z-40 border-b border-slate-200/80 bg-white/85 backdrop-blur-xl">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-3 sm:px-6">
          <div className="flex items-center gap-3">
            <button
              onClick={() => navigate(-1)}
              type="button"
              className="group flex h-9 w-9 items-center justify-center rounded-xl border border-slate-200 bg-white text-slate-600 shadow-2xs transition-all hover:border-slate-300 hover:bg-slate-100 hover:text-slate-900 cursor-pointer"
              aria-label="Go back"
            >
              <ArrowLeft className="h-4 w-4 transition-transform group-hover:-translate-x-0.5" />
            </button>

            <Link to="/" className="flex items-center tracking-tight transition active:scale-95">
              <span className="text-xl font-black uppercase text-orange-500">HOT</span>
              <span className="text-xl font-black uppercase text-blue-600">DROP</span>
            </Link>
          </div>

          
        </div>
      </header>

      {/* Main Content Container */}
      <main className="mx-auto max-w-6xl px-4 pt-6 sm:px-6 sm:pt-10">
        {/* Hero Title Section */}
        <div className="mx-auto max-w-2xl text-center mb-8 sm:mb-12">
          

          <h1 className="text-2xl font-black tracking-tight text-slate-900 sm:text-4xl">
            Let&apos;s Connect with <span className="bg-gradient-to-r from-blue-600 via-indigo-600 to-purple-600 bg-clip-text text-transparent">HotDrop</span>
          </h1>

          <p className="mt-2.5 text-xs text-slate-500 sm:text-sm font-medium leading-relaxed">
            Have questions about project drops, verified developer handles, live URL tracking, or need help? Send us a message directly.
          </p>
        </div>

        {/* 2-Column Grid */}
        <div className="grid gap-8 lg:grid-cols-12 items-start">
          {/* Left Column: Form Card (7 cols) */}
          <div className="lg:col-span-7">
            <div className="relative overflow-hidden rounded-3xl border border-slate-200/90 bg-white p-5 sm:p-8 shadow-xl shadow-slate-200/40 backdrop-blur-md">
              <div className="absolute inset-x-0 top-0 h-1 bg-gradient-to-r from-blue-500 via-indigo-500 to-purple-500" />

              <div className="mb-6 flex items-center justify-between border-b border-slate-100 pb-4">
                <div>
                  <h2 className="text-lg font-black text-slate-900 sm:text-xl">Send Us a Message</h2>
                  <p className="text-xs text-slate-500 font-medium mt-0.5">
                    Fill out the form below and we will get back to you.
                  </p>
                </div>
                <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-blue-50 text-blue-600 border border-blue-100">
                  <Mail className="h-5 w-5" />
                </div>
              </div>

              {/* Success Banner if message recently sent */}
              <AnimatePresence>
                {isSent && (
                  <motion.div
                    initial={{ opacity: 0, y: -10 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -10 }}
                    className="mb-6 flex items-start gap-3 rounded-2xl border border-emerald-200 bg-emerald-50/80 p-4 text-emerald-800"
                  >
                    <CheckCircle2 className="h-5 w-5 text-emerald-600 shrink-0 mt-0.5" />
                    <div className="flex-1 text-xs">
                      <p className="font-bold text-emerald-900">Thank you! Your message has been sent.</p>
                      <p className="mt-0.5 text-emerald-700">
                        Our team will review your message and reach out to your email shortly.
                      </p>
                    </div>
                  </motion.div>
                )}
              </AnimatePresence>

              {/* Form */}
              <form onSubmit={handleSubmit} className="space-y-4 sm:space-y-5">
                {/* Your Name */}
                <div>
                  <label htmlFor="name" className="block text-xs font-bold text-slate-700 uppercase tracking-wider mb-1.5">
                    Your Name <span className="text-rose-500">*</span>
                  </label>
                  <div className="relative">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                      <User className="h-4 w-4" />
                    </div>
                    <input
                      type="text"
                      id="name"
                      name="name"
                      value={formData.name}
                      onChange={handleChange}
                      placeholder="e.g. Alex Johnson"
                      className={`w-full rounded-2xl border bg-slate-50/60 py-2.5 pl-10 pr-3.5 text-xs sm:text-sm font-semibold text-slate-800 placeholder-slate-400 outline-none transition focus:bg-white ${
                        errors.name
                          ? "border-rose-300 focus:border-rose-500 focus:ring-2 focus:ring-rose-500/10"
                          : "border-slate-200 focus:border-blue-500 focus:ring-2 focus:ring-blue-500/10"
                      }`}
                    />
                  </div>
                  {errors.name && (
                    <p className="mt-1 flex items-center gap-1 text-[11px] font-semibold text-rose-600">
                      <AlertCircle className="h-3 w-3" /> {errors.name}
                    </p>
                  )}
                </div>

                {/* Your Email */}
                <div>
                  <label htmlFor="email" className="block text-xs font-bold text-slate-700 uppercase tracking-wider mb-1.5">
                    Your Email <span className="text-rose-500">*</span>
                  </label>
                  <div className="relative">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                      <Mail className="h-4 w-4" />
                    </div>
                    <input
                      type="email"
                      id="email"
                      name="email"
                      value={formData.email}
                      onChange={handleChange}
                      placeholder="you@example.com"
                      className={`w-full rounded-2xl border bg-slate-50/60 py-2.5 pl-10 pr-3.5 text-xs sm:text-sm font-semibold text-slate-800 placeholder-slate-400 outline-none transition focus:bg-white ${
                        errors.email
                          ? "border-rose-300 focus:border-rose-500 focus:ring-2 focus:ring-rose-500/10"
                          : "border-slate-200 focus:border-blue-500 focus:ring-2 focus:ring-blue-500/10"
                      }`}
                    />
                  </div>
                  {errors.email && (
                    <p className="mt-1 flex items-center gap-1 text-[11px] font-semibold text-rose-600">
                      <AlertCircle className="h-3 w-3" /> {errors.email}
                    </p>
                  )}
                </div>

                {/* Subject */}
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <label htmlFor="subject" className="block text-xs font-bold text-slate-700 uppercase tracking-wider">
                      Subject <span className="text-rose-500">*</span>
                    </label>
                    <span className="text-[10px] font-semibold text-slate-400">Quick selection:</span>
                  </div>

                  {/* Quick Topics Pills */}
                  <div className="mb-2 flex flex-wrap gap-1.5">
                    {QUICK_TOPICS.map((topic) => (
                      <button
                        key={topic}
                        type="button"
                        onClick={() => handleTopicSelect(topic)}
                        className={`rounded-xl px-2.5 py-1 text-[11px] font-semibold transition cursor-pointer ${
                          formData.subject === topic
                            ? "bg-blue-600 text-white shadow-2xs"
                            : "bg-slate-100 text-slate-600 hover:bg-slate-200/80 hover:text-slate-900"
                        }`}
                      >
                        {topic}
                      </button>
                    ))}
                  </div>

                  <div className="relative">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                      <FileText className="h-4 w-4" />
                    </div>
                    <input
                      type="text"
                      id="subject"
                      name="subject"
                      value={formData.subject}
                      onChange={handleChange}
                      placeholder="e.g. Question about verified dev handle"
                      className={`w-full rounded-2xl border bg-slate-50/60 py-2.5 pl-10 pr-3.5 text-xs sm:text-sm font-semibold text-slate-800 placeholder-slate-400 outline-none transition focus:bg-white ${
                        errors.subject
                          ? "border-rose-300 focus:border-rose-500 focus:ring-2 focus:ring-rose-500/10"
                          : "border-slate-200 focus:border-blue-500 focus:ring-2 focus:ring-blue-500/10"
                      }`}
                    />
                  </div>
                  {errors.subject && (
                    <p className="mt-1 flex items-center gap-1 text-[11px] font-semibold text-rose-600">
                      <AlertCircle className="h-3 w-3" /> {errors.subject}
                    </p>
                  )}
                </div>

                {/* Your Message */}
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <label htmlFor="message" className="block text-xs font-bold text-slate-700 uppercase tracking-wider">
                      Your Message <span className="text-rose-500">*</span>
                    </label>
                    <span className="text-[10px] font-semibold text-slate-400">
                      {formData.message.length} chars
                    </span>
                  </div>

                  <div className="relative">
                    <div className="pointer-events-none absolute top-3 left-3.5 text-slate-400">
                      <MessageSquare className="h-4 w-4" />
                    </div>
                    <textarea
                      id="message"
                      name="message"
                      rows={5}
                      value={formData.message}
                      onChange={handleChange}
                      placeholder="Write your message here in detail..."
                      className={`w-full rounded-2xl border bg-slate-50/60 py-2.5 pl-10 pr-3.5 text-xs sm:text-sm font-semibold text-slate-800 placeholder-slate-400 outline-none transition focus:bg-white resize-y min-h-[120px] ${
                        errors.message
                          ? "border-rose-300 focus:border-rose-500 focus:ring-2 focus:ring-rose-500/10"
                          : "border-slate-200 focus:border-blue-500 focus:ring-2 focus:ring-blue-500/10"
                      }`}
                    />
                  </div>
                  {errors.message && (
                    <p className="mt-1 flex items-center gap-1 text-[11px] font-semibold text-rose-600">
                      <AlertCircle className="h-3 w-3" /> {errors.message}
                    </p>
                  )}
                </div>

                {/* Send Message Button */}
                <div className="pt-2">
                  <button
                    type="submit"
                    disabled={isSubmitting}
                    className="group relative flex w-full items-center justify-center gap-2 rounded-2xl bg-gradient-to-r from-blue-600 via-blue-500 to-indigo-600 py-3 text-xs sm:text-sm font-bold text-white shadow-lg shadow-blue-500/25 transition-all hover:scale-[1.01] hover:shadow-xl hover:shadow-blue-500/30 active:scale-95 disabled:opacity-60 disabled:pointer-events-none cursor-pointer"
                  >
                    {isSubmitting ? (
                      <>
                        <Loader2 className="h-4 w-4 animate-spin" />
                        <span>Sending Message...</span>
                      </>
                    ) : (
                      <>
                        <Send className="h-4 w-4 transition-transform group-hover:translate-x-0.5 group-hover:-translate-y-0.5" />
                        <span>Send Message</span>
                      </>
                    )}
                  </button>
                </div>
              </form>
            </div>
          </div>

          {/* Right Column: Support Info & FAQ (5 cols) */}
          <div className="lg:col-span-5 space-y-4 sm:space-y-5">
            {/* Direct Support Card */}
            <div className="rounded-3xl border border-slate-200/90 bg-white p-5 sm:p-6 shadow-sm space-y-3.5">
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-blue-50 text-blue-600 border border-blue-100">
                  <Clock className="h-5 w-5" />
                </div>
                <div>
                  <h3 className="text-sm font-bold text-slate-900">Swift Response Time</h3>
                  <p className="text-[11px] text-slate-500 font-medium">Replies typically within 24-48 hours</p>
                </div>
              </div>

              <p className="text-xs text-slate-600 leading-relaxed font-medium">
                Our support desk reviews every submission carefully. For technical bugs or broken URL checks, please include relevant links or screenshots.
              </p>
            </div>

            {/* Developer Community Card */}
            <div className="rounded-3xl border border-slate-200/90 bg-white p-5 sm:p-6 shadow-sm space-y-3.5">
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-indigo-50 text-indigo-600 border border-indigo-100">
                  <Code2 className="h-5 w-5" />
                </div>
                <div>
                  <h3 className="text-sm font-bold text-slate-900">Built for Builders</h3>
                  <p className="text-[11px] text-slate-500 font-medium">HotDrop Developer Ecosystem</p>
                </div>
              </div>

              <div className="space-y-2 text-xs text-slate-600 font-medium">
                <div className="flex items-start gap-2">
                  <CheckCircle2 className="h-4 w-4 text-emerald-500 shrink-0 mt-0.5" />
                  <span>Interactive project drops with tech stack tags</span>
                </div>
                <div className="flex items-start gap-2">
                  <CheckCircle2 className="h-4 w-4 text-emerald-500 shrink-0 mt-0.5" />
                  <span>Real-time link uptime monitoring & SSRF-hardened checks</span>
                </div>
                <div className="flex items-start gap-2">
                  <CheckCircle2 className="h-4 w-4 text-emerald-500 shrink-0 mt-0.5" />
                  <span>Genuine peer feedback and verified portfolios</span>
                </div>
              </div>
            </div>

            {/* Security & Suggestions Card */}
            <div className="rounded-3xl border border-slate-200/90 bg-white p-5 sm:p-6 shadow-sm space-y-3.5">
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600 border border-emerald-100">
                  <ShieldCheck className="h-5 w-5" />
                </div>
                <div>
                  <h3 className="text-sm font-bold text-slate-900">Security & Privacy</h3>
                  <p className="text-[11px] text-slate-500 font-medium">Safe & encrypted transmission</p>
                </div>
              </div>

              <p className="text-xs text-slate-600 leading-relaxed font-medium">
                Your email information is strictly used to reply to your inquiry. We respect developer privacy and will never share your contact details.
              </p>
            </div>

            {/* Return to Feed */}
            <div className="text-center pt-2">
              <Link
                to="/"
                className="inline-flex items-center gap-2 text-xs font-bold text-slate-500 hover:text-blue-600 transition"
              >
                <ArrowLeft className="h-3.5 w-3.5" />
                <span>Return to Global Feed</span>
              </Link>
            </div>
          </div>
        </div>
      </main>
    </div>
  );
}
