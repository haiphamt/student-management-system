import { Alert, Button, Checkbox, Col, Form, Input, Row, Select, Space, message } from "antd";
import { useState } from "react";
import { createRole, listPermissions, listRoles, updateRole, type RoleInput } from "../api/administration";
import { problem } from "../api/requests";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

const roleCodePattern = /^[A-Z][A-Z0-9_]{0,31}$/;
const reservedAdminPermissions = new Set(["USER_MANAGE", "ROLE_MANAGE"]);
const adminConfigPermissions = new Set(["CONFIG_VIEW", "CONFIG_WRITE"]);
const teacherPermissions = new Set([
  "SCHOOL_VIEW", "ROSTER_VIEW", "CONFIG_VIEW", "TEACHING_VIEW",
  "GRADE_VIEW", "GRADE_WRITE", "GRADE_LOCK", "GRADE_REQUEST",
]);

function canChangeGrant(role: string | undefined, permission: string) {
  if (role === "ADMIN") return adminConfigPermissions.has(permission);
  if (role === "STUDENT") return permission === "SELF_VIEW";
  if (role === "TEACHER") return teacherPermissions.has(permission);
  return permission !== "SELF_VIEW" && !reservedAdminPermissions.has(permission);
}

export default function RolesPage() {
  const { refresh } = useSession();
  const [revision, setRevision] = useState(0);
  const [role, setRole] = useState<string | null>("ACADEMIC_STAFF");
  const [saving, setSaving] = useState(false);
  const [messages, holder] = message.useMessage();
  const roles = useRemote(listRoles, "Không tải được vai trò", revision);
  const permissions = useRemote(listPermissions, "Không tải được danh sách quyền");
  const selected = roles.value?.find((item) => item.code === role);
  const adding = role === null;
  const visiblePermissions = selected?.code === "ADMIN"
    ? permissions.value?.filter(({ code }) => reservedAdminPermissions.has(code) || adminConfigPermissions.has(code))
    : permissions.value;

  async function submit(values: RoleInput) {
    const input = {
      code: selected?.code ?? values.code.trim().toUpperCase(),
      name: values.name.trim(),
      permissions: values.permissions,
    };
    setSaving(true);
    try {
      const saved = adding ? await createRole(input) : await updateRole(input);
      setRole(saved.code);
      setRevision((old) => old + 1);
      await refresh();
      messages.success(adding ? "Đã tạo vai trò" : "Đã cập nhật vai trò");
    } catch (error) {
      messages.error(problem(error, "Không lưu được vai trò"));
    } finally {
      setSaving(false);
    }
  }

  return <PageCard title="Cấu hình quyền theo vai trò">
    {holder}
    {(roles.error || permissions.error) && <Alert title={roles.error || permissions.error} type="error" showIcon style={{ marginBottom: 16 }} />}
    <Space wrap style={{ marginBottom: 16 }}>
      <label htmlFor="role-config">Vai trò</label>
      <Select id="role-config" value={role ?? undefined} onChange={setRole} loading={roles.loading}
        disabled={saving || !roles.value} placeholder="Chọn vai trò" style={{ width: 220 }}
        options={roles.value?.map(({ code, name }) => ({ value: code, label: name }))} />
      <Button type="primary" disabled={adding || saving || !roles.value || !permissions.value} onClick={() => setRole(null)}>Thêm vai trò</Button>
    </Space>
    {(adding || selected) && <Form<RoleInput> key={selected?.code ?? "new"} layout="vertical"
      initialValues={selected ?? { permissions: [] }} disabled={saving} onFinish={submit}>
      <Row gutter={16}>
        <Col xs={24} sm={12}>
          <Form.Item name="name" label="Tên vai trò" rules={[{ required: true, whitespace: true, message: "Nhập tên vai trò." }]}>
            <Input maxLength={100} />
          </Form.Item>
        </Col>
        <Col xs={24} sm={12}>
          <Form.Item name="code" label="Mã vai trò" rules={[{ validator: async (_, value?: string) => {
            if (!adding) return;
            const code = value?.trim().toUpperCase() ?? "";
            if (!roleCodePattern.test(code)) {
              throw new Error("Nhập tối đa 32 ký tự, bắt đầu bằng chữ cái. Có thể dùng chữ không dấu, số và dấu gạch dưới.");
            }
            if (roles.value?.some((item) => item.code === code)) throw new Error("Mã vai trò đã được sử dụng.");
          } }]}>
            <Input disabled={!adding} maxLength={32} placeholder="Ví dụ BAN_GIAM_HIEU" />
          </Form.Item>
        </Col>
      </Row>
      <Form.Item name="permissions" label="Quyền">
        <Checkbox.Group style={{ display: "block" }} disabled={saving || permissions.loading}>
          <Row gutter={[12, 10]}>{visiblePermissions?.map((permission) => <Col key={permission.code} xs={24} sm={12} lg={8}>
            <Checkbox value={permission.code} disabled={!canChangeGrant(selected?.code, permission.code)}>
              {permission.name || permission.code}
            </Checkbox>
          </Col>)}</Row>
        </Checkbox.Group>
      </Form.Item>
      <Space wrap>
        <Button type="primary" htmlType="submit" disabled={!permissions.value} loading={saving}>{adding ? "Tạo vai trò" : "Lưu vai trò"}</Button>
        {adding && <Button onClick={() => setRole("ACADEMIC_STAFF")}>Hủy</Button>}
      </Space>
    </Form>}
  </PageCard>;
}
