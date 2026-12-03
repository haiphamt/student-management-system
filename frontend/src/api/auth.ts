import client from "./client";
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

export async function login(payload: LoginRequest): Promise<LoginResponse> {
  const { data } = await client.post<ResponseWrapper<LoginResponse>>(
    "/v1/auth/login",
    payload
  );
  return data.data;
}

export async function changeInitialPassword(payload: InitialPasswordRequest): Promise<TokenResponse> {
  const { data } = await client.post<ResponseWrapper<TokenResponse>>("/v1/auth/change-initial-password", payload);
  return data.data;
}

export async function getActor(): Promise<Actor> {
  const { data } = await client.get<ResponseWrapper<Actor>>("/v1/auth/me");
  return data.data;
}
