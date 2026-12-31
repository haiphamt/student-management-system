import { ArrowLeftOutlined, FolderOpenOutlined } from "@ant-design/icons";
import { Button, Input, Modal, Space, Table, Tabs, Tag, Typography } from "antd";
import { useRef, useState } from "react";
import type { Account, RoleConfig } from "../api/administration";
import { downloadWorkbook, problem } from "../api/requests";
import { downloadStaffTemplate, issueStaff, previewStaff, type StaffCandidate } from "../api/staffBatchAccounts";
import type { StudentBatchResult } from "../api/studentBatchAccounts";
import PageCard from "../components/PageCard";
import StatusNotice from "../components/StatusNotice";

const labels = {
  READY: "Cấp mới",
  PENDING: "Chờ cấp mật khẩu",
  LOCKED: "Đã khóa",
  ACTIVE: "Đã có tài khoản",
  OTHER_ROLE: "Tên đăng nhập thuộc vai trò khác",
  DUPLICATE: "Trùng tên đăng nhập trong danh sách",
  MISMATCH: "Họ tên khác hồ sơ chờ kích hoạt",
  INVALID: "Kiểm tra họ tên và tên đăng nhập @qlhs.com",
};

function eligible(row: StaffCandidate) {
  return row.status === "READY" || row.status === "PENDING";
}

function parseList(text: string) {
  return text.split(/\r?\n/).flatMap((line, index) => {
    if (!line.trim()) return [];
    const [name, ...rest] = line.split(/[,;\t]/);
    return [{ row: index + 1, name, username: rest.join(",") }];
  });
}

interface Props {
  role: RoleConfig;
  accounts: Account[];
  onBack: () => void;
  onIssued: () => void;
}

