import { Alert, Button, Popconfirm, Space, Table, Typography } from "antd";
import { useState } from "react";
import { Link } from "react-router-dom";
import { importWorkbook, type ImportIssue, type ImportResult } from "../api/importData";
import { problem } from "../api/requests";
import PageCard from "../components/PageCard";

const maxFileBytes = 2 * 1024 * 1024;

export default function ImportDataPage() {
  const [file, setFile] = useState<File>();
  const [result, setResult] = useState<ImportResult>();
  const [busy, setBusy] = useState<"preview" | "commit">();
  const [error, setError] = useState<string>();
  const counts = Object.entries(result?.counts ?? {}).map(([sheet, count]) => ({ sheet, count }));
  const total = counts.filter((row) => row.sheet !== "Giáo viên").reduce((sum, row) => sum + row.count, 0);
  const canCommit = result?.canImport && !result.committed && total > 0;

  async function submit(action: "preview" | "commit") {
    if (!file || busy || (action === "commit" && !canCommit)) return;
    setBusy(action);
    setError(undefined);
    setResult(undefined);
    try {
      setResult(await importWorkbook(action, file));
    } catch (failure) {
      setError(problem(failure, action === "preview" ? "Không kiểm tra được tệp Excel" : "Không xác nhận được kết quả nhập. Hãy kiểm tra lại tệp."));
    } finally {
      setBusy(undefined);
    }
  }

  return <PageCard title="Nhập dữ liệu Excel">
    <Typography.Paragraph id="school-data-help">Chọn tệp .xlsx tối đa 2 MB. Kiểm tra số bản ghi và các dòng có lỗi trước khi xác nhận nhập.</Typography.Paragraph>
    <Space orientation="vertical" size="small" style={{ width: "100%", marginBottom: 16 }}>
      <label htmlFor="school-data-file">Tệp dữ liệu</label>
      <input id="school-data-file" type="file" accept=".xlsx" aria-describedby="school-data-help" disabled={!!busy}
        onChange={(event) => {
          const selected = event.currentTarget.files?.[0];
          setResult(undefined);
          setError(undefined);
          if (selected && (!/\.xlsx$/i.test(selected.name) || !selected.size || selected.size > maxFileBytes)) {
            event.currentTarget.value = "";
            setFile(undefined);
            setError("Chọn tệp .xlsx có dữ liệu và dung lượng tối đa 2 MB.");
            return;
          }
          setFile(selected);
        }} />
      <Space wrap>
        <Button href="/downloads/mau-nhap-du-lieu-qlhs.xlsx" download>Tải mẫu Excel</Button>
        <Button type={canCommit ? "default" : "primary"} disabled={!file || !!busy} loading={busy === "preview"}
          onClick={() => void submit("preview")}>Kiểm tra tệp</Button>
        {canCommit && <Popconfirm title={`Nhập ${total.toLocaleString("vi-VN")} bản ghi mới?`}
          description="Hệ thống sẽ kiểm tra lại tệp trước khi lưu toàn bộ dữ liệu."
          okText="Xác nhận nhập" cancelText="Hủy" onConfirm={() => submit("commit")}>
          <Button type="primary" disabled={!!busy}>Xác nhận nhập</Button>
        </Popconfirm>}
        {busy === "commit" && <Typography.Text aria-live="polite">Đang nhập dữ liệu…</Typography.Text>}
      </Space>
    </Space>
    {error && <Alert type="error" title={error} showIcon style={{ marginBottom: 12 }} />}
    {result && <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      {result.committed ? <Alert type="success" showIcon title={`Đã nhập ${total.toLocaleString("vi-VN")} bản ghi`}
        description={<span>Đặt mật khẩu riêng và kích hoạt tài khoản mới trong <Link to="/accounts">Quản lý tài khoản</Link>.</span>} />
        : result.canImport ? <Alert type="success" showIcon title={total ? "Tệp hợp lệ. Bạn có thể xác nhận nhập." : "Tệp hợp lệ. Các bản ghi đã có trong hệ thống."} />
          : <Alert type="warning" showIcon title="Cần sửa các dòng báo lỗi trước khi nhập" />}
      {counts.length > 0 && <Table rowKey="sheet" size="small" pagination={false} dataSource={counts} columns={[
        { title: "Trang tính", dataIndex: "sheet", render: (sheet: string) => sheet === "Giáo viên" ? "Giáo viên (thuộc mục Tài khoản)" : sheet },
        { title: result.committed ? "Số bản ghi đã nhập" : "Số bản ghi dự kiến thêm", dataIndex: "count", align: "right" },
      ]} />}
      {result.issues.length > 0 && <Table<ImportIssue> rowKey={(row) => `${row.sheet}:${row.row}:${row.message}`} size="small"
        dataSource={result.issues} scroll={{ x: "max-content" }} pagination={{ pageSize: 15, showSizeChanger: false,
          showTotal: (count) => `${count} lỗi` }} columns={[
          { title: "Trang tính", dataIndex: "sheet" },
          { title: "Dòng Excel", dataIndex: "row", render: (row: number | null) => row ?? "–" },
          { title: "Nội dung cần sửa", dataIndex: "message" },
        ]} />}
    </Space>}
  </PageCard>;
}
