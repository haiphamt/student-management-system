import { Alert, Button, Checkbox, Col, DatePicker, Descriptions, Input, Modal, Row, Select, Space, Table, Tag, message } from "antd";
import type { ColumnsType } from "antd/es/table";
import dayjs from "dayjs";
import { useCallback, useMemo, useState } from "react";
import { DownloadOutlined, PlusOutlined } from "@ant-design/icons";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { exportStudents, getStudentById, getStudents, type StudentFilters, type StudentSort } from "../../api/students";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import PageCard from "../../components/PageCard";
import SchoolClassFilters from "../../components/SchoolClassFilters";
import { useRemote } from "../../components/useRemote";
import { useSchoolClasses } from "../../components/useSchoolClasses";
import { displayStudentCode, GENDER_LABEL, STATUS_LABEL, type Student } from "../../types";

function displayDate(value: string) {
  return value ? dayjs(value).format("DD/MM/YYYY") : "–";
}

export default function StudentDirectoryPage() {
  const { actor } = useSession();
  const navigate = useNavigate();
  const schoolView = can(actor, "SCHOOL_VIEW");
  const [yearId, setYearId] = useState<number>();
  const [semesterId, setSemesterId] = useState<number>();
  const [classSelection, setClassSelection] = useState<number | "unassigned">();
  const { state } = useLocation();
  const [allTerms, setAllTerms] = useState(typeof state?.email === "string");
  const [query, setQuery] = useState<string>(typeof state?.email === "string" ? state.email : "");
  const [sortBy, setSortBy] = useState<StudentSort>("recent");
  const [moreFilters, setMoreFilters] = useState(false);
  const [birthYear, setBirthYear] = useState<number>();
  const [gender, setGender] = useState<Student["gender"]>();
  const [status, setStatus] = useState<Student["status"]>();
  const [exporting, setExporting] = useState(false);
  const [messages, holder] = message.useMessage();
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(20);
  const [detailId, setDetailId] = useState<number>();
  const catalog = useSchoolClasses(yearId, semesterId, schoolView && !allTerms);
  const activeSemesterId = allTerms ? undefined : catalog.semester?.id;
  const filters = useMemo<StudentFilters>(() => ({
    keyword: query, semesterId: activeSemesterId, birthYear, gender, status, sortBy,
    classTermId: typeof classSelection === "number" ? classSelection : undefined,
    unassigned: classSelection === "unassigned" ? true : undefined,
  }), [query, classSelection, activeSemesterId, birthYear, gender, status, sortBy]);
  const load = useCallback(() => getStudents({ ...filters, page: page - 1, size }), [filters, page, size]);
  const students = useRemote(schoolView && !allTerms && activeSemesterId == null ? null : load, "Không tải được danh sách học sinh");
  const loadingStudents = students.loading || catalog.years.loading || catalog.semesters.loading;
  const loadDetail = useCallback(() => getStudentById(detailId!), [detailId]);
  const detail = useRemote(detailId == null ? null : loadDetail, "Không tải được hồ sơ học sinh");
  const student = detail.value;
  const edit = can(actor, "STUDENT_WRITE");
  const filterCount = Number(birthYear != null) + Number(gender != null) + Number(status != null);
  const error = catalog.years.error ?? catalog.semesters.error ?? catalog.classes.error ?? students.error;

  function selectClass(id?: number | "unassigned") {
    setClassSelection(id);
    setPage(1);
  }

  async function downloadList() {
    setExporting(true);
    try {
      await exportStudents(filters);
    } catch {
      messages.error("Không xuất được danh sách học sinh. Vui lòng thử lại.");
    } finally {
      setExporting(false);
    }
  }

  const columns: ColumnsType<Student> = [
    { title: "MSHS", key: "studentCode", width: "var(--sms-student-code-width, 104px)", render: (_, student) => displayStudentCode(student) },
    { title: "Họ và tên", dataIndex: "name" },
    { title: "Ngày sinh", key: "dob", align: "center", responsive: ["md"], width: 110, render: (_, row) => displayDate(row.dob) },
    { title: "Giới tính", key: "gender", align: "center", responsive: ["md"], width: 78, render: (_, row) => GENDER_LABEL[row.gender] },
    { title: "Email", dataIndex: "email", responsive: ["xl"], width: "24%" },
    { title: "Trạng thái", key: "status", align: "center", responsive: ["md"], width: 128, render: (_, row) => <Tag className="sms-student-status" color={row.status === "ACTIVE" ? "green" : "default"}>{STATUS_LABEL[row.status]}</Tag> },
    { title: "Thao tác", key: "actions", align: "center", width: "var(--sms-student-actions-width, 136px)", render: (_, row) => <div className="sms-student-table-actions">
      <Button type="link" size="small" onClick={() => setDetailId(row.id)} aria-label={`Xem hồ sơ ${row.name}`}>Xem hồ sơ</Button>
      {edit && <Link to={`/students/edit?studentId=${row.id}`} aria-label={`Sửa hồ sơ ${row.name}`}>Sửa</Link>}
    </div> },
  ];

  return <PageCard title="Danh sách học sinh" stickyTitle>
    {holder}
    {schoolView && <Checkbox checked={allTerms} style={{ marginBottom: 12 }}
      onChange={event => { setAllTerms(event.target.checked); selectClass(); }}>Tìm trong tất cả học kỳ</Checkbox>}
    {schoolView && !allTerms && <SchoolClassFilters
      prefix="students"
      catalog={catalog}
      onYear={(id) => { setYearId(id); setSemesterId(undefined); selectClass(); }}
      onSemester={(id) => { setSemesterId(id); selectClass(); }}
    >
      <Col xs={24} sm={12} lg={8}>
        <label htmlFor="students-class">Lớp</label>
        <Select<number | "unassigned"> id="students-class" allowClear style={{ width: "100%" }} placeholder="Không lọc theo lớp"
          disabled={!catalog.semester} loading={catalog.classes.loading} value={classSelection} onChange={selectClass}
          options={[{ value: "unassigned", label: "Chưa xếp lớp" }, ...(catalog.classes.value ?? []).map((room) => ({ value: room.id, label: room.name }))]} />
      </Col>
    </SchoolClassFilters>}
    <div className="sms-student-list-toolbar">
      <Input.Search defaultValue={query} aria-label="Tìm theo mã học sinh, họ tên hoặc email" placeholder="Mã học sinh, họ tên hoặc email" allowClear enterButton="Tìm"
        onSearch={(value) => { setQuery(value.trim()); setPage(1); }} />
      <Space wrap>
        <Space size={6}>
          <label htmlFor="students-order">Sắp xếp</label>
          <Select<StudentSort> id="students-order" value={sortBy} style={{ minWidth: 132 }}
            options={[{ value: "recent", label: "Mới tiếp nhận" }, { value: "name", label: "Tên A–Z" }]}
            onChange={(value) => { setSortBy(value); setPage(1); }} />
        </Space>
        <Button aria-expanded={moreFilters} aria-controls="students-extra-filters" onClick={() => setMoreFilters(!moreFilters)}>
          Bộ lọc thêm{filterCount > 0 && ` (${filterCount})`}
        </Button>
        <Button icon={<DownloadOutlined aria-hidden="true" />} loading={exporting}
          disabled={loadingStudents || !students.value?.totalItems} onClick={() => void downloadList()}>Xuất Excel</Button>
        {edit && <Button type="primary" icon={<PlusOutlined aria-hidden="true" />} onClick={() => navigate("/students/add")}>Thêm học sinh</Button>}
      </Space>
    </div>
    <div id="students-extra-filters" hidden={!moreFilters}>
      <Row gutter={[12, 8]} align="bottom" style={{ marginBottom: 14 }}>
        <Col xs={12} sm={8} lg={6}>
          <label htmlFor="students-birth-year">Năm sinh</label>
          <DatePicker id="students-birth-year" picker="year" format="YYYY" placeholder="Tất cả" style={{ width: "100%" }}
            value={birthYear == null ? null : dayjs().year(birthYear).startOf("year")}
            disabledDate={(date) => date.isAfter(dayjs(), "year")}
            onChange={(value) => { setBirthYear(value?.year()); setPage(1); }} />
        </Col>
        <Col xs={12} sm={8} lg={6}>
          <label htmlFor="students-gender">Giới tính</label>
          <Select<Student["gender"]> id="students-gender" placeholder="Tất cả" allowClear style={{ width: "100%" }}
            value={gender} options={[{ value: "F", label: GENDER_LABEL.F }, { value: "M", label: GENDER_LABEL.M }]}
            onChange={(value) => { setGender(value); setPage(1); }} />
        </Col>
        <Col xs={12} sm={8} lg={6}>
          <label htmlFor="students-status">Trạng thái hồ sơ</label>
          <Select<Student["status"]> id="students-status" placeholder="Tất cả" allowClear style={{ width: "100%" }}
            value={status} options={[{ value: "ACTIVE", label: STATUS_LABEL.ACTIVE }, { value: "INACTIVE", label: STATUS_LABEL.INACTIVE }]}
            onChange={(value) => { setStatus(value); setPage(1); }} />
        </Col>
        {filterCount > 0 && <Col xs={24} sm={8} lg={6}>
          <Button onClick={() => { setBirthYear(undefined); setGender(undefined); setStatus(undefined); setPage(1); }}>Xóa bộ lọc thêm</Button>
        </Col>}
      </Row>
    </div>
    {error && <Alert title={error} type="error" showIcon style={{ marginBottom: 12 }} />}
    <Table<Student> rowKey="id" size="small" loading={loadingStudents} dataSource={students.value?.content ?? []}
      className="sms-student-table" columns={columns} tableLayout="fixed"
      locale={{ emptyText: loadingStudents ? "Đang tải danh sách…" : error ? "Chưa tải được danh sách" : "Không tìm thấy học sinh" }}
      pagination={{ current: page, pageSize: size, total: students.value?.totalItems ?? 0, showSizeChanger: true,
        pageSizeOptions: ["10", "20", "50"], showTotal: (total) => `${total} học sinh`,
        onChange: (nextPage, nextSize) => { setPage(nextSize === size ? nextPage : 1); setSize(nextSize); } }} />
    <Modal title={student ? `Hồ sơ ${student.name}` : "Hồ sơ học sinh"} open={detailId != null} loading={detail.loading}
      footer={<Button onClick={() => setDetailId(undefined)}>Đóng</Button>} onCancel={() => setDetailId(undefined)}>
      {detail.error && <Alert title={detail.error} type="error" showIcon />}
      {student && <Descriptions column={1} size="small" items={[
        { key: "id", label: "Mã học sinh", children: displayStudentCode(student) },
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
