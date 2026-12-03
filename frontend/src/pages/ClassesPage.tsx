import { Alert, Col, Select, Space, Table, Typography } from "antd";
import type { ColumnsType } from "antd/es/table";
import { useState } from "react";
import { Link } from "react-router-dom";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import SchoolClassFilters from "../components/SchoolClassFilters";
import { useSchoolClasses } from "../components/useSchoolClasses";
import type { ClassInfo } from "../types";

export default function ClassesPage() {
  const { actor } = useSession();
  const [yearId, setYearId] = useState<number>();
  const [semesterId, setSemesterId] = useState<number>();
  const [grade, setGrade] = useState<number>();
  const catalog = useSchoolClasses(yearId, semesterId);
  const roomList = catalog.classes.value ?? [];
  const grades = [...new Set(roomList.flatMap((room) => room.grade ? [room.grade.grade] : []))];
  const selected = grade == null ? roomList : roomList.filter((room) => room.grade?.grade === grade);
  const total = selected.reduce((count, room) => count + room.total, 0);
  const error = catalog.years.error ?? catalog.semesters.error ?? catalog.classes.error;
  const loading = catalog.years.loading || catalog.semesters.loading || catalog.classes.loading;

  const columns: ColumnsType<ClassInfo> = [
    { title: "Lớp", dataIndex: "name", key: "name" },
    { title: "Khối", key: "grade", align: "center", width: "20%", render: (_, room) => room.grade?.grade ?? "–" },
    { title: "Sĩ số", dataIndex: "total", key: "total", align: "center", width: "20%" },
  ];
  if (catalog.year && catalog.semester && can(actor, "ROSTER_VIEW")) {
    const query = { yearId: String(catalog.year.id), semesterId: String(catalog.semester.id) };
    columns.push({
      title: "Thao tác",
      key: "roster",
      align: "center",
      width: "36%",
      render: (_, room) => <Link aria-label={"Xem học sinh lớp " + room.name}
        to={{ pathname: "/class-list", search: new URLSearchParams({ ...query, classTermId: String(room.id) }).toString() }}>
        Xem học sinh
      </Link>,
    });
  }

  return <PageCard title="Danh sách lớp">
    <SchoolClassFilters
      prefix="classes"
      catalog={catalog}
      onYear={(id) => { setYearId(id); setSemesterId(undefined); setGrade(undefined); }}
      onSemester={(id) => { setSemesterId(id); setGrade(undefined); }}
    >
      <Col xs={24} sm={12} lg={8}>
        <label htmlFor="classes-grade">Khối</label>
        <Select<number> id="classes-grade" style={{ width: "100%" }} allowClear placeholder="Tất cả khối" value={grade}
          disabled={!catalog.semester} loading={catalog.classes.loading} onChange={setGrade}
          options={grades.map((value) => ({ value, label: `Khối ${value}` }))} />
      </Col>
    </SchoolClassFilters>
    {error && <Alert type="error" title={error} showIcon style={{ marginBottom: 12 }} />}
    <Space wrap style={{ display: "flex", justifyContent: "space-between", marginBottom: 12 }}>
      {catalog.classes.value && <Typography.Text>{selected.length} lớp · {total} học sinh</Typography.Text>}
      {can(actor, "SCHOOL_WRITE") && <Link to="/school-years">Quản lý năm học</Link>}
    </Space>
    <Table<ClassInfo> rowKey="id" size="small" loading={loading} columns={columns} dataSource={selected}
      tableLayout="fixed" pagination={false}
      locale={{ emptyText: catalog.semester ? "Không có lớp trong phạm vi đã chọn" : "Chưa có học kỳ để hiển thị" }} />
  </PageCard>;
}
