import { Link } from "react-router-dom";
import { clearAuth } from "../api/auth";
import { useAuth } from "../hooks/useAuth";
import { useTheme } from "../hooks/useTheme";

export default function Header() {
  const user = useAuth();
  const { theme, toggleTheme } = useTheme();

  return (
    <header className="site-header">
      <div className="site-header-inner">
        <Link to="/" className="brand">
          <span className="brand-mark" aria-hidden="true">
            KB
          </span>
          <span className="brand-name">Krikbuzz Live</span>
        </Link>
        <nav className="header-nav" aria-label="Account and display">
          <button
            type="button"
            className="btn-theme"
            onClick={toggleTheme}
            aria-label={`Switch to ${theme === "dark" ? "light" : "dark"} mode`}
            aria-pressed={theme === "dark"}
          >
            <span aria-hidden="true">{theme === "dark" ? "☀" : "☾"}</span>
            <span>{theme === "dark" ? "Light" : "Dark"}</span>
          </button>
          {user ? (
            <>
              <span className="user-pill">
                <span className="user-name">{user.name}</span>
                {user.role === "ADMIN" && <span className="role-badge">ADMIN</span>}
              </span>
              <button type="button" className="btn-ghost" onClick={() => clearAuth()}>
                Log out
              </button>
            </>
          ) : (
            <>
              <Link to="/login" className="nav-link">
                Log in
              </Link>
              <Link to="/signup" className="nav-cta">
                Sign up
              </Link>
            </>
          )}
        </nav>
      </div>
    </header>
  );
}
