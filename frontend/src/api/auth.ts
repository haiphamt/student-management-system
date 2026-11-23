import client from "./client";
import type { Actor } from "../auth/access";

// Mirrors the backend contract:
//   POST /v1/auth/login  { username, password }
//   -> { statusCode, message, data: { token, expiresIn } }
export interface LoginRequest {
  username: string;
  password: string;
}

export interface TokenResponse {
  token: string;
  expiresIn: number;
  user: Actor;
}

interface ResponseWrapper<T> {
  statusCode: number;
  message: string;
  data: T;
}

export async function login(payload: LoginRequest): Promise<TokenResponse> {
  const { data } = await client.post<ResponseWrapper<TokenResponse>>(
    "/v1/auth/login",
    payload
  );
  return data.data;
}

export async function getActor(): Promise<Actor> {
  const { data } = await client.get<ResponseWrapper<Actor>>("/v1/auth/me");
  return data.data;
}
