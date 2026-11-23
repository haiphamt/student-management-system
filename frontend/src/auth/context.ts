import { createContext, useContext } from "react";
import type { Actor } from "./access";

export interface Session {
  actor: Actor | null;
  loading: boolean;
  start: (token: string, actor: Actor) => void;
  end: () => void;
  refresh: () => Promise<void>;
}

export const AuthContext = createContext<Session | null>(null);

export function useSession(): Session {
  const context = useContext(AuthContext);
  if (!context) throw new Error("Thiếu phiên đăng nhập");
  return context;
}
