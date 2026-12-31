import { Alert, Descriptions, Empty, Grid, Select, Space, Spin, Table, Tag, type TableColumnsType } from "antd";
import { Link } from "react-router-dom";
import dayjs from "dayjs";
import { useState } from "react";
import { getPersonalGrades, type PersonalGrade, type PersonalSubject } from "../api/workflow";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import { displayStudentCode, GENDER_LABEL, STATUS_LABEL } from "../types";

const outcomeLabels = { PASS: "Đạt", FAIL: "Chưa đạt", EXEMPT: "Miễn" };

const subjectLabels = new Map([
  ["Địa", "Địa lý"], ["Hóa", "Hóa học"], ["Lý", "Vật lý"],
  ["Sinh", "Sinh học"], ["Sử", "Lịch sử"], ["Văn", "Ngữ văn"],
]);

interface SubjectRow {
  subject: string;
  scores: Map<string, number[]>;
}

interface TermGrades {
  label: string;
  rows: Map<string, SubjectRow>;
  types: Map<string, Set<number>>;
}

function groupGrades(grades: PersonalGrade[]) {
  const terms = new Map<string, TermGrades>();
  for (const { year, term, subjectName, scoreType, columnNo, score } of grades) {
    const label = `Năm học ${year} · Học kỳ ${term}`;
    const group: TermGrades = terms.get(label) ?? { label, rows: new Map(), types: new Map() };
    terms.set(label, group);
    const attempts = group.types.get(scoreType) ?? new Set<number>();
    group.types.set(scoreType, attempts.add(columnNo));
    const row: SubjectRow = group.rows.get(subjectName) ?? { subject: subjectName, scores: new Map() };
    group.rows.set(subjectName, row);
    const key = `${scoreType}:${columnNo}`;
    row.scores.set(key, [...(row.scores.get(key) ?? []), score]);
  }
  return [...terms.values()];
}

function TermTable({ group }: { group: TermGrades }) {
  const { md } = Grid.useBreakpoint();
  const subjectWidth = md ? 250 : 112;
  const columns: TableColumnsType<SubjectRow> = [{
    title: "Môn học", key: "subject", fixed: "left", width: subjectWidth, rowScope: "row",
    render: (_, row) => subjectLabels.get(row.subject) ?? row.subject,
  }];
  let width = subjectWidth;
  const order = new Set(["Thường xuyên", "Giữa kỳ", "Cuối kỳ", ...group.types.keys()]);
  for (const type of order) {
    const attempts = group.types.get(type);
    if (!attempts) continue;
    const single = attempts.size === 1 && attempts.has(1);
    const children: TableColumnsType<SubjectRow> = [...attempts].sort((a, b) => a - b).map((n) => {
      const key = `${type}:${n}`;
      return {
        title: single ? type : `Lần ${n}`, key, align: "center",
        render: (_, row) => row.scores.get(key)?.join(" / ") ?? "—",
      };
    });
    width += children.length * (md ? 105 : 80);
    if (single) columns.push(...children);
    else columns.push({ title: type, key: `group:${type}`, align: "center", children });
  }

  return <section aria-label={group.label} style={{ marginBottom: 16 }}>
    <h4 style={{ margin: "0 0 8px" }}>{group.label}</h4>
    <Table<SubjectRow> size="small" bordered rowKey="subject" pagination={false}
      scroll={{ x: width }} columns={columns} dataSource={[...group.rows.values()]} />
  </section>;
}

export default function PersonalPage() {
  const profile = useRemote(getPersonalGrades, "Không tải được hồ sơ và điểm cá nhân");
  const [year, setYear] = useState<string>();
  const [term, setTerm] = useState<number>();
  const { student, grades, classes } = profile.value ?? {};
  const placement = classes?.find((item) => (!year || item.year === year) && (term == null || item.term === term));
  const groups = groupGrades((grades ?? []).filter((g) =>
    (!year || g.year === year) && (term == null || g.term === term)));
  return <PageCard title="Hồ sơ và điểm của tôi">
    {profile.loading && <Spin />}
    {profile.error && <Alert title={profile.error} type="error" showIcon />}
    {student && <>
      <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }} items={[
        { key: "id", label: "Mã học sinh", children: displayStudentCode(student) },
        { key: "name", label: "Họ và tên", children: student.name },
        { key: "class", label: "Lớp", children: placement?.className ?? "Chưa xếp lớp" },
        { key: "homeroom", label: "Giáo viên chủ nhiệm", children: placement?.homeroomTeacher ?? "—" },
        { key: "size", label: "Sĩ số lớp", children: placement?.size ?? "—" },
        { key: "semester", label: "Học kỳ", children: placement ? `HK${placement.term} · ${placement.year}` : "—" },
        { key: "dob", label: "Ngày sinh", children: dayjs(student.dob).format("DD/MM/YYYY") },
        { key: "gender", label: "Giới tính", children: GENDER_LABEL[student.gender] },
        { key: "email", label: "Email", children: student.email },
        { key: "status", label: "Trạng thái", children: STATUS_LABEL[student.status] },
        { key: "address", label: "Địa chỉ", children: student.address },
      ]} />
      <h3>Điểm đã chốt</h3>
      <Space wrap style={{ marginBottom: 12 }}>
        <Select aria-label="Năm học" placeholder="Tất cả năm học" allowClear value={year} onChange={setYear} style={{ minWidth: 155 }} options={[...new Set([...(classes ?? []).map(item => item.year), ...(grades ?? []).map(item => item.year)])].map((y) => ({ value: y, label: y }))} />
        <Select aria-label="Học kỳ" placeholder="Tất cả học kỳ" allowClear value={term} onChange={setTerm} style={{ minWidth: 150 }} options={[1, 2].map((n) => ({ value: n, label: `Học kỳ ${n}` }))} />
        <Link to="/me/results">Xem phiếu kết quả học tập</Link>
      </Space>
      {!!placement?.subjects?.length && <section style={{ marginBottom: 18 }}>
        <h4>{placement.className} · HK{placement.term} · {placement.year} · {placement.subjects.filter(subject => subject.outcome).length}/{placement.subjects.length} môn đã có kết quả</h4>
        <Table<PersonalSubject> rowKey="id" size="small" pagination={false} scroll={{ x: "max-content" }}
          dataSource={placement.subjects} columns={[
            { title: "Môn học", render: (_, row) => subjectLabels.get(row.name) ?? row.name },
            { title: "Giáo viên bộ môn", render: (_, row) => row.teachers.join(", ") || "—" },
            { title: "Trung bình môn", render: (_, row) => row.average == null ? "—" : row.average.toLocaleString("vi-VN") },
            { title: "Kết quả đã công bố", render: (_, row) => row.outcome
              ? <Tag color={row.outcome === "PASS" ? "green" : row.outcome === "FAIL" ? "red" : "default"}>{outcomeLabels[row.outcome]}</Tag>
              : "Chưa có kết quả" },
          ]} />
      </section>}
      {groups.length ? groups.map((group) => <TermTable key={group.label} group={group} />)
        : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có điểm đã công bố" />}
    </>}
  </PageCard>;
}
