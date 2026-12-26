import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { clearAuth, getUser } from "../api/auth";
import type { UserInfo } from "../api/types";

export default function Header() {
  const [user, setUser] = useState<UserInfo | null>(() => getUser());

  useEffect(() => {
    const sync = () => setUser(getUser());
    window.addEventListener("krikbuzz-auth", sync);
    window.addEventListener("storage", sync);
    return () => {
      window.removeEventListener("krikbuzz-auth", sync);
      window.removeEventListener("storage", sync);
    };
  }, []);

  return (
    <header className="site-header">
      <div className="site-header-inner">
        <Link to="/" className="brand">
          <span className="brand-mark" aria-hidden="true">KB</span>
          <span>Krikbuzz Live</span>
        </Link>
        <nav className="header-nav" aria-label="Account">
          {user ? (
            <>
              <span className="user-pill">
                {user.name}
                {user.role === "ADMIN" && <span className="role-badge">ADMIN</span>}
              </span>
              <button
                type="button"
                className="btn-ghost"
                onClick={() => clearAuth()}
              >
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
