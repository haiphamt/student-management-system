import dayjs from "dayjs";
import { useCallback } from "react";
import { getSchoolCalendar, getSemesterClasses } from "../api/schoolYears";
import { useRemote } from "./useRemote";

export function useSchoolClasses(yearId?: number, semesterId?: number, enabled = true) {
  const calendar = useRemote(enabled ? getSchoolCalendar : null, "Không tải được năm học và học kỳ");
  const years = { ...calendar, value: calendar.value?.years };
  const year = years.value?.find((item) => item.id === yearId)
    ?? years.value?.find((item) => item.current)
    ?? years.value?.[0];
  const semesters = { ...calendar, value: calendar.value?.semesters.filter((item) => item.schoolYearId === year?.id) };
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
