import dayjs from "dayjs";
import { useCallback } from "react";
import { getSchoolYears, getSemesterClasses, getSemesters } from "../api/schoolYears";
import { useRemote } from "./useRemote";

export function useSchoolClasses(yearId?: number, semesterId?: number, enabled = true) {
  const years = useRemote(enabled ? getSchoolYears : null, "Không tải được danh sách năm học");
  const year = years.value?.find((item) => item.id === yearId)
    ?? years.value?.find((item) => item.current)
    ?? years.value?.[0];
  const activeYearId = year?.id;
  const loadSemesters = useCallback(() => getSemesters(activeYearId!), [activeYearId]);
  const semesters = useRemote(activeYearId == null ? null : loadSemesters, "Không tải được học kỳ");
  const today = dayjs().format("YYYY-MM-DD");
  const semester = semesters.value?.find((item) => item.id === semesterId)
    ?? semesters.value?.find((item) => item.startDate <= today && today <= item.endDate)
    ?? semesters.value?.find((item) => item.status === "OPEN")
    ?? semesters.value?.find((item) => item.status === "PLANNED")
    ?? semesters.value?.at(-1);
  const activeSemesterId = semester?.id;
  const loadClasses = useCallback(() => getSemesterClasses(activeSemesterId!), [activeSemesterId]);
  const classes = useRemote(activeSemesterId == null ? null : loadClasses, "Không tải được danh sách lớp");
  return { years, year, semesters, semester, classes };
}
