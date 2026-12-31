import client from "./client";
import { getToken } from "../auth/storage";
import { create, read, remove, update } from "./requests";
import type {
  ClassInfo,
  ResponseWrapper,
  SchoolYear,
  SchoolYearDetail,
  Semester,
} from "../types";

type Calendar = { years: SchoolYear[]; semesters: Semester[] };
let pendingCalendar: { token: string; request: Promise<Calendar> } | undefined;

function loadCalendar() {
  return client.get<ResponseWrapper<Calendar>>("/v1/school-year/calendar", { timeout: 8000 })
    .then(({ data }) => data.data);
}

// Only prepare the calendar. Student records and class lists always load on demand.
export function prepareCalendar() {
  const token = getToken();
  if (!token || pendingCalendar?.token === token) return;
  const request = loadCalendar();
  pendingCalendar = { token, request };
  const discard = () => {
    if (pendingCalendar?.request === request) pendingCalendar = undefined;
  };
  request.catch(discard);
  window.setTimeout(discard, 15_000);
}

export function getSchoolCalendar() {
  const prepared = pendingCalendar;
  pendingCalendar = undefined;
  if (prepared && prepared.token === getToken()) return prepared.request;
  return loadCalendar();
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
  pendingCalendar = undefined;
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
  pendingCalendar = undefined;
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

export type SemesterSubject = { id: number; semesterId: number; subjectId: string; name: string; weight: number; qualitative: boolean };

export const getSemesters = (yearId: number) => read<Semester[]>(`/v1/school-year/${yearId}/semesters`);
export const getSemesterClasses = (id: number) => read<ClassInfo[]>(`/v1/school-year/semesters/${id}/classes`);
export const getSemesterSubjects = (id: number) => read<SemesterSubject[]>(`/v1/school-year/semesters/${id}/subjects`);
export const addSemesterSubject = (id: number, body: { subjectId: string; weight?: number }) =>
  create<SemesterSubject>(`/v1/school-year/semesters/${id}/subjects`, body);
export const removeSemesterSubject = (id: number, subjectId: number) => remove<void>(`/v1/school-year/semesters/${id}/subjects/${subjectId}`);
export const saveSemester = async (id: number, body: Omit<Semester, "id" | "schoolYearId" | "term" | "subjectFormula">
  & { clearGradeEntryDeadline?: boolean }) => {
  const saved = await update<Semester>(`/v1/school-year/semesters/${id}`, body);
  pendingCalendar = undefined;
  return saved;
};

export async function removeClassFromYear(
  yearId: number,
  classId: number
): Promise<SchoolYearDetail> {
  const { data } = await client.delete<ResponseWrapper<SchoolYearDetail>>(
    `/v1/school-year/${yearId}/class/${classId}`
  );
  return data.data;
}
