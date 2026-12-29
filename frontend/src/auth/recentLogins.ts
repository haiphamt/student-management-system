const key = "sms_recent_usernames";
const limit = 5;

export function recentLogins(): string[] {
  try {
    const items: unknown = JSON.parse(localStorage.getItem(key) ?? "[]");
    if (!Array.isArray(items)) return [];
    return items.filter((item) => typeof item === "string" && item.length > 0 && item.length <= 100).slice(0, limit);
  } catch {
    return [];
  }
}

export function updateRecentLogins(username: string, remember: boolean): string[] {
  const others = recentLogins().filter((name) => name.toLowerCase() !== username.toLowerCase());
  const names = remember ? [username, ...others].slice(0, limit) : others;
  try {
    if (names.length) localStorage.setItem(key, JSON.stringify(names));
    else localStorage.removeItem(key);
  } catch {
    // A disabled or full storage area must not interrupt sign-in.
  }
  return names;
}

// Only the browser's credential manager may persist a password.
export async function offerPasswordSave(username: string, password: string) {
  if (!window.isSecureContext || !navigator.credentials || !("PasswordCredential" in window)) return;
  try {
    const PasswordCredential = window.PasswordCredential as new (data: { id: string; password: string }) => Credential;
    await navigator.credentials.store(new PasswordCredential({ id: username, password }));
  } catch {
    // The browser can decline the request or use its own form autofill.
  }
}
