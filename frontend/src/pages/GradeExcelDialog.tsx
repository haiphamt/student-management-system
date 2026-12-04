import { Button, Modal, Space, Table, Typography } from "antd";
import { useRef, useState } from "react";
import { importGradeExcel, type GradeExcelResult } from "../api/gradeExcel";
import { problem } from "../api/requests";
import type { GradeScope } from "../api/workflow";
import StatusNotice from "../components/StatusNotice";

const scoreText = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const formatScore = (value: number | null) => value == null ? "–" : scoreText.format(value);

export default function GradeExcelDialog({ scope, onClose, onSaved }: {
  scope: GradeScope;
  onClose: () => void;
  onSaved: (count: number) => void;
}) {
  const picker = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File>();
  const [preview, setPreview] = useState<GradeExcelResult>();
  const [busy, setBusy] = useState<"preview" | "commit">();
  const [error, setError] = useState<string>();

  async function submit(action: "preview" | "commit") {
    const key = action === "commit" ? preview?.previewKey : undefined;
    if (!file || busy || (action === "commit" && !key)) return;
    setError(undefined);
    setPreview(undefined);
    setBusy(action);
    try {
      const result = await importGradeExcel(scope, file, key ?? undefined);
      if (action === "commit" && result.updatedCount > 0) onSaved(result.updatedCount);
      else setPreview(result);
    } catch (failure) {
      setError(problem(failure, action === "preview" ? "Không kiểm tra được bảng điểm." : "Không lưu được điểm. Hãy kiểm tra lại tệp."));
    } finally {
      setBusy(undefined);
    }
  }

  return <Modal title="Nhập bảng điểm từ Excel" open width={900} onCancel={onClose} closable={!busy}
    mask={{ closable: !busy }} keyboard={!busy} footer={[
      <Button key="close" disabled={!!busy} onClick={onClose}>Đóng</Button>,
      <Button key="preview" disabled={!file || !!busy} loading={busy === "preview"} onClick={() => void submit("preview")}>Kiểm tra tệp</Button>,
      <Button key="commit" type="primary" disabled={!preview?.canImport || !preview.previewKey || !!busy}
        loading={busy === "commit"} onClick={() => void submit("commit")}>Xác nhận lưu nháp</Button>,
    ]}>
    <Typography.Paragraph>Dùng bảng điểm đã xuất từ lớp và môn đang chọn. Giữ cột MSHS và tên các cột điểm. Ô trống giữ nguyên điểm cũ. Tệp .xlsx tối đa 2 MB.</Typography.Paragraph>
    <Space wrap style={{ marginBottom: 12 }}>
      <input ref={picker} type="file" accept=".xlsx" hidden onChange={(event) => {
        const selected = event.currentTarget.files?.[0];
        if (!selected) return;
        event.currentTarget.value = "";
        setPreview(undefined);
        const valid = /\.xlsx$/i.test(selected.name) && selected.size > 0 && selected.size <= 2 * 1024 * 1024;
        setFile(valid ? selected : undefined);
        setError(valid ? undefined : "Chọn tệp .xlsx có dữ liệu và dung lượng tối đa 2 MB.");
      }} />
      <Button disabled={!!busy} onClick={() => picker.current?.click()}>Chọn tệp Excel</Button>
      <Typography.Text aria-live="polite">{file?.name ?? "Chưa chọn tệp"}</Typography.Text>
    </Space>
    {error && <StatusNotice banner kind="error" title={error} />}
    {preview && <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      <StatusNotice banner kind={preview.issues.length ? "error" : preview.canImport ? "success" : "info"}
        title={preview.issues.length ? "Tệp cần chỉnh sửa trước khi nhập" : preview.canImport ? "Tệp hợp lệ" : "Không có điểm cần cập nhật"}>
        {preview.issues.length ? "Sửa các dòng được liệt kê rồi kiểm tra lại tệp." : preview.canImport ? `${preview.changes.length} ô điểm sẵn sàng lưu nháp.` : undefined}
      </StatusNotice>
      {preview.issues.length > 0 && <Table size="small" rowKey={(issue) => JSON.stringify(issue)}
        dataSource={preview.issues} pagination={{ pageSize: 8, hideOnSinglePage: true }} scroll={{ x: "max-content" }} columns={[
          { title: "Dòng Excel", dataIndex: "row", render: (value: number | null) => value || "–" },
          { title: "Cột", dataIndex: "column", render: (value: string | null) => value || "–" },
          { title: "Nội dung cần sửa", dataIndex: "message" },
        ]} />}
      {!preview.issues.length && preview.changes.length > 0 && <Table size="small"
        rowKey={(change) => `${change.row}-${change.column}`} dataSource={preview.changes}
        pagination={{ pageSize: 8, hideOnSinglePage: true }} scroll={{ x: "max-content" }} columns={[
          { title: "Dòng Excel", dataIndex: "row" },
          { title: "MSHS", dataIndex: "studentCode" },
          { title: "Họ và tên", dataIndex: "studentName" },
          { title: "Cột điểm", dataIndex: "column" },
          { title: "Điểm cũ", dataIndex: "oldScore", align: "right", render: formatScore },
          { title: "Điểm mới", dataIndex: "newScore", align: "right", render: formatScore },
        ]} />}
    </Space>}
  </Modal>;
}
