import { Alert, Descriptions, Empty, Select, Space, Spin, Table, Tag } from "antd";
import { Link } from "react-router-dom";
import dayjs from "dayjs";
import { useCallback, useState } from "react";
import { getPersonalGrades, getStudentHistory, type PersonalSubject } from "../api/workflow";
import { levels } from "./school/annualDecisionLabels";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import { displayStudentCode, GENDER_LABEL, STATUS_LABEL } from "../types";

const outcomeLabels = { PASS: "Đạt", FAIL: "Chưa đạt", EXEMPT: "Miễn" };

const subjectLabels = new Map([
  ["Địa", "Địa lý"], ["Hóa", "Hóa học"], ["Lý", "Vật lý"],
  ["Sinh", "Sinh học"], ["Sử", "Lịch sử"], ["Văn", "Ngữ văn"],
]);

export default function PersonalPage({ studentId }: { studentId?: number }) {
  const load = useCallback(() => studentId == null ? getPersonalGrades() : getStudentHistory(studentId), [studentId]);
  const profile = useRemote(load, "Không tải được quá trình học tập");
  const [room, setRoom] = useState<number>();
  const { student, grades, classes } = profile.value ?? {};
  const placement = classes?.find(item => item.classTermId === room) ?? classes?.[0];
  const attempts = (grades ?? []).filter(g => g.classTermId === placement?.classTermId);
  return <PageCard title={studentId ? "Quá trình học tập" : "Hồ sơ và điểm của tôi"}>
    {profile.loading && <Spin />}
    {profile.error && <Alert title={profile.error} type="error" showIcon />}
    {student && <>
      <Space wrap style={{ marginBottom: 16 }}>
        <strong>Năm học và lớp</strong>
        <Select aria-label="Chọn học kỳ và lớp" value={placement?.classTermId} onChange={setRoom}
          placeholder="Chưa có lớp" style={{ minWidth: 260 }} options={classes?.map(c => ({
            value: c.classTermId, label: `${c.year} · Học kỳ ${c.term} · ${c.className}`
          }))} />
        {!studentId && placement && <Link to="/me/results">Xem phiếu kết quả học tập</Link>}
      </Space>
      <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }} items={[
        { key: "id", label: "Mã học sinh", children: displayStudentCode(student) },
        { key: "name", label: "Họ và tên", children: student.name },
        { key: "class", label: "Lớp", children: placement?.className ?? "Chưa xếp lớp" },
        { key: "homeroom", label: "Giáo viên chủ nhiệm", children: placement?.homeroomTeacher ?? "—" },
        { key: "size", label: "Sĩ số lớp", children: placement?.size ?? "—" },
        { key: "semester", label: "Học kỳ", children: placement ? `HK${placement.term} · ${placement.year}` : "—" },
        { key: "attendance", label: "Số buổi nghỉ", children: placement?.attendance?.recorded
          ? `${placement.attendance.excused} có phép · ${placement.attendance.unexcused} không phép` : "Chưa có điểm danh" },
        { key: "conduct", label: "Rèn luyện", children: placement?.conduct
          ? [levels[placement.conduct.level],placement.conduct.comment].filter(Boolean).join(" · ") : "Chưa có kết quả" },
        { key: "dob", label: "Ngày sinh", children: dayjs(student.dob).format("DD/MM/YYYY") },
        { key: "gender", label: "Giới tính", children: GENDER_LABEL[student.gender] },
        { key: "email", label: "Email", children: student.email },
        { key: "status", label: "Trạng thái", children: STATUS_LABEL[student.status] },
        { key: "address", label: "Địa chỉ", children: student.address },
      ]} />
      {!!placement?.subjects?.length && <section style={{ marginBottom: 18 }}>
        <h4 style={{marginTop: 20}}>Kết quả học tập · {placement.subjects.filter(subject => subject.outcome).length}/{placement.subjects.length} môn có kết quả</h4>
        <p>Chỉ hiển thị điểm đã công bố. Dấu – là chưa có điểm. Dấu ✓ đánh dấu các lần được chọn khi lấy điểm cao nhất.</p>
        <Table<PersonalSubject> rowKey="id" size="small" pagination={false} scroll={{ x: 830 }}
          dataSource={placement.subjects} columns={[
            { title: "Môn học", width: "19%", render: (_, row) => subjectLabels.get(row.name) ?? row.name },
            { title: "Giáo viên bộ môn", width: "20%", render: (_, row) => row.teachers.join(", ") || "—" },
            { title: "Điểm từng lần kiểm tra", render: (_, row) => {
              const scores = attempts.filter(g => g.subjectId === row.id);
              if (row.qualitative) return "Nhận xét";
              if (!scores.length) return "–";
              return scores.map((g,i) => <span key={g.sheetId} style={{ display:"inline-block", marginRight:5 }}>
                {g.scoreType} {g.columnNo} · <strong>{g.score?.toLocaleString("vi-VN") ?? "–"}</strong>
                {row.selected?.includes(g.sheetId) && " ✓"}{i < scores.length-1 && ";"}
              </span>);
            } },
            { title: "TB môn", width: "10%", render: (_, row) => row.average == null ? "—" : row.average.toLocaleString("vi-VN") },
            { title: "Kết quả", width: "15%", render: (_, row) => row.outcome
              ? <Tag color={row.outcome === "PASS" ? "green" : row.outcome === "FAIL" ? "red" : "default"}>{outcomeLabels[row.outcome]}</Tag>
              : "Chưa có kết quả" },
          ]} />
      </section>}
      {!placement && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có lịch sử học tập" />}
    </>}
  </PageCard>;
}
