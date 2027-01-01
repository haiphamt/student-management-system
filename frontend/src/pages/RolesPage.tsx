import { Alert, Button, Checkbox, Col, Form, Input, Popconfirm, Row, Select, Space, message } from "antd";
import { useState } from "react";
import { createRole, deleteRole, listPermissions, listRoles, updateRole, type RoleInput } from "../api/administration";
import { problem } from "../api/requests";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

const builtIn = new Set(["ADMIN", "TEACHER", "ACADEMIC_STAFF", "STUDENT", "SCHOOL_LEADERSHIP"]);
const normalize = (name: string) => name.normalize().trim().replace(/\s+/gu, " ").toLowerCase();
const reservedAdminPermissions = new Set(["USER_MANAGE", "ROLE_MANAGE"]);
const teacherPermissions = new Set([
  "SCHOOL_VIEW", "ROSTER_VIEW", "CONFIG_VIEW", "TEACHING_VIEW",
  "GRADE_VIEW", "GRADE_WRITE", "GRADE_LOCK", "GRADE_REQUEST", "HOMEROOM_VIEW",
]);

function canChangeGrant(role: string | undefined, permission: string) {
  if (role === "ADMIN") return false;
  if (role === "STUDENT") return permission === "SELF_VIEW";
  if (role === "TEACHER") return teacherPermissions.has(permission);
  return permission !== "SELF_VIEW" && !reservedAdminPermissions.has(permission);
}

export default function RolesPage() {
  const { refresh } = useSession();
  const [revision, setRevision] = useState(0);
  const [role, setRole] = useState<string | null>("ACADEMIC_STAFF");
  const [nameError, setNameError] = useState<string>();
  const [saving, setSaving] = useState(false);
  const [messages, holder] = message.useMessage();
  const roles = useRemote(listRoles, "Không tải được vai trò", revision);
  const permissions = useRemote(listPermissions, "Không tải được danh sách quyền");
  const selected = roles.value?.find((item) => item.code === role);
  const adding = role === null;
  const visiblePermissions = selected?.code === "ADMIN"
    ? permissions.value?.filter(({ code }) => reservedAdminPermissions.has(code))
    : permissions.value;

  function choose(code: string | null) {
    setNameError(undefined);
    setRole(code);
  }

  async function removeSelected() {
    if (!selected || builtIn.has(selected.code)) return;
    setSaving(true);
    try {
      await deleteRole(selected.code);
      choose("ACADEMIC_STAFF");
      setRevision((old) => old + 1);
      messages.success("Đã xóa vai trò");
    } catch (error) {
      messages.error(problem(error, "Không xóa được vai trò"));
    } finally {
      setSaving(false);
    }
  }

  async function submit(values: RoleInput) {
    const input = {
      code: selected?.code ?? "",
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
      const reason = problem(error, "Không lưu được vai trò");
      if (reason.startsWith("Tên vai trò")) setNameError(reason);
      else messages.error(reason);
    } finally {
      setSaving(false);
    }
  }

  return <PageCard title="Cấu hình quyền theo vai trò">
    {holder}
    {(roles.error || permissions.error) && <Alert title={roles.error || permissions.error} type="error" showIcon style={{ marginBottom: 16 }} />}
    <Space wrap style={{ marginBottom: 16 }}>
      <label htmlFor="role-config">Vai trò</label>
      <Select id="role-config" value={role ?? undefined} onChange={choose} loading={roles.loading}
        disabled={saving || !roles.value} placeholder="Chọn vai trò" style={{ minWidth: 240, maxWidth: "100%" }}
        options={roles.value?.map(({ code, name }) => ({ value: code, label: name + " · " + code }))} />
      <Button type="primary" disabled={adding || saving || !roles.value || !permissions.value} onClick={() => choose(null)}>Thêm vai trò</Button>
    </Space>
    {(adding || selected) && <Form<RoleInput> key={selected?.code ?? "new"} layout="vertical"
      initialValues={selected ?? { permissions: [] }} disabled={saving} onFinish={submit}>
      <Row gutter={16}>
        <Col xs={24} sm={12}>
          <Form.Item name="name" label="Tên vai trò" {...(nameError ? { validateStatus: "error" as const, help: nameError } : {})}
            rules={[{ required: true, whitespace: true, message: "Nhập tên vai trò." }, {
              validator: async (_, value?: string) => {
                if (value && roles.value?.some(item => item.code !== selected?.code && normalize(item.name) === normalize(value)))
                  throw new Error("Tên vai trò đã tồn tại. Vui lòng chọn tên khác.");
              },
            }]}>
            <Input maxLength={100} onChange={() => setNameError(undefined)} />
          </Form.Item>
        </Col>
        <Col xs={24} sm={12}>
          <Form.Item label="Mã vai trò">
            <Input disabled value={selected?.code ?? "Tự tạo khi lưu"} />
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
        {adding && <Button onClick={() => choose("ACADEMIC_STAFF")}>Hủy</Button>}
        {selected && builtIn.has(selected.code) && <span>Vai trò mặc định của hệ thống. Chỉ có thể xóa vai trò tự tạo chưa gán cho tài khoản.</span>}
        {selected && !builtIn.has(selected.code) && <Popconfirm title={"Xóa vai trò " + selected.name + "?"}
          description="Chỉ xóa được khi không còn tài khoản sử dụng." okText="Xóa" cancelText="Hủy" onConfirm={removeSelected}>
          <Button danger disabled={saving}>Xóa vai trò</Button>
        </Popconfirm>}
      </Space>
    </Form>}
  </PageCard>;
}
