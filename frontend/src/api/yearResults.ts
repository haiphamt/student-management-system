import { read } from "./requests";

type YearOption = { id: number; year: string; current: boolean };
type SemesterOption = { id: number; schoolYearId: number; term: number };
type AnnualRoom = { gradeId: number; grade: number; className: string };
type ReportTotals = {
  total: number;
  complete: number;
  missing: number;
  completionRate: number | null;
  average: number | null;
};

export type AnnualReportRow = AnnualRoom & ReportTotals;
export type AnnualReport = ReportTotals & {
  schoolYearId: number;
  year: string;
  classes: AnnualRoom[];
  subjects: { subjectId: string; subjectName: string }[];
  rows: AnnualReportRow[];
};

export type ResultSlip = {
  studentId: number;
  studentCode: string;
  studentName: string;
  schoolYearId: number;
  year: string;
  semesterId: number | null;
  terms: { semesterId: number; term: number; className: string }[];
  subjects: {
    subjectId: string;
    subjectName: string;
    semester1: number | null;
    semester2: number | null;
    annualAverage: number | null;
  }[];
};

const base = "/v1/workflow/reports";

export function getResultPeriods() {
  return read<{ years: YearOption[]; semesters: SemesterOption[] }>(`${base}/periods`);
}

export function getAnnualReport(schoolYearId: number, filters?: { gradeId?: number; className?: string; subjectId?: string }) {
  return read<AnnualReport>(`${base}/year`, { schoolYearId, ...filters });
}

export function findResultStudents(schoolYearId: number, keyword: string) {
  return read<{ content: { id: number; studentCode: string; name: string; className: string | null }[]; totalItems: number }>(
    `${base}/students`, { schoolYearId, keyword, page: 0, size: 20 },
  );
}

export function getResultSlip(schoolYearId: number, semesterId: number | undefined, studentId: number | undefined) {
  const path = studentId == null ? `${base}/my-results` : `${base}/students/${studentId}/results`;
  return read<ResultSlip>(path, { schoolYearId, semesterId });
}
