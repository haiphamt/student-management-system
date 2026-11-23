import { useEffect, useState } from "react";
import { problem } from "../api/requests";

interface Remote<T> { value: T | undefined; loading: boolean; error: string | undefined }

export function useRemote<T>(load: (() => Promise<T>) | null, message: string, revision = 0): Remote<T> {
  const [state, setState] = useState<(Remote<T> & { load: typeof load; revision: number }) | null>(null);

  useEffect(() => {
    if (!load) return;
    let active = true;
    void load().then(
      (value) => { if (active) setState({ value, loading: false, error: undefined, load, revision }); },
      (error) => { if (active) setState({ value: undefined, loading: false, error: problem(error, message), load, revision }); },
    );
    return () => { active = false; };
  }, [load, message, revision]);

  if (state?.load === load && state.revision === revision) return state;
  return { value: undefined, loading: Boolean(load), error: undefined };
}
