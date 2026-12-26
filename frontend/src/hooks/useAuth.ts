import { useEffect, useState } from "react";
import { getUser } from "../api/auth";
import type { UserInfo } from "../api/types";
import { AUTH_STORAGE_EVENT } from "../constants/cricket";

export function useAuth(): UserInfo | null {
  const [user, setUser] = useState<UserInfo | null>(() => getUser());

  useEffect(() => {
    const sync = () => setUser(getUser());
    window.addEventListener(AUTH_STORAGE_EVENT, sync);
    window.addEventListener("storage", sync);
    return () => {
      window.removeEventListener(AUTH_STORAGE_EVENT, sync);
      window.removeEventListener("storage", sync);
    };
  }, []);

  return user;
}
