import axios from "axios";
import { getToken, clearToken } from "../auth/storage";

const baseURL = import.meta.env.VITE_API_BASE_URL || "/";

// Password authentication must not send or invalidate a previous session.
export const publicClient = axios.create({ baseURL, timeout: 15_000 });

const client = axios.create({
  baseURL,
});

// Attach the JWT to every request once the user is logged in.
client.interceptors.request.use((config) => {
  const token = getToken();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// If the token is rejected, drop it and bounce back to the login screen.
client.interceptors.response.use(
  (response) => response,
  (error) => {
    const token = getToken();
    if (error.response?.status === 401 && token && error.config?.headers.Authorization === `Bearer ${token}`) {
      clearToken();
      if (window.location.pathname !== "/auth/login") {
        window.location.assign("/auth/login");
      }
    }
    return Promise.reject(error);
  }
);

export default client;