export default function StaffBatchAccountsPage({ role, accounts, onBack, onIssued }: Props) {
  const [mode, setMode] = useState("list");
  const [text, setText] = useState("");
  const [file, setFile] = useState<File>();
  const picker = useRef<HTMLInputElement>(null);
  const [rows, setRows] = useState<StaffCandidate[]>();
  const [selected, setSelected] = useState<number[]>([]);
  const [busy, setBusy] = useState<"preview" | "issue" | "template">();
  const [confirm, setConfirm] = useState(false);
  const [error, setError] = useState<string>();
  const [result, setResult] = useState<StudentBatchResult>();
  const existing = accounts.filter(account => account.role === role.code && !account.active)
    .map((account, index) => ({ row: index + 1, name: account.displayName, username: account.username }));
  const source = mode === "excel" ? file : mode === "existing" ? existing : parseList(text);
  const allowed = rows?.filter(eligible) ?? [];
  const chosen = allowed.filter(row => selected.includes(row.row));
  const created = chosen.filter(row => row.status === "READY").length;
  const filename = `Tai_khoan_${role.code}.xlsx`;

  function reset() {
    setRows(undefined);
    setSelected([]);
    setError(undefined);
    setResult(undefined);
  }

  async function preview() {
    if (!source || busy) return;
    reset();
    setBusy("preview");
    try {
      const candidates = await previewStaff(role.code, source);
      setRows(candidates);
    } catch (failure) {
      setError(problem(failure, "Không kiểm tra được danh sách tài khoản."));
    } finally {
      setBusy(undefined);
    }
  }

  async function getTemplate() {
    setBusy("template");
    try {
      await downloadStaffTemplate();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Không tải được mẫu Excel.");
    } finally {
      setBusy(undefined);
    }
  }

  async function issue() {
    if (!chosen.length || busy) return;
    setBusy("issue");
    setError(undefined);
    try {
      const completed = await issueStaff(role.code, chosen);
      reset();
      setResult(completed);
      setFile(undefined);
      setText("");
      onIssued();
      downloadWorkbook(completed.file, filename);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Không cấp được tài khoản.");
      setRows(undefined);
      setSelected([]);
    } finally {
      setConfirm(false);
      setBusy(undefined);
    }
  }

  return <PageCard title={`Cấp tài khoản hàng loạt · ${role.name}`}>
    <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      <Button disabled={!!busy} icon={<ArrowLeftOutlined />} onClick={onBack}>Về danh sách tài khoản</Button>
      <Tabs activeKey={mode} onChange={key => { setMode(key); reset(); }} items={[
        { key: "list", label: "Nhập danh sách", disabled: !!busy },
        { key: "excel", label: "Từ Excel", disabled: !!busy },
        { key: "existing", label: "Chưa kích hoạt", disabled: !!busy },
      ]} />
      {mode === "list" && <div>
        <label htmlFor="staff-list">Nhập tối đa 500 dòng. Mỗi dòng gồm họ tên và tên đăng nhập, cách nhau bằng dấu phẩy hoặc phím Tab.</label>
        <Input.TextArea id="staff-list" autoSize={{ minRows: 4, maxRows: 10 }} style={{ marginTop: 8 }}
          disabled={!!busy} value={text} placeholder={"Nguyễn Văn An, annguyenv@qlhs.com\nTrần Thị Thu, thutrant@qlhs.com"}
          onChange={event => { setText(event.target.value); reset(); }} />
      </div>}
      {mode === "excel" && <Space wrap>
        <Button loading={busy === "template"} disabled={!!busy} onClick={getTemplate}>Tải mẫu Excel</Button>
        <input type="file" ref={picker} hidden disabled={!!busy} accept=".xlsx" onChange={event => {
          const picked = event.target.files?.[0];
          event.target.value = "";
          if (!picked) return;
          reset();
          const valid = /\.xlsx$/i.test(picked.name) && picked.size > 0 && picked.size <= 2 * 1024 * 1024;
          setFile(valid ? picked : undefined);
          if (!valid) setError("Chọn tệp .xlsx có dữ liệu và dung lượng tối đa 2 MB.");
        }} />
        <Button disabled={!!busy} icon={<FolderOpenOutlined />} onClick={() => picker.current?.click()}>Chọn tệp Excel</Button>
        <Typography.Text>{file?.name ?? "Chưa chọn tệp"}</Typography.Text>
      </Space>}
      {mode === "existing" && <Typography.Text>{existing.length
        ? "Chỉ có thể chọn tài khoản đang chờ cấp mật khẩu lần đầu."
        : "Không có tài khoản nào chờ kích hoạt."}</Typography.Text>}
      <div><Button type={rows ? "default" : "primary"} loading={busy === "preview"}
        disabled={!!busy || !source || (Array.isArray(source) && !source.length)} onClick={preview}>
        Xem trước danh sách
      </Button></div>
      {error && <StatusNotice banner kind="error" title={error} />}
      {result && <StatusNotice banner kind="success" title={`Đã cấp tài khoản · ${role.name}`}
        stats={[{ label: "Cấp mới", value: result.created }, { label: "Kích hoạt", value: result.activated },
          { label: "Bỏ qua khi lưu", value: result.skipped }]}
        detail={<Button onClick={() => downloadWorkbook(result.file, filename)}>Tải lại Excel bàn giao</Button>}>
        Chuyển thông tin đăng nhập riêng cho từng người.
      </StatusNotice>}
      {rows && <>
        <Space wrap>
          <Typography.Text aria-live="polite">{rows.length} dòng · {allowed.length} đủ điều kiện · {rows.length - allowed.length} bỏ qua · <strong>{chosen.length} đã chọn</strong></Typography.Text>
          <Button disabled={!!busy || allowed.length === chosen.length} onClick={() => setSelected(allowed.map(item => item.row))}>Chọn tất cả đủ điều kiện</Button>
          <Button disabled={!!busy || !chosen.length} onClick={() => setSelected([])}>Bỏ chọn tất cả</Button>
        </Space>
        <Table<StaffCandidate> size="small" rowKey="row" dataSource={rows} scroll={{ x: "max-content" }}
          pagination={{ pageSize: 15, hideOnSinglePage: true, showSizeChanger: false }}
          rowSelection={{ selectedRowKeys: selected, preserveSelectedRowKeys: true, hideSelectAll: true,
            onChange: keys => setSelected(keys.map(Number)),
            getCheckboxProps: row => ({ disabled: !!busy || !eligible(row), "aria-label": `Chọn dòng ${row.row}` }),
          }} columns={[
            { title: mode === "excel" ? "Dòng Excel" : "Dòng", dataIndex: "row" },
            { title: "Họ và tên", dataIndex: "name" },
            { title: "Tên đăng nhập", dataIndex: "username" },
            { title: "Trạng thái", render: (_, row) =>
              <Tag color={eligible(row) ? "blue" : "default"}>{labels[row.status]}</Tag> },
          ]} />
        <div><Button type="primary" disabled={!!busy || !chosen.length} onClick={() => setConfirm(true)}>Cấp tài khoản</Button></div>
      </>}
    </Space>
    <Modal title={`Cấp ${chosen.length} tài khoản · ${role.name}?`} open={confirm}
      onCancel={() => setConfirm(false)} onOk={issue} okText="Xác nhận cấp" cancelText="Hủy"
      confirmLoading={!!busy} cancelButtonProps={{ disabled: !!busy }} closable={!busy} keyboard={!busy} mask={{ closable: !busy }}>
      <p>Cấp mới {created} · Kích hoạt {chosen.length - created}</p>
      <p>Người nhận phải đổi mật khẩu tạm trong tệp Excel ở lần đăng nhập đầu tiên.</p>
    </Modal>
  </PageCard>;
}
