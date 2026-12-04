import { Alert, Descriptions, Select, Space, Spin, Table } from "antd";
import { Link } from "react-router-dom";
import dayjs from "dayjs";
import { useState } from "react";
import { getPersonalGrades, type PersonalGrade } from "../api/workflow";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import { displayStudentCode, GENDER_LABEL, STATUS_LABEL } from "../types";

export default function PersonalPage() {
  const profile = useRemote(getPersonalGrades, "Không tải được hồ sơ và điểm cá nhân");
  const [year, setYear] = useState<string>();
  const [term, setTerm] = useState<number>();
  const { student, grades } = profile.value ?? {};
  return <PageCard title="Hồ sơ và điểm của tôi">
    {profile.loading && <Spin />}
    {profile.error && <Alert title={profile.error} type="error" showIcon />}
    {student && <>
      <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }} items={[
        { key: "id", label: "Mã học sinh", children: displayStudentCode(student) },
        { key: "name", label: "Họ và tên", children: student.name },
        { key: "dob", label: "Ngày sinh", children: dayjs(student.dob).format("DD/MM/YYYY") },
        { key: "gender", label: "Giới tính", children: GENDER_LABEL[student.gender] },
        { key: "email", label: "Email", children: student.email },
        { key: "status", label: "Trạng thái", children: STATUS_LABEL[student.status] },
        { key: "address", label: "Địa chỉ", children: student.address },
      ]} />
      <h3>Điểm đã chốt</h3>
      <Space wrap style={{ marginBottom: 12 }}>
        <Select aria-label="Năm học" placeholder="Tất cả năm học" allowClear value={year} onChange={setYear} style={{ minWidth: 155 }} options={[...new Set(grades?.map((g) => g.year) ?? [])].map((y) => ({ value: y, label: y }))} />
        <Select aria-label="Học kỳ" placeholder="Tất cả học kỳ" allowClear value={term} onChange={setTerm} style={{ minWidth: 150 }} options={[1, 2].map((n) => ({ value: n, label: `Học kỳ ${n}` }))} />
        <Link to="/me/results">Xem phiếu kết quả học tập</Link>
      </Space>
      <Table<PersonalGrade> rowKey={(row) => `${row.year}-${row.term}-${row.subjectName}-${row.scoreType}-${row.columnNo}`} size="small" dataSource={(grades ?? []).filter((g) => (!year || g.year === year) && (term == null || g.term === term))} scroll={{ x: "max-content" }} pagination={{ pageSize: 15 }} locale={{ emptyText: "Chưa có điểm đã công bố" }} columns={[
        { title: "Năm học", dataIndex: "year" }, { title: "Học kỳ", dataIndex: "term" }, { title: "Môn học", dataIndex: "subjectName" },
        { title: "Loại kiểm tra", dataIndex: "scoreType" }, { title: "Cột", dataIndex: "columnNo" }, { title: "Điểm", dataIndex: "score" },
      ]} />
    </>}
  </PageCard>;
}
