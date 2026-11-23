import { create } from "./requests";

export interface ImportIssue {
  sheet: string;
  row: number | null;
  message: string;
}

export interface ImportResult {
  canImport: boolean;
  committed: boolean;
  counts: Record<string, number>;
  issues: ImportIssue[];
}

export function importWorkbook(action: "preview" | "commit", file: File) {
  const form = new FormData();
  form.append("file", file);
  return create<ImportResult>(`/v1/import-data/${action}`, form);
}
