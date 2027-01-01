import { Alert, Button, Descriptions, Popconfirm, Input, Modal, Select, Space, Table, Tag, message } from "antd";
import { useCallback, useState } from "react";
import { addAssignment, getTeacherProfile, listAssignments, listTeachers, updateAssignment, type TeachingAssignment } from "../api/administration";
import { getSemesterSubjects } from "../api/schoolYears";
import { getWorkflow, semesterLabel } from "../api/workflow";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";


export default function TeachingPage() {
  const { actor } = useSession();
  const write = can(actor, "TEACHING_WRITE");
  const staff = actor?.role !== "TEACHER" && actor?.role !== "STUDENT";
  const [semester, setSemester] = useState<number>();
  const [room, setRoom] = useState<number>();
  const [saving, setSaving] = useState(false);
  const [revision, setRevision] = useState(0);
  const [profileId, setProfileId] = useState<number>();
  const [profileTerm, setProfileTerm] = useState<number>();
  const [search, setSearch] = useState("");
  const [messages, holder] = message.useMessage();
  const assignments = useRemote(listAssignments, "Không tải được phân công", revision);
  const teachers = useRemote(write ? listTeachers : null, "Không tải được danh sách giáo viên");
  const catalog = useRemote(write || profileId != null ? getWorkflow : null, "Không tải được danh mục học kỳ, lớp và môn");
  const activeTerm = catalog.value?.semesters.find(item => item.id === semester)
    ?? catalog.value?.semesters.find(item => item.status === "OPEN") ?? catalog.value?.semesters[0];
  const term = activeTerm?.id;
  const rooms = catalog.value?.classes.filter(c => c.semesterId === term) ?? [];
  const roomId = rooms.find(c => c.id === room)?.id ?? rooms[0]?.id;
  const locked = activeTerm?.status === "CLOSED" || saving || assignments.loading;
  const loadSubjects = useCallback(() => getSemesterSubjects(term!), [term]);
  const subjects = useRemote(write && term != null ? loadSubjects : null, "Không tải được môn áp dụng");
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

  async function save(action: () => Promise<unknown>) {
    setSaving(true);
    try {
      await action();
      setRevision(old => old + 1);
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
      {write && <>
        <Select aria-label="Học kỳ" placeholder="Học kỳ" style={{ width: 220 }} value={term}
          options={catalog.value?.semesters.map(s => ({ value: s.id, label: semesterLabel(s) }))}
          onChange={id => { setSemester(id); setRoom(undefined); setSearch(""); }} />
        <Select aria-label="Lớp" placeholder="Chọn lớp" style={{ width: 150 }} value={roomId} onChange={setRoom}
          options={rooms.map(c => ({ value: c.id, label: c.name }))} />
      </>}
      <Input aria-label="Tìm theo giáo viên, lớp hoặc môn" placeholder="Tìm giáo viên, lớp hoặc môn" allowClear
        value={search} onChange={event => setSearch(event.target.value)} />
      {write && <Select<number> aria-label="Mở hồ sơ giáo viên" placeholder="Mở hồ sơ giáo viên" style={{ minWidth: 230 }}
        showSearch optionFilterProp="label" value={undefined} loading={teachers.loading}
        options={teachers.value?.map(t => ({ value: t.id, label: t.displayName + " · " + t.username }))}
        onChange={showProfile} />}
    </Space>
    {(catalog.error || subjects.error) && <Alert type="error" title={catalog.error || subjects.error} showIcon />}
    {write ? <Table rowKey="id" size="small" pagination={false} loading={subjects.loading || assignments.loading}
      locale={{ emptyText: roomId ? "Không có môn phù hợp" : "Học kỳ này chưa có lớp" }}
      dataSource={roomId ? subjects.value?.filter(subject => !q || subject.name.toLocaleLowerCase("vi").includes(q)
        || rows.some(a => a.classTermId === roomId && a.semesterSubjectId === subject.id)) : []}
      columns={[
        { title: "Môn học", dataIndex: "name" },
        { title: "Giáo viên phụ trách", render: (_, subject) => {
          const history = assignments.value?.filter(a => a.classTermId === roomId && a.semesterSubjectId === subject.id) ?? [];
          const current = history.filter(a => a.active);
          if (current.length) return <Space wrap>
            {current.length > 1 && <Tag color="red">Trùng phân công</Tag>}
            {current.map(a => <Space key={a.id}>
              <Button type="link" onClick={() => showProfile(a.teacherUserId)}>{a.teacherName}</Button>
              {!locked && <Popconfirm title={"Dừng phân công " + a.teacherName + "?"} okText="Dừng" cancelText="Hủy"
                onConfirm={() => save(() => updateAssignment(a.id, false))}><Button size="small">Dừng</Button></Popconfirm>}
            </Space>)}
          </Space>;
          return <Select<number> showSearch optionFilterProp="label" value={undefined} placeholder="Chọn giáo viên"
            aria-label={"Giáo viên môn " + subject.name} disabled={locked || !assignments.value} style={{ width: "100%", maxWidth: 420 }}
            options={teachers.value?.map(t => ({ value: t.id, label: t.displayName + " · " + t.username }))}
            onChange={teacherUserId => {
              const old = history.find(a => a.teacherUserId === teacherUserId);
              void save(() => old ? updateAssignment(old.id, true)
                : addAssignment({ teacherUserId, classTermId: roomId!, semesterSubjectId: subject.id }));
            }} />;
        } },
      ]} /> : <Table<TeachingAssignment> rowKey="id" size="small" loading={assignments.loading} dataSource={rows} scroll={{ x: "max-content" }} columns={[
      { title: "Giáo viên", dataIndex: "teacherName", render: (name: string, row) => staff
        ? <Button type="link" onClick={() => showProfile(row.teacherUserId)}>{name}</Button> : name },
      { title: "Lớp", dataIndex: "className" },
      { title: "Môn", dataIndex: "subjectName" },
      { title: "Học kỳ", dataIndex: "term" },
      { title: "Trạng thái", render: (_, row) => <Tag color={row.active ? "green" : "default"}>{row.active ? "Có hiệu lực" : "Đã dừng"}</Tag> },
    ]} />}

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


  </PageCard>;
}
