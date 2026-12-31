import { read } from "./requests";

type YearOption = { id: number; year: string; current: boolean };
type SemesterOption = { id: number; schoolYearId: number; term: number; status: string };
type AnnualRoom = { gradeId: number; grade: number; className: string };
type ReportTotals = {
  total: number;
  complete: number;
  missing: number;
  completionRate: number | null;
  average: number | null;
};

export type Pupil = { studentId: number; studentCode: string; name: string; className: string };
export type YearPupil = Pupil & {
  grade: number; complete: boolean; average: number | null; missingFirst: string[]; missingSecond: string[];
};
export type DecisionPupil = Pupil & {
  grade: number; learning: string | null; conduct: string | null; award: string | null; result: string | null;
  excused: number | null; unexcused: number | null;
};
export type AnnualReportRow = AnnualRoom & ReportTotals;
export type AnnualReport = ReportTotals & {
  schoolYearId: number;
  year: string;
  classes: AnnualRoom[];
  subjects: { subjectId: string; subjectName: string }[];
  rows: AnnualReportRow[];
  students: YearPupil[];
};

export type DecisionTotals = {
  learningGood: number; fair: number; pass: number; fail: number; unrated: number;
  confirmed: number; good: number; excellent: number; promoted: number; completed: number; notPromoted: number;
};
export type DecisionGroup = { grade: number; className: string | null; totals: DecisionTotals };
export type DecisionReport = { classes: DecisionGroup[]; grades: DecisionGroup[]; total: DecisionTotals; students: DecisionPupil[] };

export type ResultSlip = {
  studentId: number;
  studentCode: string;
  studentName: string;
  schoolYearId: number;
  year: string;
  semesterId: number | null;
  decision: DecisionPupil | null;
  projectedLearning: string | null;
  conduct: { level: string; comment: string | null } | null;
  terms: { semesterId: number; term: number; className: string }[];
  subjects: {
    subjectId: string;
    subjectName: string;
    semester1: number | null;
    semester2: number | null;
    annualAverage: number | null;
    semester1Outcome: string | null;
    semester2Outcome: string | null;
    annualOutcome: string | null;
  }[];
};

const base = "/v1/workflow/reports";

export function getResultPeriods() {
  return read<{ years: YearOption[]; semesters: SemesterOption[] }>(`${base}/periods`);
}

export function getAnnualReport(schoolYearId: number, filters?: { gradeId?: number; className?: string; subjectId?: string }) {
  return read<AnnualReport>(`${base}/year`, { schoolYearId, ...filters });
}

export function getDecisionReport(schoolYearId: number, gradeId?: number, className?: string) {
  return read<DecisionReport>(`${base}/year/decisions`, { schoolYearId, gradeId, className });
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
