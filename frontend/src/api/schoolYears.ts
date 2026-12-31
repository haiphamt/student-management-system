import client from "./client";
import { create, read, remove, update } from "./requests";
import type {
  ClassInfo,
  ResponseWrapper,
  SchoolYear,
  SchoolYearDetail,
  Semester,
} from "../types";

export function getSchoolCalendar() {
  return read<{ years: SchoolYear[]; semesters: Semester[] }>("/v1/school-year/calendar");
}

export async function getSchoolYears(): Promise<SchoolYear[]> {
  const { data } = await client.get<ResponseWrapper<SchoolYear[]>>(
    "/v1/school-year"
  );
  return data.data;
}

export async function getSchoolYear(id: number): Promise<SchoolYearDetail> {
  const { data } = await client.get<ResponseWrapper<SchoolYearDetail>>(
    `/v1/school-year/${id}`
  );
  return data.data;
}

export async function createSchoolYear(payload: {
  year: string;
  current: boolean;
}): Promise<SchoolYear> {
  const { data } = await client.post<ResponseWrapper<SchoolYear>>(
    "/v1/school-year",
    payload
  );
  return data.data;
}

export async function updateSchoolYear(
  id: number,
  payload: { year: string; current: boolean }
): Promise<SchoolYear> {
  const { data } = await client.put<ResponseWrapper<SchoolYear>>(
    `/v1/school-year/${id}`,
    payload
  );
  return data.data;
}

export async function addClassToYear(
  yearId: number,
  payload: { grade: number; name: string }
): Promise<SchoolYearDetail> {
  const { data } = await client.post<ResponseWrapper<SchoolYearDetail>>(
    `/v1/school-year/${yearId}/class`,
    payload
  );
  return data.data;
}

export async function updateClassInYear(
  yearId: number,
  classId: number,
  payload: { name: string }
): Promise<SchoolYearDetail> {
  const { data } = await client.put<ResponseWrapper<SchoolYearDetail>>(
    `/v1/school-year/${yearId}/class/${classId}`,
    payload
  );
  return data.data;
}

export type SemesterSubject = { id: number; semesterId: number; subjectId: string; name: string; weight: number };

export const getSemesters = (yearId: number) => read<Semester[]>(`/v1/school-year/${yearId}/semesters`);
export const getSemesterClasses = (id: number) => read<ClassInfo[]>(`/v1/school-year/semesters/${id}/classes`);
export const getSemesterSubjects = (id: number) => read<SemesterSubject[]>(`/v1/school-year/semesters/${id}/subjects`);
export const addSemesterSubject = (id: number, body: { subjectId: string; weight?: number }) =>
  create<SemesterSubject>(`/v1/school-year/semesters/${id}/subjects`, body);
export const removeSemesterSubject = (id: number, subjectId: number) => remove<void>(`/v1/school-year/semesters/${id}/subjects/${subjectId}`);
export const saveSemester = (id: number, body: Omit<Semester, "id" | "schoolYearId" | "term" | "subjectFormula">
  & { clearGradeEntryDeadline?: boolean }) =>
  update<Semester>(`/v1/school-year/semesters/${id}`, body);

export async function removeClassFromYear(
  yearId: number,
  classId: number
): Promise<SchoolYearDetail> {
  const { data } = await client.delete<ResponseWrapper<SchoolYearDetail>>(
    `/v1/school-year/${yearId}/class/${classId}`
  );
  return data.data;
}
