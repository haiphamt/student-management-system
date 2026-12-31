import { ArrowLeftOutlined, FolderOpenOutlined, SearchOutlined } from "@ant-design/icons";
import { Button, Col, Input, Modal, Row, Select, Space, Table, Tabs, Tag, Typography } from "antd";
import dayjs from "dayjs";
import { useRef, useState } from "react";
import {
  downloadStudentBatchResult, downloadStudentBatchTemplate, getStudentBatchOptions, issueStudentBatch,
  previewStudentBatch, previewStudentBatchExcel, type StudentBatchResult, type StudentBatchRow,
} from "../api/studentBatchAccounts";
import { problem } from "../api/requests";
import PageCard from "../components/PageCard";
import StatusNotice from "../components/StatusNotice";
import { useRemote } from "../components/useRemote";

const statusLabels = {
  READY: { label: "Chưa có tài khoản", color: "blue" },
  PENDING: { label: "Chờ cấp mật khẩu", color: "orange" },
  ACTIVE: { label: "Đã có tài khoản hoạt động", color: "green" },
  LOCKED: { label: "Tài khoản đã khóa", color: "default" },
  INACTIVE: { label: "Học sinh đã ngừng học", color: "default" },
};
const maxFileBytes = 2 * 1024 * 1024;
const rowKey = (row: StudentBatchRow) => `${row.studentId}:${row.classTermId}`;
const isEligible = (row: StudentBatchRow) => row.status === "READY" || row.status === "PENDING";
const searchKey = (text: string) => text.toLowerCase().normalize("NFD").replace(/\p{M}/gu, "").replace(/đ/g, "d");
const pagination = { pageSize: 15, hideOnSinglePage: true, showSizeChanger: false };

