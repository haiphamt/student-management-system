import { useCallback, useEffect, useState, type ReactNode } from "react";
import { getActor } from "../api/auth";
import { clearToken, getToken, setToken } from "./storage";
import { AuthContext } from "./context";
import type { Actor } from "./access";

export default function AuthProvider({ children }: { children: ReactNode }) {
  const [actor, setActor] = useState<Actor | null>(null);
  const [loading, setLoading] = useState(() => Boolean(getToken()));

  const refresh = useCallback(async () => {
    const token = getToken();
    if (!token) return;
    try {
      const user = await getActor();
      if (getToken() === token) setActor(user);
    } catch {
      if (getToken() === token) {
        clearToken();
        setActor(null);
      }
    } finally {
      if (getToken() === token || !getToken()) setLoading(false);
    }
  }, []);

  useEffect(() => {
    const refreshOnFocus = () => void refresh();
    const initialRefresh = window.setTimeout(refreshOnFocus, 0);
    window.addEventListener("focus", refreshOnFocus);
    return () => {
      window.clearTimeout(initialRefresh);
      window.removeEventListener("focus", refreshOnFocus);
    };
  }, [refresh]);

  const start = (token: string, user: Actor) => {
    setToken(token);
    setActor(user);
    setLoading(false);
  };
  const end = () => {
    clearToken();
    setActor(null);
    setLoading(false);
  };

  return <AuthContext.Provider value={{ actor, loading, start, end, refresh }}>{children}</AuthContext.Provider>;
}
