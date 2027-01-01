import { Alert, Button, Descriptions, Empty, Select, Space, Spin, Table, Tag } from "antd";
import { Link } from "react-router-dom";
import dayjs from "dayjs";
import { useCallback, useState } from "react";
import { getPersonalGrades, getStudentHistory, type PersonalSubject } from "../api/workflow";
import { levels } from "./school/annualDecisionLabels";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import { displayStudentCode, GENDER_LABEL, STATUS_LABEL } from "../types";

const outcomeLabels = { PASS: "Đạt", FAIL: "Chưa đạt", EXEMPT: "Miễn" };

const assessmentLabels = new Map([
  ["Thường xuyên", "TX"], ["Giữa kỳ", "GK"], ["Cuối kỳ", "CK"],
]);

const subjectLabels = new Map([
  ["Địa", "Địa lý"], ["Hóa", "Hóa học"], ["Lý", "Vật lý"],
  ["Sinh", "Sinh học"], ["Sử", "Lịch sử"], ["Văn", "Ngữ văn"],
]);

export default function PersonalPage({ studentId, initialYear }: { studentId?: number; initialYear?: string }) {
  const load = useCallback(() => studentId == null ? getPersonalGrades() : getStudentHistory(studentId), [studentId]);
  const profile = useRemote(load, "Không tải được quá trình học tập");
  const [showDetails, setShowDetails] = useState(studentId == null);
  const [room, setRoom] = useState<number>();
  const { student, grades, classes } = profile.value ?? {};
  const placement = classes?.find(item => item.classTermId === room) ?? classes?.find(item => item.year === initialYear) ?? classes?.[0];
  const attempts = (grades ?? []).filter(g => g.classTermId === placement?.classTermId);
  const legend = [...assessmentLabels].filter(([name]) => attempts.some(g => g.scoreType === name))
    .map(([name, code]) => `${code} là ${name.toLocaleLowerCase("vi")}`);
  const content = <>
    {profile.loading && <Spin />}
    {profile.error && <Alert title={profile.error} type="error" showIcon />}
    {student && <>
      <div className="sms-study-tools">
        <Space wrap>
          <strong>Năm học và lớp</strong>
          <Select aria-label="Chọn học kỳ và lớp" value={placement?.classTermId} onChange={setRoom}
            placeholder="Chưa có lớp" options={classes?.map(c => ({
              value: c.classTermId, label: `${c.year} · Học kỳ ${c.term} · ${c.className}`
            }))} />
        </Space>
        {studentId != null && <Button type="link" aria-expanded={showDetails}
          onClick={() => setShowDetails(value => !value)}>{showDetails ? "Thu gọn hồ sơ" : "Xem hồ sơ cá nhân"}</Button>}
        {!studentId && placement && <Link to="/me/results">Xem phiếu kết quả học tập</Link>}
      </div>
      <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }} items={[
        ...(showDetails ? [
          { key: "id", label: "Mã học sinh", children: displayStudentCode(student) },
          { key: "name", label: "Họ và tên", children: student.name },
        ] : []),
        { key: "class", label: "Lớp", children: placement?.className ?? "Chưa xếp lớp" },
        { key: "homeroom", label: "Giáo viên chủ nhiệm", children: placement?.homeroomTeacher ?? "—" },
        { key: "size", label: "Sĩ số lớp", children: placement?.size ?? "—" },
        { key: "semester", label: "Học kỳ", children: placement ? `HK${placement.term} · ${placement.year}` : "—" },
        { key: "attendance", label: "Số buổi nghỉ", children: placement?.attendance?.recorded
          ? `${placement.attendance.excused} có phép · ${placement.attendance.unexcused} không phép` : "Chưa có điểm danh" },
        { key: "conduct", label: "Rèn luyện", children: placement?.conduct
          ? [levels[placement.conduct.level],placement.conduct.comment].filter(Boolean).join(" · ") : "Chưa có kết quả" },
        ...(showDetails ? [
          { key: "dob", label: "Ngày sinh", children: dayjs(student.dob).format("DD/MM/YYYY") },
          { key: "gender", label: "Giới tính", children: GENDER_LABEL[student.gender] },
          { key: "email", label: "Email", children: student.email },
          { key: "status", label: "Trạng thái", children: STATUS_LABEL[student.status] },
          { key: "address", label: "Địa chỉ", children: student.address },
        ] : []),
      ]} />
      {!!placement?.subjects?.length && <section>
        <h3 style={{ marginTop: 20, fontSize: 16 }}>Kết quả học tập · {placement.subjects.filter(subject => subject.outcome).length}/{placement.subjects.length} môn đã công bố kết quả</h3>
        <p style={{ color: "#505862" }}>
          {legend.length > 0 && legend.join(", ") + ". "}Dấu – là chưa có điểm.
          {placement.subjects.some(s => s.selected?.length) && " Dấu ✓ chỉ những điểm cao nhất được chọn."}
        </p>
        <Table<PersonalSubject> rowKey="id" size="small" pagination={false} scroll={{ x: 830 }}
          dataSource={placement.subjects} columns={[
            { title: "Môn học", width: "19%", render: (_, row) => subjectLabels.get(row.name) ?? row.name },
            { title: "Giáo viên bộ môn", width: "20%", render: (_, row) => row.teachers.join(", ") || "—" },
            { title: "Điểm từng lần kiểm tra", render: (_, row) => {
              const scores = attempts.filter(g => g.subjectId === row.id);
              if (row.qualitative) return "Nhận xét";
              if (!scores.length) return "–";
              return scores.map((g,i) => <span key={g.sheetId} style={{ display:"inline-block", marginRight:5 }}>
                {assessmentLabels.get(g.scoreType) ?? g.scoreType} {g.columnNo} · <strong>{g.score?.toLocaleString("vi-VN") ?? "–"}</strong>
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
  </>;
  return studentId != null ? content : <PageCard title="Hồ sơ và điểm của tôi">{content}</PageCard>;
}
