import axios from "axios";
import client from "./client";
import type { ResponseWrapper } from "../types";

export async function read<T>(path: string, params?: object): Promise<T> {
  const response = await client.get<ResponseWrapper<T>>(path, { params });
  return response.data.data;
}

export async function create<T>(path: string, body?: unknown): Promise<T> {
  const response = await client.post<ResponseWrapper<T>>(path, body);
  return response.data.data;
}

export async function update<T>(path: string, body: unknown): Promise<T> {
  const response = await client.put<ResponseWrapper<T>>(path, body);
  return response.data.data;
}

export async function remove<T>(path: string): Promise<T> {
  const response = await client.delete<ResponseWrapper<T>>(path);
  return response.data.data;
}

export function downloadWorkbook(file: Blob, filename: string) {
  const url = URL.createObjectURL(file);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function problem(error: unknown, fallback: string): string {
  if (!axios.isAxiosError<{ message?: string; detail?: string }>(error)) return fallback;
  return error.response?.data?.message || error.response?.data?.detail || fallback;
}
