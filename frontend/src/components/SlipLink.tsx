import { Link } from "react-router-dom";

export default function SlipLink({ yearId, studentId, semesterId }: {
  yearId: number; studentId: number; semesterId?: number;
}) {
  const query = new URLSearchParams({ year: String(yearId), student: String(studentId) });
  if (semesterId != null) query.set("semester", String(semesterId));
  return <Link to={"/summary/student?" + query} target="_blank" rel="noopener noreferrer">Xem phiếu</Link>;
}
