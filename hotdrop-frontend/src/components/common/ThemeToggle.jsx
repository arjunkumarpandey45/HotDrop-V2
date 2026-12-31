import { Moon, Sun } from "lucide-react";
import { useThemeStore } from "../../store/useThemeStore";

const ThemeToggle = ({ className = "" }) => {
  const theme = useThemeStore((state) => state.theme);
  const toggleTheme = useThemeStore((state) => state.toggleTheme);

  const isDark = theme === "dark";
  const label = isDark ? "Switch to Light Mode" : "Switch to Dark Mode";

  return (
    <button
      type="button"
      onClick={toggleTheme}
      aria-label={label}
      title={label}
      className={`group relative flex items-center justify-center rounded-xl p-1.5 sm:p-2 text-slate-600 transition hover:bg-slate-100 hover:text-slate-900 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500/40 ${className}`}
    >
      {isDark ? (
        <Sun className="h-5 w-5 transition-transform duration-300 group-hover:rotate-45" />
      ) : (
        <Moon className="h-5 w-5 transition-transform duration-300 group-hover:-rotate-12" />
      )}
      <span
        role="tooltip"
        className="pointer-events-none absolute left-1/2 top-full z-[110] mt-2.5 hidden -translate-x-1/2 whitespace-nowrap rounded-lg border border-slate-700/60 bg-slate-900 px-2.5 py-1 text-[10px] font-bold text-white opacity-0 shadow-lg transition-opacity duration-150 group-hover:opacity-100 group-focus-visible:opacity-100 md:block"
      >
        {label}
      </span>
    </button>
  );
};

export default ThemeToggle;
