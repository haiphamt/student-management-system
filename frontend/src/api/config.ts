import { create, read } from "./requests";
import axios from "axios";
import client from "./client";
import type { Grade, ResponseWrapper, ScoreType, Subject } from "../types";

// ---- Numeric regulations (min/max age, pass score, max class size) ----
async function getInt(path: string): Promise<number> {
  const { data } = await client.get<ResponseWrapper<number>>(`/v1/config/${path}`);
  return data.data;
}
async function putInt(path: string, value: number): Promise<number> {
  const { data } = await client.put<ResponseWrapper<number>>(
    `/v1/config/${path}`,
    JSON.stringify(value),
    { headers: { "Content-Type": "application/json" } }
  );
  return data.data;
}

export const getMinAge = () => getInt("minage");
export const updateMinAge = (v: number) => putInt("minage", v);
export const getMaxAge = () => getInt("maxage");
export const updateMaxAge = (v: number) => putInt("maxage", v);
export const getMinScorePass = () => getInt("minscorepass");
export const updateMinScorePass = (v: number) => putInt("minscorepass", v);
export const getTermPass = () => getInt("termpassscore");
export const updateTermPass = (value: number) => putInt("termpassscore", value);
interface OpenRules {
  year: string;
  term: number;
  minAge: number;
  maxAge: number;
  maxClassSize: number;
  subjectPassScore: number;
  termPassScore: number;
}
export const getOpenRules = () => read<OpenRules[]>("/v1/config/open-rules");
export const getMaxTotal = () => getInt("maxtotal");
export const updateMaxTotal = (v: number) => putInt("maxtotal", v);

// ---- Grades (khối) ----
export async function getGrades(): Promise<Grade[]> {
  const { data } = await client.get<ResponseWrapper<Grade[]>>("/v1/config/grade");
  return data.data;
}
export async function addGrade(grade: number): Promise<Grade[]> {
  const { data } = await client.post<ResponseWrapper<Grade[]>>(
    "/v1/config/grade",
    grade
  );
  return data.data;
}
export async function updateGrade(id: number, grade: number): Promise<Grade[]> {
  const { data } = await client.put<ResponseWrapper<Grade[]>>(
    `/v1/config/grade/${id}`,
    grade
  );
  return data.data;
}
export async function deleteGrade(id: number): Promise<Grade[]> {
  const { data } = await client.delete<ResponseWrapper<Grade[]>>(
    `/v1/config/grade/${id}`
  );
  return data.data;
}

// ---- Subjects (môn học) ----
export async function getSubjects(): Promise<Subject[]> {
  const { data } = await client.get<ResponseWrapper<Subject[]>>(
    "/v1/config/subject"
  );
  return data.data;
}
export const getInactiveSubjects = () => read<Subject[]>("/v1/config/subject", { active: false });
export const restoreSubject = (id: string) => create<Subject[]>("/v1/config/subject/" + encodeURIComponent(id) + "/restore");
export async function addSubject(payload: Subject): Promise<Subject[]> {
  const { data } = await client.post<ResponseWrapper<Subject[]>>(
    "/v1/config/subject",
    payload
  );
  return data.data;
}
export async function updateSubject(
  id: string,
  payload: { subject: string; efficient: number }
): Promise<Subject[]> {
  const { data } = await client.put<ResponseWrapper<Subject[]>>(
    `/v1/config/subject/${encodeURIComponent(id)}`,
    payload
  );
  return data.data;
}
export async function deleteSubject(id: string): Promise<Subject[]> {
  const { data } = await client.delete<ResponseWrapper<Subject[]>>(
    `/v1/config/subject/${encodeURIComponent(id)}`
  );
  return data.data;
}

// ---- Score types (loại điểm / cột điểm) ----
export async function getScoreTypes(): Promise<ScoreType[]> {
  const load = () => client.get<ResponseWrapper<ScoreType[]>>("/v1/config/scoreType", { timeout: 8000 });
  const { data } = await load().catch(async (error: unknown) => {
    if (!axios.isAxiosError(error) || axios.isCancel(error)
      || (error.response && ![502, 503, 504].includes(error.response.status))) throw error;
    await new Promise((resolve) => window.setTimeout(resolve, 400));
    return load();
  });
  return data.data;
}
export async function addScoreType(payload: {
  type: string;
  weight: number;
}): Promise<ScoreType[]> {
  const { data } = await client.post<ResponseWrapper<ScoreType[]>>(
    "/v1/config/scoreType",
    payload
  );
  return data.data;
}
export async function updateScoreType(
  id: number,
  payload: { type: string; weight: number }
): Promise<ScoreType[]> {
  const { data } = await client.put<ResponseWrapper<ScoreType[]>>(
    `/v1/config/scoreType/${id}`,
    payload
  );
  return data.data;
}
export async function deleteScoreType(id: number): Promise<ScoreType[]> {
  const { data } = await client.delete<ResponseWrapper<ScoreType[]>>(
    `/v1/config/scoreType/${id}`
  );
  return data.data;
}
