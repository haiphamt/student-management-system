import { Alert, Button, Checkbox, Col, Row, Select, Space, message } from "antd";
import { useState } from "react";
import { listPermissions, listRoles, saveRole } from "../api/administration";
import { problem } from "../api/requests";
import { roleLabel, type Role } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

export default function RolesPage() {
  const { refresh } = useSession();
  const [revision, setRevision] = useState(0);
  const [role, setRole] = useState<Role>("ACADEMIC_STAFF");
  const [draft, setDraft] = useState<string[]>();
  const [saving, setSaving] = useState(false);
  const [messages, holder] = message.useMessage();
  const roles = useRemote(listRoles, "Không tải được vai trò", revision);
  const permissions = useRemote(listPermissions, "Không tải được danh sách quyền");
  const selected = roles.value?.find((item) => item.code === role);

  async function submit() {
    if (!draft) return;
    setSaving(true);
    try {
      await saveRole(role, draft);
      setDraft(undefined);
      setRevision((old) => old + 1);
      await refresh();
      messages.success("Đã cập nhật quyền theo vai trò");
    } catch (error) {
      messages.error(problem(error, "Không lưu được quyền"));
    } finally {
      setSaving(false);
    }
  }

  return <PageCard title="Cấu hình quyền theo vai trò">
    {holder}
    {(roles.error || permissions.error) && <Alert title={roles.error || permissions.error} type="error" showIcon />}
    <Space wrap style={{ marginBottom: 16 }}>
      <label htmlFor="role-config">Vai trò</label>
      <Select id="role-config" value={role} onChange={(next) => { setRole(next); setDraft(undefined); }} loading={roles.loading} disabled={saving} style={{ width: 190 }} options={roles.value?.map(({ code }) => ({ value: code, label: roleLabel[code] }))} />
    </Space>
    {selected && <>
      <Checkbox.Group onChange={setDraft} value={draft ?? selected.permissions} disabled={saving || permissions.loading} style={{ display: "block" }}>
        <Row gutter={[12, 10]}>{permissions.value?.map((permission) => <Col key={permission.code} xs={24} sm={12} lg={8}><Checkbox value={permission.code}>{permission.name || permission.code}</Checkbox></Col>)}</Row>
      </Checkbox.Group>
      <Button type="primary" disabled={draft === undefined} loading={saving} style={{ marginTop: 16 }} onClick={() => void submit()}>Lưu quyền</Button>
    </>}
  </PageCard>;
}
