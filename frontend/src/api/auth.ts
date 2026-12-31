import client, { publicClient } from "./client";
import type { Actor } from "../auth/access";

export interface LoginRequest {
  username: string;
  password: string;
}

export interface TokenResponse {
  mustChangePassword: false;
  token: string;
  expiresIn: number;
  user: Actor;
}

type LoginResponse = TokenResponse | { mustChangePassword: true };
type InitialPasswordRequest = LoginRequest & { newPassword: string };

interface ResponseWrapper<T> {
  statusCode: number;
  message: string;
  data: T;
}

export function warmUpLogin() {
  // Start the API and database connection in parallel with filling in the form.
  // Never wait for this optional request or retry a password submission.
  void publicClient.get("/health", { timeout: 8_000 }).catch(() => {});
}

export async function login(payload: LoginRequest): Promise<LoginResponse> {
  const { data } = await publicClient.post<ResponseWrapper<LoginResponse>>(
    "/v1/auth/login",
    payload
  );
  return data.data;
}

export async function changeInitialPassword(payload: InitialPasswordRequest): Promise<TokenResponse> {
  const { data } = await publicClient.post<ResponseWrapper<TokenResponse>>("/v1/auth/change-initial-password", payload);
  return data.data;
}

export async function getActor(): Promise<Actor> {
  const { data } = await client.get<ResponseWrapper<Actor>>("/v1/auth/me");
  return data.data;
}
