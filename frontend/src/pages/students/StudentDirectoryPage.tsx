import { Alert, Button, Col, Descriptions, Input, Modal, Select, Space, Table, Tag } from "antd";
import type { ColumnsType } from "antd/es/table";
import dayjs from "dayjs";
import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import { getStudentById, getStudents } from "../../api/students";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import PageCard from "../../components/PageCard";
import SchoolClassFilters from "../../components/SchoolClassFilters";
import { useRemote } from "../../components/useRemote";
import { useSchoolClasses } from "../../components/useSchoolClasses";
import { GENDER_LABEL, STATUS_LABEL, type Student } from "../../types";

function displayDate(value: string) {
  return value ? dayjs(value).format("DD/MM/YYYY") : "–";
}

export default function StudentDirectoryPage() {
  const { actor } = useSession();
  const schoolView = can(actor, "SCHOOL_VIEW");
  const [yearId, setYearId] = useState<number>();
  const [semesterId, setSemesterId] = useState<number>();
  const [classTermId, setClassTermId] = useState<number>();
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(20);
  const [detailId, setDetailId] = useState<number>();
  const catalog = useSchoolClasses(yearId, semesterId, schoolView);
  const load = useCallback(() => getStudents({ page: page - 1, size, keyword: query, classTermId }), [page, size, query, classTermId]);
  const students = useRemote(load, "Không tải được danh sách học sinh");
  const loadDetail = useCallback(() => getStudentById(detailId!), [detailId]);
  const detail = useRemote(detailId == null ? null : loadDetail, "Không tải được hồ sơ học sinh");
  const student = detail.value;
  const edit = can(actor, "STUDENT_WRITE");
  const error = catalog.years.error ?? catalog.semesters.error ?? catalog.classes.error ?? students.error;

  function selectClass(id?: number) {
    setClassTermId(id);
    setPage(1);
  }

  const columns: ColumnsType<Student> = [
    { title: "MSHS", key: "studentCode", width: 110, render: (_, student) => student.sourceCode ?? student.id },
    { title: "Họ và tên", dataIndex: "name", width: 210 },
    { title: "Ngày sinh", key: "dob", render: (_, row) => displayDate(row.dob), width: 115 },
    { title: "Giới tính", key: "gender", render: (_, row) => GENDER_LABEL[row.gender], width: 95 },
    { title: "Email", dataIndex: "email", ellipsis: true, width: 185 },
    { title: "Trạng thái", key: "status", render: (_, row) => <Tag color={row.status === "ACTIVE" ? "green" : "default"}>{STATUS_LABEL[row.status]}</Tag> },
    { title: "Hành động", key: "actions", render: (_, row) => <Space wrap>
      <Button type="link" size="small" onClick={() => setDetailId(row.id)} aria-label={`Xem hồ sơ ${row.name}`}>Xem hồ sơ</Button>
      {edit && <Link to={`/students/edit?studentId=${row.id}`} aria-label={`Sửa hồ sơ ${row.name}`}>Sửa</Link>}
    </Space> },
  ];

  return <PageCard title="Danh sách học sinh">
    {schoolView && <SchoolClassFilters
      prefix="students"
      catalog={catalog}
      onYear={(id) => { setYearId(id); setSemesterId(undefined); selectClass(); }}
      onSemester={(id) => { setSemesterId(id); selectClass(); }}
    >
      <Col xs={24} sm={8}>
        <label htmlFor="students-class">Lớp</label>
        <Select<number> id="students-class" allowClear style={{ width: "100%" }} placeholder="Không lọc theo lớp"
          disabled={!catalog.semester} loading={catalog.classes.loading} value={classTermId} onChange={selectClass}
          options={catalog.classes.value?.map((room) => ({ value: room.id, label: room.name }))} />
      </Col>
    </SchoolClassFilters>}
    <Space wrap style={{ display: "flex", justifyContent: "space-between", marginBottom: 14 }}>
      <Input.Search aria-label="Tìm theo mã học sinh hoặc họ tên" placeholder="Mã học sinh hoặc họ tên" allowClear enterButton="Tìm"
        onSearch={(value) => { setQuery(value.trim()); setPage(1); }} style={{ maxWidth: 320 }} />
      {edit && <Link to="/students/add">Thêm học sinh</Link>}
    </Space>
    {error && <Alert title={error} type="error" showIcon style={{ marginBottom: 12 }} />}
    <Table<Student> rowKey="id" size="small" loading={students.loading} dataSource={students.value?.content ?? []}
      columns={columns} scroll={{ x: "max-content" }} locale={{ emptyText: "Không tìm thấy học sinh" }}
      pagination={{ current: page, pageSize: size, total: students.value?.totalItems ?? 0, showSizeChanger: true,
        pageSizeOptions: ["10", "20", "50"], showTotal: (total) => `${total} học sinh`,
        onChange: (nextPage, nextSize) => { setPage(nextSize === size ? nextPage : 1); setSize(nextSize); } }} />
    <Modal title={student ? `Hồ sơ ${student.name}` : "Hồ sơ học sinh"} open={detailId != null} loading={detail.loading}
      footer={<Button onClick={() => setDetailId(undefined)}>Đóng</Button>} onCancel={() => setDetailId(undefined)}>
      {detail.error && <Alert title={detail.error} type="error" showIcon />}
      {student && <Descriptions column={1} size="small" items={[
        { key: "id", label: "Mã học sinh", children: student.sourceCode ?? student.id },
        { key: "dob", label: "Ngày sinh", children: displayDate(student.dob) },
        { key: "gender", label: "Giới tính", children: GENDER_LABEL[student.gender] },
        { key: "admission", label: "Ngày tiếp nhận", children: displayDate(student.admittedOn) },
        { key: "email", label: "Email", children: student.email },
        { key: "address", label: "Địa chỉ", children: student.address },
        { key: "status", label: "Trạng thái", children: STATUS_LABEL[student.status] },
      ]} />}
    </Modal>
  </PageCard>;
}
