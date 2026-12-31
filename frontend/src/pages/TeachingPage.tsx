import { Alert, Button, Descriptions, Form, Input, Modal, Select, Space, Table, Tag, message } from "antd";
import { useCallback, useState } from "react";
import { addAssignment, getTeacherProfile, listAssignments, listTeachers, updateAssignment, type TeachingAssignment } from "../api/administration";
import { getSemesterSubjects } from "../api/schoolYears";
import { getWorkflow, semesterLabel } from "../api/workflow";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

type AssignmentForm = Pick<TeachingAssignment, "teacherUserId" | "classTermId" | "semesterSubjectId"> & { semesterId: number };

export default function TeachingPage() {
  const { actor } = useSession();
  const write = can(actor, "TEACHING_WRITE");
  const staff = actor?.role !== "TEACHER" && actor?.role !== "STUDENT";
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [revision, setRevision] = useState(0);
  const [profileId, setProfileId] = useState<number>();
  const [profileTerm, setProfileTerm] = useState<number>();
  const [search, setSearch] = useState("");
  const [form] = Form.useForm<AssignmentForm>();
  const term = Form.useWatch("semesterId", form);
  const [messages, holder] = message.useMessage();
  const assignments = useRemote(listAssignments, "Không tải được phân công", revision);
  const teachers = useRemote(write ? listTeachers : null, "Không tải được danh sách giáo viên");
  const catalog = useRemote(open || profileId != null ? getWorkflow : null, "Không tải được danh mục học kỳ, lớp và môn");
  const loadSubjects = useCallback(() => getSemesterSubjects(term!), [term]);
  const subjects = useRemote(open && term != null ? loadSubjects : null, "Không tải được môn áp dụng");
  const loadProfile = useCallback(() => getTeacherProfile(profileId!), [profileId]);
  const profile = useRemote(profileId == null ? null : loadProfile, "Không tải được hồ sơ giáo viên", revision);
  const q = search.trim().toLocaleLowerCase("vi");
  const rows = (assignments.value ?? []).filter(item =>
    [item.teacherName, item.className, item.subjectName].some(value => value.toLocaleLowerCase("vi").includes(q)));
  const profileRooms = profile.value?.homerooms.filter(item => profileTerm == null || item.semesterId === profileTerm) ?? [];

  function showProfile(id: number) {
    setProfileTerm(undefined);
    setProfileId(id);
  }

  async function save(action: () => Promise<unknown>, close?: boolean) {
    setSaving(true);
    try {
      await action();
      setRevision(old => old + 1);
      if (close) setOpen(false);
      messages.success("Đã cập nhật phân công");
    } catch (error) {
      messages.error(problem(error, "Không lưu được phân công"));
    } finally {
      setSaving(false);
    }
  }

  return <PageCard title="Phân công giảng dạy">
    {holder}
    {(assignments.error || teachers.error) && <Alert type="error" title={assignments.error || teachers.error} showIcon />}
    <Space wrap style={{ marginBottom: 12 }}>
      {write && <Button type="primary" onClick={() => { form.resetFields(); setOpen(true); }}>Thêm phân công</Button>}
      <Input aria-label="Tìm theo giáo viên, lớp hoặc môn" placeholder="Tìm giáo viên, lớp hoặc môn" allowClear
        value={search} onChange={event => setSearch(event.target.value)} />
      {write && <Select<number> aria-label="Mở hồ sơ giáo viên" placeholder="Mở hồ sơ giáo viên" style={{ minWidth: 230 }}
        showSearch optionFilterProp="label" value={undefined} loading={teachers.loading}
        options={teachers.value?.map(t => ({ value: t.id, label: t.displayName + " · " + t.username }))}
        onChange={showProfile} />}
    </Space>
    <Table<TeachingAssignment> rowKey="id" size="small" loading={assignments.loading} dataSource={rows} scroll={{ x: "max-content" }} columns={[
      { title: "Giáo viên", dataIndex: "teacherName", render: (name: string, row) => staff
        ? <Button type="link" onClick={() => showProfile(row.teacherUserId)}>{name}</Button> : name },
      { title: "Lớp", dataIndex: "className" },
      { title: "Môn", dataIndex: "subjectName" },
      { title: "Học kỳ", dataIndex: "term" },
      { title: "Trạng thái", render: (_, row) => <Tag color={row.active ? "green" : "default"}>{row.active ? "Có hiệu lực" : "Đã dừng"}</Tag> },
      ...(write ? [{ title: "Hành động", render: (_: unknown, row: TeachingAssignment) =>
        <Button type="link" disabled={saving} onClick={() => void save(() => updateAssignment(row.id, !row.active))}>{row.active ? "Dừng" : "Kích hoạt"}</Button> }] : []),
    ]} />

    <Modal title="Hồ sơ giáo viên" open={profileId != null} width={780} onCancel={() => setProfileId(undefined)} footer={null}
      loading={profile.loading}>
      {profile.error && <Alert showIcon type="error" title={profile.error} />}
      {profile.value && <Space orientation="vertical" style={{ width: "100%" }}>
        <Descriptions size="small" bordered items={[
          { key: "name", label: "Họ và tên", children: profile.value.teacher.displayName },
          { key: "username", label: "Tài khoản", children: profile.value.teacher.username },
          { key: "active", label: "Trạng thái", children: profile.value.active ? "Đang hoạt động" : "Đã khóa" },
        ]} />
        <Select<number> aria-label="Lọc học kỳ của hồ sơ giáo viên" placeholder="Tất cả học kỳ" allowClear style={{ minWidth: 240 }}
          value={profileTerm} onChange={setProfileTerm} options={catalog.value?.semesters.map(item => ({ value: item.id, label: semesterLabel(item) }))} />
        <div>
          <strong>Lớp chủ nhiệm</strong>
          {profileRooms.length ? <ul>{profileRooms.map(item =>
            <li key={item.semesterId + ":" + item.className}>{item.year} · HK{item.term} · {item.className}</li>)}</ul>
            : <div>Chưa có lớp chủ nhiệm trong phạm vi này.</div>}
        </div>
        <strong>Phân công giảng dạy</strong>
        <Table<TeachingAssignment> rowKey="id" size="small" scroll={{ x: "max-content" }}
          dataSource={profile.value.assignments.filter(item => profileTerm == null || item.semesterId === profileTerm)}
          columns={[
            { title: "Học kỳ", render: (_, item) => {
              const period = catalog.value?.semesters.find(value => value.id === item.semesterId);
              return period ? semesterLabel(period) : "Học kỳ " + item.term;
            } },
            { title: "Lớp", dataIndex: "className" }, { title: "Môn", dataIndex: "subjectName" },
            { title: "Trạng thái", render: (_, item) => item.active ? "Có hiệu lực" : "Đã dừng" },
          ]} />
      </Space>}
    </Modal>

    <Modal className="sms-form-dialog" title="Thêm phân công" open={open} onCancel={() => setOpen(false)}
      okText="Lưu" cancelText="Hủy" confirmLoading={saving} onOk={() => form.submit()}>
      {(catalog.error || teachers.error || subjects.error) && <Alert type="error" title={catalog.error || teachers.error || subjects.error} showIcon />}
      <Form<AssignmentForm> form={form} layout="vertical" size="large"
        onFinish={({ teacherUserId, classTermId, semesterSubjectId }) => void save(() => addAssignment({ teacherUserId, classTermId, semesterSubjectId }), true)}>
        <Form.Item name="teacherUserId" label="Giáo viên" rules={[{ required: true }]}><Select showSearch optionFilterProp="label"
          loading={teachers.loading} options={teachers.value?.map(t => ({ value: t.id, label: t.displayName + " · " + t.username }))} /></Form.Item>
        <Form.Item name="semesterId" label="Học kỳ" rules={[{ required: true }]}><Select loading={catalog.loading}
          options={catalog.value?.semesters.map(s => ({ value: s.id, label: semesterLabel(s) }))}
          onChange={() => form.setFieldsValue({ classTermId: undefined, semesterSubjectId: undefined })} /></Form.Item>
        <Form.Item name="classTermId" label="Lớp" rules={[{ required: true }]}><Select disabled={term == null}
          options={catalog.value?.classes.filter(c => c.semesterId === term).map(c => ({ value: c.id, label: c.name }))} /></Form.Item>
        <Form.Item name="semesterSubjectId" label="Môn học" rules={[{ required: true }]}><Select disabled={term == null}
          loading={subjects.loading} options={subjects.value?.map(s => ({ value: s.id, label: s.name + (s.qualitative ? " · Nhận xét" : "") }))} /></Form.Item>
      </Form>
    </Modal>
  </PageCard>;
}
