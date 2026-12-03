import { FolderOpenOutlined } from "@ant-design/icons";
import { Button, Modal, Space, Table, Typography } from "antd";
import { useRef, useState } from "react";
import { Link } from "react-router-dom";
import { downloadStudentTemplate, importWorkbook, type ImportIssue, type ImportResult } from "../api/importData";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import StatusNotice from "../components/StatusNotice";

const maxFileBytes = 2 * 1024 * 1024;

export default function ImportDataPage({ studentsOnly = false }: { studentsOnly?: boolean }) {
  const { actor } = useSession();
  const fileInput = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File>();
  const [result, setResult] = useState<ImportResult>();
  const [busy, setBusy] = useState<"preview" | "commit" | "template">();
  const [error, setError] = useState<string>();
  const [confirm, setConfirm] = useState(false);
  const counts = Object.entries(result?.counts ?? {}).map(([sheet, count]) => ({ sheet, count }));
  const total = counts.filter((row) => row.sheet !== "Giáo viên").reduce((sum, row) => sum + row.count, 0);
  const canCommit = result?.canImport && !result.committed && total > 0;
  const number = total.toLocaleString("vi-VN");

  async function submit(action: "preview" | "commit") {
    if (!file || busy || (action === "commit" && !canCommit)) return;
    setBusy(action);
    setConfirm(false);
    setError(undefined);
    setResult(undefined);
    try {
      setResult(await importWorkbook(action, file, studentsOnly));
    } catch (failure) {
      setError(problem(failure, action === "preview" ? "Không kiểm tra được tệp Excel" : "Không xác nhận được kết quả nhập. Hãy kiểm tra lại tệp."));
    } finally {
      setBusy(undefined);
    }
  }

  async function getTemplate() {
    setBusy("template");
    setError(undefined);
    try {
      await downloadStudentTemplate();
    } catch (failure) {
      setError(problem(failure, "Không tải được mẫu Excel."));
    } finally {
      setBusy(undefined);
    }
  }

  return <PageCard title={studentsOnly ? "Nhập hồ sơ học sinh từ Excel" : "Nhập dữ liệu tổng hợp"}>
    <Typography.Paragraph id="school-data-help">
      {studentsOnly
        ? "Dùng mẫu Học sinh và nhập ngày tiếp nhận thuộc học kỳ đang mở. Chọn tệp .xlsx tối đa 2 MB. Hệ thống tự cấp mã học sinh khi xác nhận nhập."
        : "Dùng mẫu dữ liệu tổng hợp để nạp năm học, lớp, hồ sơ, tài khoản và phân công. Chọn tệp .xlsx tối đa 2 MB, kiểm tra kết quả rồi xác nhận nhập."}
    </Typography.Paragraph>
    <input ref={fileInput} type="file" accept=".xlsx" hidden disabled={!!busy}
      onChange={(event) => {
        const selected = event.currentTarget.files?.[0];
        if (!selected) return;
        event.currentTarget.value = "";
        setResult(undefined);
        setError(undefined);
        if (!/\.xlsx$/i.test(selected.name) || !selected.size || selected.size > maxFileBytes) {
          setFile(undefined);
          setError("Chọn tệp .xlsx có dữ liệu và dung lượng tối đa 2 MB.");
          return;
        }
        setFile(selected);
      }} />
    <Space orientation="vertical" size="small" style={{ width: "100%", marginBottom: 16 }}>
      <Space wrap>
        <Button icon={<FolderOpenOutlined aria-hidden="true" />} aria-describedby="school-data-help" disabled={!!busy}
          onClick={() => fileInput.current?.click()}>Chọn tệp Excel</Button>
        <Typography.Text aria-live="polite" style={{ color: "#4b5563", overflowWrap: "anywhere" }}>
          {file?.name ?? "Chưa chọn tệp"}
        </Typography.Text>
      </Space>
      <Space wrap>
        {studentsOnly
          ? <Button disabled={!!busy} loading={busy === "template"} onClick={() => void getTemplate()}>Tải mẫu Excel</Button>
          : <Button href="/downloads/mau-nhap-du-lieu-qlhs.xlsx" download>Tải mẫu Excel</Button>}
        <Button type={canCommit ? "default" : "primary"} disabled={!file || !!busy} loading={busy === "preview"}
          onClick={() => void submit("preview")}>Kiểm tra tệp</Button>
        {busy === "commit" && <Typography.Text aria-live="polite">Đang nhập dữ liệu…</Typography.Text>}
      </Space>
    </Space>
    {error && <StatusNotice banner kind="error" title={error} />}
    {result && <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      {result.committed ? <StatusNotice banner kind="success" title={studentsOnly ? `Đã tiếp nhận ${number} học sinh` : `Đã nhập ${number} bản ghi`}
        detail={studentsOnly
          ? can(actor, "STUDENT_VIEW") && <Link to="/students" className="sms-notice-link">Xem danh sách học sinh</Link>
          : <Link to="/admin/accounts" className="sms-notice-link">Quản lý tài khoản</Link>}>
        {studentsOnly ? "Mã học sinh đã được cấp cho các hồ sơ mới." : "Bạn có thể đặt mật khẩu và kích hoạt các tài khoản mới."}
      </StatusNotice>
        : result.canImport ? <StatusNotice banner kind="success" title="Tệp hợp lệ"
          detail={canCommit && <Button type="primary" disabled={!!busy} onClick={() => setConfirm(true)}>Xác nhận nhập</Button>}>
          {total ? `${number} ${studentsOnly ? "hồ sơ học sinh" : "bản ghi"} sẵn sàng để nhập.` : "Các bản ghi đã có trong hệ thống."}
        </StatusNotice>
          : <StatusNotice banner kind="error" title="Tệp cần chỉnh sửa trước khi nhập">
            Sửa các ô được liệt kê bên dưới, sau đó chọn lại tệp để kiểm tra.
          </StatusNotice>}
      {result.issues.length > 0 && <Table<ImportIssue> rowKey={(row) => JSON.stringify([row.sheet, row.row, row.cell, row.message])} size="small"
        dataSource={result.issues} scroll={{ x: "max-content" }} pagination={{ pageSize: 15, hideOnSinglePage: true, showSizeChanger: false,
          showTotal: (count) => `${count} mục` }} columns={[
          { title: "Trang tính", dataIndex: "sheet" },
          { title: "Dòng Excel", dataIndex: "row", render: (row: number | null) => row ?? "–" },
          { title: "Ô Excel", dataIndex: "cell", render: (cell: string | null) => cell ?? "–" },
          { title: "Nội dung cần sửa", dataIndex: "message" },
        ]} />}
      {!studentsOnly && counts.length > 0 && <Table rowKey="sheet" size="small" pagination={false} dataSource={counts} columns={[
        { title: "Trang tính", dataIndex: "sheet", render: (sheet: string) => sheet === "Giáo viên" ? "Giáo viên (thuộc mục Tài khoản)" : sheet },
        { title: result.committed ? "Số bản ghi đã nhập" : "Số bản ghi dự kiến thêm", dataIndex: "count", align: "right" },
      ]} />}
    </Space>}
    <Modal open={confirm && canCommit} title={`Nhập ${number} ${studentsOnly ? "hồ sơ học sinh" : "bản ghi"}?`}
      okText="Xác nhận nhập" cancelText="Hủy" onCancel={() => setConfirm(false)} onOk={() => submit("commit")}>
      <p>{studentsOnly ? "Hệ thống sẽ lưu hồ sơ và cấp mã học sinh sau khi kiểm tra lại tệp." : "Hệ thống sẽ kiểm tra lại tệp trước khi lưu dữ liệu."}</p>
    </Modal>
  </PageCard>;
}
