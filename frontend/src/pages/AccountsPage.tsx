import { Alert, Button, Form, Input, InputNumber, Modal, Select, Space, Switch, Table, Tag, message } from "antd";
import { useRef, useState } from "react";
import { createAccount, listAccounts, updateAccount, type Account, type AccountInput } from "../api/administration";
import { problem } from "../api/requests";
import { roleLabel } from "../auth/access";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

const usernameDomain = "@qlhs.com";
const usernamePattern = /^[a-z0-9]{1,91}@qlhs\.com$/;

function suggestUsername(displayName: string, accounts: Account[]) {
  const words = displayName.toLowerCase().normalize("NFD")
    .replace(/\p{M}/gu, "").replace(/đ/g, "d").match(/[a-z]+/g) ?? [];
  const firstWord = words[0];
  const givenName = words.at(-1);
  if (!firstWord || !givenName) return "";

  const base = words.length === 1
    ? firstWord
    : givenName + firstWord + words.slice(1, -1).map((word) => word.charAt(0)).join("");
  const occupied = new Set(accounts.map((account) => account.username.toLowerCase()));
  let username = base.slice(0, 91) + usernameDomain;

  for (let number = 2; occupied.has(username); number += 1) {
    const suffix = String(number);
    username = base.slice(0, 91 - suffix.length) + suffix + usernameDomain;
  }
  return username;
}

export default function AccountsPage() {
  const [revision, setRevision] = useState(0);
  const [selected, setSelected] = useState<Account | null>();
  const [saving, setSaving] = useState(false);
  const [form] = Form.useForm<AccountInput>();
  const usernameEdited = useRef(false);
  const role = Form.useWatch("role", form);
  const [messages, holder] = message.useMessage();
  const accounts = useRemote(listAccounts, "Không tải được danh sách tài khoản", revision);

  function open(account: Account | null) {
    usernameEdited.current = false;
    form.resetFields();
    setSelected(account);
    form.setFieldsValue(account ?? { role: "TEACHER", active: true, studentId: null });
  }

  async function submit(values: AccountInput) {
    const inputUsername = values.username.trim();
    const body = {
      ...values,
      username: inputUsername === selected?.username ? inputUsername : inputUsername.toLowerCase(),
      displayName: values.displayName.trim(),
      studentId: values.role === "STUDENT" ? values.studentId : null,
      password: values.password || undefined,
    };
    setSaving(true);
    try {
      if (selected) await updateAccount(selected.id, body);
      else await createAccount(body);
      setSelected(undefined);
      setRevision((old) => old + 1);
      messages.success("Đã lưu tài khoản");
    } catch (error) {
      messages.error(problem(error, "Không lưu được tài khoản"));
    } finally {
      setSaving(false);
    }
  }

  return <PageCard title="Quản lý tài khoản">
    {holder}
    {accounts.error && <Alert title={accounts.error} type="error" showIcon style={{ marginBottom: 12 }} />}
    <Space style={{ marginBottom: 12 }}><Button type="primary" onClick={() => open(null)}>Thêm tài khoản</Button></Space>
    <Table<Account> rowKey="id" size="small" loading={accounts.loading} dataSource={accounts.value ?? []} scroll={{ x: "max-content" }} columns={[
      { title: "Tên đăng nhập", dataIndex: "username" }, { title: "Họ và tên", dataIndex: "displayName" },
      { title: "Vai trò", render: (_, account) => roleLabel[account.role] },
      { title: "Mã học sinh", render: (_, account) => account.studentId ?? "–" },
      { title: "Trạng thái", render: (_, account) => <Tag color={account.active ? "green" : "default"}>{account.active ? "Đang hoạt động" : "Đã khóa"}</Tag> },
      { title: "Hành động", render: (_, account) => <Button type="link" onClick={() => open(account)}>Chỉnh sửa</Button> },
    ]} />
    <Modal title={selected ? "Chỉnh sửa tài khoản" : "Thêm tài khoản"} open={selected !== undefined} okText="Lưu" cancelText="Hủy" onCancel={() => setSelected(undefined)} onOk={() => form.submit()} confirmLoading={saving}>
      <Form<AccountInput> form={form} layout="vertical" onFinish={submit} onValuesChange={(fields: Partial<AccountInput>) => {
        if (fields.username !== undefined) usernameEdited.current = Boolean(fields.username.trim());
        if (selected === null && fields.displayName !== undefined && !usernameEdited.current) {
          form.setFieldValue("username", suggestUsername(fields.displayName, accounts.value ?? []));
        }
      }}>
        <Form.Item name="displayName" label="Họ và tên" rules={[{ required: true, whitespace: true }]}><Input maxLength={160} /></Form.Item>
        <Form.Item name="username" label="Tên đăng nhập" rules={[
          { required: true, whitespace: true, message: "Nhập tên đăng nhập." },
          { validator: async (_, value?: string) => {
            const username = value?.trim();
            if (!username || username === selected?.username) return;
            const normalized = username.toLowerCase();
            if (!usernamePattern.test(normalized)) throw new Error("Dùng chữ không dấu, số và đuôi @qlhs.com.");
            if (accounts.value?.some((account) => account.id !== selected?.id && account.username.toLowerCase() === normalized)) {
              throw new Error("Tên đăng nhập đã được sử dụng.");
            }
          } },
        ]}><Input autoComplete="off" inputMode="email" maxLength={100} placeholder="Ví dụ haihoangt@qlhs.com" /></Form.Item>
        <Form.Item name="role" label="Vai trò" rules={[{ required: true }]}><Select options={Object.entries(roleLabel).map(([value, label]) => ({ value, label }))} /></Form.Item>
        {role === "STUDENT" && <Form.Item name="studentId" label="Mã học sinh" rules={[{ required: true }]}><InputNumber min={1} precision={0} style={{ width: "100%" }} /></Form.Item>}
        <Form.Item name="password" label={selected ? "Mật khẩu mới (nếu đổi)" : "Mật khẩu"} rules={[{ required: !selected }, { min: 8, message: "Dùng ít nhất 8 ký tự" }]}><Input.Password autoComplete="new-password" /></Form.Item>
        <Form.Item name="active" label="Hoạt động" valuePropName="checked"><Switch /></Form.Item>
      </Form>
    </Modal>
  </PageCard>;
}