export default function StudentBatchAccountsPage({ onBack, onIssued }: { onBack: () => void; onIssued: () => void }) {
  const options = useRemote(getStudentBatchOptions, "Không tải được danh sách năm học, học kỳ và lớp.");
  const [mode, setMode] = useState<"web" | "excel">("web");
  const [year, setYear] = useState<number>();
  const [semester, setSemester] = useState<number>();
  const [grade, setGrade] = useState<number>();
  const [classTerm, setClassTerm] = useState<number>();
  const [file, setFile] = useState<File>();
  const fileInput = useRef<HTMLInputElement>(null);
  const [preview, setPreview] = useState<Awaited<ReturnType<typeof previewStudentBatch>>>();
  const [selectedKeys, setSelectedKeys] = useState<string[]>([]);
  const [search, setSearch] = useState("");
  const [eligibleOnly, setEligibleOnly] = useState(false);
  const [page, setPage] = useState(1);
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState<"preview" | "template" | "issue">();
  const [error, setError] = useState<string>();
  const [result, setResult] = useState<StudentBatchResult>();

  const semesters = options.value?.semesters.filter((item) => item.schoolYearId === year) ?? [];
  const semesterClasses = options.value?.classes.filter((item) => item.semesterId === semester) ?? [];
  const grades = [...new Set(semesterClasses.map((item) => item.grade))].sort((a, b) => a - b);
  const classes = semesterClasses.filter((item) => grade == null || item.grade === grade);
  const eligible = preview?.rows.filter(isEligible) ?? [];
  const selectedSet = new Set(selectedKeys);
  const selected = eligible.filter((row) => selectedSet.has(rowKey(row)));
  const newCount = selected.filter((row) => row.status === "READY").length;
  const termLabel = semesters.find((item) => item.id === semester)?.term;
  const yearLabel = options.value?.years.find((item) => item.id === year)?.year;
  const query = searchKey(search.trim());
  const visibleRows = preview?.rows.filter((row) => (!eligibleOnly || isEligible(row)) && searchKey(`${row.code ?? ""} ${row.name}`).includes(query)) ?? [];

  function clearPreview() {
    setPreview(undefined);
    setSelectedKeys([]);
    setSearch("");
    setEligibleOnly(false);
    setPage(1);
    setError(undefined);
    setResult(undefined);
  }

  async function loadPreview() {
    if (semester == null || busy || (mode === "excel" && !file)) return;
    clearPreview();
    setBusy("preview");
    try {
      setPreview(mode === "excel" && file
        ? await previewStudentBatchExcel(semester, file)
        : await previewStudentBatch(semester, grade, classTerm));
    } catch (failure) {
      setError(problem(failure, "Không tải được danh sách xem trước."));
    } finally {
      setBusy(undefined);
    }
  }

  async function getTemplate() {
    setBusy("template");
    setError(undefined);
    try {
      await downloadStudentBatchTemplate();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Không tải được mẫu Excel cấp tài khoản.");
    } finally {
      setBusy(undefined);
    }
  }

  async function issue() {
    if (semester == null || !selected.length || busy) return;
    setBusy("issue");
    setError(undefined);
    try {
      const completed = await issueStudentBatch(semester, selected.map(({ studentId, classTermId }) => ({ studentId, classTermId })));
      clearPreview();
      setResult(completed);
      onIssued();
      downloadStudentBatchResult(completed.file);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Không xác nhận được kết quả cấp tài khoản.");
    } finally {
      setConfirm(false);
      setBusy(undefined);
    }
  }

  return <PageCard title="Cấp tài khoản học sinh hàng loạt">
    <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      <Button icon={<ArrowLeftOutlined aria-hidden="true" />} disabled={!!busy} onClick={onBack}>Về danh sách tài khoản</Button>
      <Tabs activeKey={mode} onChange={(value) => {
        setMode(value === "excel" ? "excel" : "web");
        setFile(undefined);
        clearPreview();
      }} items={[
        { key: "web", label: "Chọn trên web", disabled: !!busy },
        { key: "excel", label: "Từ Excel", disabled: !!busy },
      ]} />
      {options.error && <StatusNotice kind="error" title={options.error} />}
      <Row gutter={[12, 12]}>
        <Col xs={24} sm={12} lg={mode === "web" ? 6 : 12}>
          <label htmlFor="batch-school-year">Năm học</label>
          <Select id="batch-school-year" style={{ width: "100%" }} placeholder="Chọn năm học" value={year}
            loading={options.loading} disabled={!!busy || options.loading}
            options={options.value?.years.map((item) => ({ value: item.id, label: item.year }))}
            onChange={(value) => { setYear(value); setSemester(undefined); setGrade(undefined); setClassTerm(undefined); clearPreview(); }} />
        </Col>
        <Col xs={24} sm={12} lg={mode === "web" ? 6 : 12}>
          <label htmlFor="batch-semester">Học kỳ</label>
          <Select id="batch-semester" style={{ width: "100%" }} placeholder="Chọn học kỳ" value={semester}
            disabled={!!busy || year == null} options={semesters.map((item) => ({ value: item.id, label: `Học kỳ ${item.term}` }))}
            onChange={(value) => { setSemester(value); setGrade(undefined); setClassTerm(undefined); clearPreview(); }} />
        </Col>
        {mode === "web" && <>
          <Col xs={24} sm={12} lg={6}>
            <label htmlFor="batch-grade">Khối</label>
            <Select id="batch-grade" style={{ width: "100%" }} placeholder="Tất cả khối" allowClear value={grade}
              disabled={!!busy || semester == null} options={grades.map((item) => ({ value: item, label: `Khối ${item}` }))}
              onChange={(value) => { setGrade(value); setClassTerm(undefined); clearPreview(); }} />
          </Col>
          <Col xs={24} sm={12} lg={6}>
            <label htmlFor="batch-class">Lớp</label>
            <Select id="batch-class" style={{ width: "100%" }} placeholder="Tất cả lớp" allowClear value={classTerm}
              disabled={!!busy || semester == null} options={classes.map((item) => ({ value: item.id, label: item.name }))}
              onChange={(value) => { setClassTerm(value); clearPreview(); }} />
          </Col>
        </>}
      </Row>
      {mode === "excel" && <Space orientation="vertical" size="small">
        <Typography.Text id="batch-file-help">Điền mã học sinh hoặc họ tên, ngày sinh và lớp theo mẫu. Có thể dùng tệp dữ liệu trường có các trang Học sinh và Xếp lớp. Tệp .xlsx tối đa 2 MB.</Typography.Text>
        <input ref={fileInput} type="file" accept=".xlsx" hidden disabled={!!busy} onChange={(event) => {
          const next = event.currentTarget.files?.[0];
          event.currentTarget.value = "";
          if (!next) return;
          clearPreview();
          if (!/\.xlsx$/i.test(next.name) || !next.size || next.size > maxFileBytes) {
            setFile(undefined);
            setError("Chọn tệp .xlsx có dữ liệu và dung lượng tối đa 2 MB.");
            return;
          }
          setFile(next);
        }} />
        <Space wrap>
          <Button disabled={!!busy} loading={busy === "template"} onClick={() => void getTemplate()}>Tải mẫu Excel</Button>
          <Button icon={<FolderOpenOutlined aria-hidden="true" />} aria-describedby="batch-file-help"
            disabled={!!busy} onClick={() => fileInput.current?.click()}>Chọn tệp Excel</Button>
          <Typography.Text aria-live="polite" style={{ overflowWrap: "anywhere" }}>{file?.name ?? "Chưa chọn tệp"}</Typography.Text>
        </Space>
      </Space>}
      <div><Button type={preview ? "default" : "primary"} loading={busy === "preview"}
        disabled={semester == null || !!busy || (mode === "excel" && !file)} onClick={() => void loadPreview()}>Xem trước danh sách</Button></div>
      {error && <StatusNotice banner kind="error" title={error} />}
      {result && <StatusNotice banner kind="success" title="Đã xử lý đợt cấp tài khoản"
        stats={[{ label: "Cấp mới", value: result.created }, { label: "Kích hoạt", value: result.activated }, { label: "Bỏ qua", value: result.skipped }]}
        detail={<Button onClick={() => downloadStudentBatchResult(result.file)}>Tải lại Excel bàn giao</Button>}>
        Chuyển thông tin đăng nhập riêng cho từng học sinh.
      </StatusNotice>}
      {!!preview?.issues.length && <>
        <StatusNotice banner kind="error" title={`${preview.issues.length} lỗi trong tệp Excel`}>
          Kiểm tra các dòng dưới đây. Các học sinh đủ điều kiện trong danh sách xem trước vẫn có thể được chọn.
        </StatusNotice>
        <Table rowKey={(item) => JSON.stringify([item.row, item.message])} size="small" dataSource={preview.issues} pagination={pagination}
          scroll={{ x: "max-content" }} columns={[
            { title: "Dòng Excel", dataIndex: "row", render: (number: number | null) => number ?? "–" },
            { title: "Nội dung cần sửa", dataIndex: "message" },
          ]} />
      </>}
      {preview && <>
        <Space orientation="vertical" size="small" style={{ width: "100%" }}>
          <Typography.Text aria-live="polite">
            {preview.rows.length} học sinh · {eligible.length} đủ điều kiện · {preview.rows.length - eligible.length} bỏ qua · <strong>{selected.length} đã chọn</strong>
          </Typography.Text>
          <Space wrap>
            <Button disabled={!!busy || !eligible.length || selected.length === eligible.length}
              onClick={() => setSelectedKeys(eligible.map(rowKey))}>Chọn tất cả đủ điều kiện</Button>
            <Button disabled={!!busy || !selected.length} onClick={() => setSelectedKeys([])}>Bỏ chọn tất cả</Button>
            <Button disabled={!!busy || !eligible.length} onClick={() => { setEligibleOnly(!eligibleOnly); setPage(1); }}>
              {eligibleOnly ? "Hiện tất cả" : "Chỉ hiện đủ điều kiện"}
            </Button>
            <Input prefix={<SearchOutlined aria-hidden="true" />} aria-label="Tìm theo mã hoặc tên học sinh"
              placeholder="Tìm theo mã hoặc tên" allowClear value={search} disabled={!!busy}
              onChange={(event) => { setSearch(event.currentTarget.value); setPage(1); }} />
          </Space>
        </Space>
        <Table<StudentBatchRow> rowKey={rowKey} size="small" dataSource={visibleRows} scroll={{ x: "max-content" }}
          locale={{ emptyText: query ? "Không tìm thấy học sinh phù hợp" : "Danh sách chưa có học sinh" }}
          pagination={{ ...pagination, current: page, onChange: setPage }} rowSelection={{
            hideSelectAll: true, preserveSelectedRowKeys: true, selectedRowKeys: selectedKeys,
            onChange: (keys) => setSelectedKeys(keys.map(String)),
            getCheckboxProps: (item) => ({ disabled: !!busy || !isEligible(item), "aria-label": `Chọn ${item.name} (${item.code ?? item.studentId})` }),
          }} columns={[
            ...(mode === "excel" ? [{ title: "Dòng Excel", dataIndex: "excelRow" }] : []),
            { title: "Mã học sinh", dataIndex: "code", render: (code: string | null) => code ?? "–" },
            { title: "Họ và tên", dataIndex: "name" },
            { title: "Ngày sinh", dataIndex: "dob", render: (value: string | null) => value ? dayjs(value).format("DD/MM/YYYY") : "–" },
            { title: "Lớp", dataIndex: "className" },
            { title: "Tên đăng nhập", dataIndex: "username", render: (username: string | null) => username ?? "–" },
            { title: "Trạng thái", render: (_, item) => <Tag color={statusLabels[item.status].color}>{statusLabels[item.status].label}</Tag> },
          ]} />
        <div><Button type="primary" disabled={!!busy || !selected.length} onClick={() => setConfirm(true)}>Cấp tài khoản</Button></div>
      </>}
    </Space>
    <Modal title={`Cấp tài khoản cho ${selected.length} học sinh?`} open={confirm} onCancel={() => setConfirm(false)}
      okText="Xác nhận cấp" cancelText="Hủy" onOk={() => void issue()} confirmLoading={busy === "issue"}
      closable={busy !== "issue"} keyboard={busy !== "issue"} mask={{ closable: busy !== "issue" }}
      cancelButtonProps={{ disabled: busy === "issue" }}>
      <Typography.Paragraph>Năm học {yearLabel} · Học kỳ {termLabel}</Typography.Paragraph>
      <Typography.Paragraph>Cấp mới {newCount} · Kích hoạt {selected.length - newCount}.</Typography.Paragraph>
      <Typography.Paragraph>Tệp tải xuống chứa thông tin đăng nhập của đợt này. Học sinh phải đổi mật khẩu ở lần đăng nhập đầu tiên.</Typography.Paragraph>
    </Modal>
  </PageCard>;
}
