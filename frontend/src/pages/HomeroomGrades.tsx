import { Alert, Button, Input, Modal, Space, Table, Tag } from "antd";
import type { ColumnsType } from "antd/es/table";
import { useCallback, useState } from "react";
import type { Standing } from "../api/workflow";
import { read } from "../api/requests";
import { useRemote } from "../components/useRemote";

interface GradeSubject { id: number; name: string; qualitative: boolean }
interface GradeMark { label: string; score: number | null; finalized: boolean }
interface SubjectGrade { subjectId: number; average: number | null; outcome: string | null; marks: GradeMark[] }
interface GradePupil { standing?: Standing; id: number; code: string; name: string; grades: SubjectGrade[] }
interface ClassGrades { subjects: GradeSubject[]; pupils: GradePupil[] }

const number = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const outcomes: Record<string, string> = { PASS: "Đạt", FAIL: "Chưa đạt", EXEMPT: "Miễn" };

function gradeText(grade?: SubjectGrade) {
  if (grade?.outcome) return outcomes[grade.outcome];
  return grade?.average == null ? "–" : number.format(grade.average);
}

export default function HomeroomGrades({ classId }: { classId: number }) {
  const load = useCallback(() => read<ClassGrades>(`/v1/homeroom/${classId}/grades`), [classId]);
  const grades = useRemote(load, "Không tải được bảng điểm lớp");
  const [search, setSearch] = useState("");
  const [selected, select] = useState<GradePupil>();
  const subjects = grades.value?.subjects ?? [];
  const query = search.trim().toLocaleLowerCase("vi");
  const pupils = grades.value?.pupils.filter((pupil) =>
    !query || pupil.name.toLocaleLowerCase("vi").includes(query) || pupil.code.toLowerCase().includes(query)) ?? [];
  const columns: ColumnsType<GradePupil> = [
    { title: "MSHS", dataIndex: "code", width: 108 },
    { title: "Họ và tên", dataIndex: "name", width: 190, render: (_, pupil) =>
      <Button type="link" onClick={() => select(pupil)} style={{ paddingInline: 0, whiteSpace: "normal", height: "auto", textAlign: "left" }}>
        {pupil.name}
      </Button> },
    { title: "TB học kỳ", width: 110, align: "right", render: (_, p) => p.standing ? number.format(p.standing.average) : "–" },
    { title: "Hạng lớp", width: 110, align: "center", render: (_, p) => p.standing?.rank ?? "–",
      sorter: (a,b) => (a.standing?.rank ?? Infinity) - (b.standing?.rank ?? Infinity) },
    ...subjects.map((subject, index) => ({
      title: subject.name, key: subject.id, align: "center" as const, width: subject.name.length > 16 ? 155 : 95,
      render: (_: unknown, pupil: GradePupil) => gradeText(pupil.grades[index]),
    })),
  ];

  const details = subjects.map((subject, index) => ({ subject, grade: selected?.grades[index] }));
  return <>
    {grades.error && <Alert type="error" title={grades.error} style={{ marginBottom: 12 }} />}
    <Input aria-label="Tìm học sinh" placeholder="Tìm theo mã hoặc họ tên" allowClear
      value={search} onChange={(event) => setSearch(event.target.value)} style={{ maxWidth: 300, marginBottom: 12 }} />
    <p>Hạng tham khảo theo điểm trung bình học kỳ đã công bố. Học sinh bằng điểm cùng hạng, thiếu điểm sẽ để trống.</p>
    <Table<GradePupil> rowKey="id" columns={columns} dataSource={pupils} loading={grades.loading}
      scroll={{ x: "max-content" }} size="small" locale={{ emptyText: query ? "Không tìm thấy học sinh" : "Chưa có danh sách học sinh trong học kỳ" }} />
    <Modal title={selected ? `${selected.name} · ${selected.code}` : "Điểm chi tiết"} open={!!selected}
      onCancel={() => select(undefined)} footer={<Button onClick={() => select(undefined)}>Đóng</Button>} width={900}>
      <Table<(typeof details)[number]> rowKey={(row) => row.subject.id} dataSource={details} size="small" pagination={false}
        columns={[
          { title: "Môn học", render: (_, row) => row.subject.name, width: "28%" },
          { title: "Điểm thành phần", render: (_, row) => row.grade?.marks.length ? <Space wrap size={[6, 4]}>
            {row.grade.marks.map((mark, index) => <Tag key={index} color={mark.finalized ? "default" : "gold"}>
              {mark.label} · {mark.score == null ? "Chưa nhập" : number.format(mark.score)}
              {!mark.finalized && mark.score != null ? " (chưa chốt)" : ""}
            </Tag>)}
          </Space> : "–" },
          { title: "Kết quả môn", render: (_, row) => gradeText(row.grade), align: "center", width: 130 },
        ]} scroll={{ x: 580 }} />
    </Modal>
  </>;
}
