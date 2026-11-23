import axios from "axios";
import { getToken, clearToken } from "../auth/storage";

const baseURL = import.meta.env.VITE_API_BASE_URL || "/";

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
    if (error.response?.status === 401) {
      clearToken();
      if (window.location.pathname !== "/auth/login") {
        window.location.assign("/auth/login");
      }
    }
    return Promise.reject(error);
  }
);

export default client;
