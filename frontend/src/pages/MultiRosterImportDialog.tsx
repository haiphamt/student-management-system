import { Alert, Button, Modal, Space, Table } from "antd";
import { DownloadOutlined, FolderOpenOutlined } from "@ant-design/icons";
import { useRef, useState } from "react";
import { downloadMultiRosterTemplate, importMultiRoster, type MultiRosterPreview } from "../api/classes";
import { problem } from "../api/requests";

interface Props {
  semesterId: number;
  period: string;
  onClose: () => void;
  onComplete: (count: number) => void;
}

export default function MultiRosterImportDialog({ semesterId, period, onClose, onComplete }: Props) {
  const [file, setFile] = useState<File>();
  const [preview, setPreview] = useState<MultiRosterPreview>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const picker = useRef<HTMLInputElement>(null);
  const rows = preview?.valid ? preview.rows : preview?.rows.filter((row) => row.error);
  const reviewed = preview?.valid === true;
  const classCount = reviewed ? new Set(preview.rows.map((row) => row.className)).size : 0;

  async function downloadTemplate() {
    setDownloading(true);
    setError(undefined);
    try {
      await downloadMultiRosterTemplate();
    } catch {
      setError("Không tải được mẫu Excel. Vui lòng thử lại.");
    } finally {
      setDownloading(false);
    }
  }

  async function submit() {
    if (!file || busy) return;
    setBusy(true);
    setError(undefined);
    try {
      const result = await importMultiRoster(semesterId, file, reviewed ? "confirm" : "preview");
      if (reviewed && result.valid) onComplete(result.rows.length);
      else setPreview(result);
    } catch (failure) {
      setError(problem(failure, "Không xử lý được tệp Excel."));
    } finally {
      setBusy(false);
    }
  }

  return <Modal open title="Xếp nhiều lớp từ Excel" width={760} centered
    okText={reviewed ? "Xác nhận xếp lớp" : "Kiểm tra tệp"} cancelText="Đóng"
    onCancel={onClose} onOk={() => void submit()} confirmLoading={busy} closable={!busy}
    keyboard={!busy} mask={{ closable: !busy }} cancelButtonProps={{ disabled: busy }}
    okButtonProps={{ disabled: !file || (preview != null && !reviewed) }}>
    <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      <div>
        <strong>{period}</strong>
        <p>Điền MSHS và tên lớp đích của mỗi học sinh. Tệp .xlsx hoặc .xls, tối đa 500 dòng và 2 MB.</p>
        <Space wrap>
          <Button icon={<DownloadOutlined aria-hidden="true" />} loading={downloading} disabled={busy} onClick={() => void downloadTemplate()}>Tải mẫu Excel</Button>
          <Button icon={<FolderOpenOutlined aria-hidden="true" />} disabled={busy} onClick={() => picker.current?.click()}>Chọn tệp Excel</Button>
          <input ref={picker} type="file" accept=".xlsx,.xls" hidden disabled={busy}
            onChange={(event) => {
              const selected = event.target.files?.[0];
              event.target.value = "";
              if (!selected) return;
              setPreview(undefined);
              if (selected.size > 2 * 1024 * 1024) {
                setError("Tệp vượt quá 2 MB.");
                setFile(undefined);
                return;
              }
              setError(undefined);
              setFile(selected);
            }} />
        </Space>
        {file && <div aria-live="polite" style={{ marginTop: 8, overflowWrap: "anywhere" }}>{file.name}</div>}
      </div>
      {error && <Alert type="error" title={error} />}
      {preview && <>
        {reviewed
          ? <p role="status"><strong>{preview.rows.length} học sinh · {classCount} lớp</strong> sẵn sàng để xếp.</p>
          : <Alert type="error" title="Tệp cần chỉnh sửa trước khi xếp lớp"
            description="Sửa các dòng bên dưới, sau đó chọn lại tệp để kiểm tra." />}
        <Table key={String(preview.valid)} rowKey="row" size="small" dataSource={rows} scroll={{ x: "max-content" }}
          pagination={{ pageSize: 8, showSizeChanger: false }} columns={[
            { title: "Dòng", dataIndex: "row", width: 72 },
            { title: "MSHS", dataIndex: "studentCode" },
            { title: "Họ và tên", dataIndex: "name", render: (name) => name ?? "–" },
            { title: "Lớp đích", dataIndex: "className" },
            ...(!reviewed ? [{ title: "Nội dung cần sửa", dataIndex: "error" }] : []),
          ]} />
      </>}
    </Space>
  </Modal>;
}
