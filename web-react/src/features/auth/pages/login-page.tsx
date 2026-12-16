import { FormEvent, useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { Navigate, useNavigate } from "react-router-dom";
import { Eye, EyeOff, Headphones, Lock, Moon, Sun, UserRound } from "lucide-react";
import axios from "axios";

import { login } from "@/lib/api";
import { useAuthStore } from "@/stores/auth-store";
import { useThemeStore } from "@/stores/theme-store";
import { cn } from "@/lib/utils";

const REMEMBERED_ACCOUNT_KEY = "alels-login-account";

function rememberedAccount() {
  try { return localStorage.getItem(REMEMBERED_ACCOUNT_KEY) ?? ""; }
  catch { return ""; }
}

export function LoginPage() {
  const navigate = useNavigate();
  const token = useAuthStore((state) => state.token);
  const storedRememberMe = useAuthStore((state) => state.rememberMe);
  const setSession = useAuthStore((state) => state.setSession);
  const theme = useThemeStore((state) => state.theme);
  const toggleTheme = useThemeStore((state) => state.toggleTheme);
  const [account] = useState(rememberedAccount);
  const [showPassword, setShowPassword] = useState(false);
  const [rememberMe, setRememberMe] = useState(storedRememberMe || Boolean(account));

  const mutation = useMutation({
    mutationFn: ({ username, password }: { username: string; password: string; remember: boolean }) => login(username, password),
    gcTime: 0,
    onSuccess: (data, input) => {
      try {
        if (input.remember) localStorage.setItem(REMEMBERED_ACCOUNT_KEY, input.username);
        else localStorage.removeItem(REMEMBERED_ACCOUNT_KEY);
      } catch { /* Browser storage can be disabled. */ }
      setSession(data.token, data.user, input.remember);
      navigate("/server-monitor/overview");
    }
  });

  if (token) {
    return <Navigate to="/server-monitor/overview" replace />;
  }

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (mutation.isPending) return;
    const fields = new FormData(event.currentTarget);
    mutation.mutate({
      username: String(fields.get("username") ?? "").trim(),
      password: String(fields.get("password") ?? ""),
      remember: rememberMe,
    });
  }

  return (
    <main className={cn("legacy-login", theme === "light" ? "theme-light" : "theme-dark")}>
      <button
        className="legacy-login-theme-btn"
        type="button"
        onClick={toggleTheme}
        aria-label={theme === "dark" ? "Switch to light mode" : "Switch to dark mode"}
        title={theme === "dark" ? "Light mode" : "Dark mode"}
      >
        {theme === "dark" ? (
          <Sun className="h-4 w-4" />
        ) : (
          <Moon className="h-4 w-4" />
        )}
      </button>
      <div className="legacy-login-page">
        <section className="legacy-hero-panel" aria-label="ALELS TECH Main Logo">
          <div className="legacy-hero-art" role="img" aria-label="ALELS trusted telemetry and transport platform" />
        </section>

        <section className="legacy-login-form-panel">
          <form className="legacy-login-card" method="post" autoComplete="on" onSubmit={onSubmit}>
            <h1 className="legacy-login-title">
              Welcome Back
            </h1>
            <p className="legacy-login-subtitle">
              Sign in to your <strong>ALELS</strong> account
            </p>

            <label className="legacy-field">
              <span>Email or Username</span>
              <div className="legacy-input-box">
                <UserRound className="legacy-field-icon" />
                <input
                  className="legacy-input"
                  name="username"
                  defaultValue={account}
                  required
                  placeholder="Enter your email or username"
                  type="text"
                  autoComplete="username"
                />
              </div>
            </label>

            <div className="legacy-field">
              <span><label htmlFor="login-password">Password</label></span>
              <div className="legacy-input-box">
                <Lock className="legacy-field-icon" />
                <input
                  className="legacy-input"
                  id="login-password"
                  name="password"
                  required
                  placeholder="Enter your password"
                  type={showPassword ? "text" : "password"}
                  autoComplete="current-password"
                />
                <button
                  type="button"
                  className="legacy-password-toggle"
                  onClick={() => setShowPassword((current) => !current)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                  aria-controls="login-password"
                  aria-pressed={showPassword}
                  title={showPassword ? "Hide password" : "Show password"}
                >
                  {showPassword ? (
                    <EyeOff className="h-4 w-4" />
                  ) : (
                    <Eye className="h-4 w-4" />
                  )}
                </button>
              </div>
            </div>

            <div className="legacy-login-options">
              <label className="legacy-remember">
                <input
                  type="checkbox"
                  checked={rememberMe}
                  onChange={(event) => setRememberMe(event.target.checked)}
                />
                Remember me
              </label>
              <a href="mailto:support@alels.co.id?subject=ALELS%20Password%20Support">Forgot password?</a>
            </div>

            {mutation.error ? (
              <p className="mb-4 rounded-md bg-red-500/10 px-3 py-2 text-sm text-red-200">
                {getLoginErrorMessage(mutation.error)}
              </p>
            ) : null}

            <button className="legacy-login-btn" disabled={mutation.isPending}>
              {mutation.isPending ? "Signing In..." : "Sign In"}
            </button>

            <div className="legacy-login-support">
              <Headphones aria-hidden="true" />
              <span>Need help? Contact <a href="mailto:support@alels.co.id">ALELS Support</a></span>
            </div>
          </form>
        </section>
      </div>
      <footer className="legacy-login-footer">© {new Date().getFullYear()} ALELS. All rights reserved.</footer>
    </main>
  );
}

function getLoginErrorMessage(error: unknown) {
  if (axios.isAxiosError(error)) {
    const status = error.response?.status;
    const data = error.response?.data as
      | { message?: string; success?: boolean }
      | string
      | undefined;

    if (typeof data === "string" && data.trim()) {
      return `Login gagal (${status ?? "network"}): ${data}`;
    }

    if (typeof data === "object" && data?.message) {
      return `Login gagal (${status ?? "network"}): ${data.message}`;
    }

    if (error.code === "ERR_NETWORK") {
      return "Login gagal: frontend tidak bisa terhubung ke backend.";
    }

    return `Login gagal (${status ?? "network"}): ${error.message}`;
  }

  return "Login gagal. Periksa email/password atau backend.";
}
