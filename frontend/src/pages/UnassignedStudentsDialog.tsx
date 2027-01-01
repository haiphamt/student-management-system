import { Alert, Button, Input, Modal, Select, Space, Table } from "antd";
import { useCallback, useState } from "react";
import dayjs from "dayjs";
import { useSession } from "../auth/context";
import { canOpen } from "../auth/access";
import { confirmRosterImport } from "../api/classes";
import { problem } from "../api/requests";
import { getSemesterClasses } from "../api/schoolYears";
import { getStudents } from "../api/students";
import { useRemote } from "../components/useRemote";
import { displayStudentCode, type Student } from "../types";

interface Props {
  semesterId: number;
  term: number;
  period: string;
  editable: boolean;
  maxClassSize: number;
  initialClassId?: number;
  onClose: () => void;
  onAssigned: (classId: number, count: number) => void;
}

const pageSize = 12;

export default function UnassignedStudentsDialog({
  semesterId, term, period, editable, maxClassSize, initialClassId, onClose, onAssigned,
}: Props) {
  const { actor } = useSession();
  const [classId, setClassId] = useState(initialClassId);
  const [keyword, setKeyword] = useState("");
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<number[]>([]);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string>();
  const [revision, setRevision] = useState(0);
  const loadClasses = useCallback(() => getSemesterClasses(semesterId), [semesterId]);
  const loadStudents = useCallback(() => getStudents({
    semesterId, keyword, status: "ACTIVE", unassigned: true, page: page - 1, size: pageSize,
  }), [semesterId, keyword, page]);
  const classes = useRemote(loadClasses, "Không tải được các lớp", revision);
  const students = useRemote(loadStudents, "Không tải được học sinh chưa xếp lớp", revision);
  const room = classes.value?.find(row => row.id === classId);
  const remaining = Math.max(0, maxClassSize - (room?.total ?? maxClassSize));
  const canSave = editable && room && selected.length > 0 && selected.length <= remaining && !saving;

  async function assign() {
    if (!canSave || !room) return;
    setSaving(true);
    setError(undefined);
    try {
      await confirmRosterImport(room.id, term, selected);
      onAssigned(room.id, selected.length);
    } catch (failure) {
      setError(problem(failure, "Không xếp được học sinh vào lớp."));
      setSelected([]);
      setPage(1);
      setRevision(value => value + 1);
    } finally {
      setSaving(false);
    }
  }

  return <Modal title="Học sinh chưa xếp lớp" open width={900} onCancel={onClose}
    mask={{ closable: !saving }} keyboard={!saving} closable={!saving}
    cancelText="Đóng" okText={selected.length ? `Xếp lớp cho ${selected.length} học sinh` : "Xếp lớp"}
    confirmLoading={saving} okButtonProps={{ disabled: !canSave }} onOk={() => void assign()}>
    <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      <div>{period} · Học kỳ {term}{students.value && <> · <strong>{students.value.totalItems}</strong> kết quả</>}</div>
      {editable && !keyword && students.value?.totalItems === 0 && <Alert type="info" showIcon
        title="Học sinh mới sẽ xuất hiện tại đây sau khi tiếp nhận."
        description={canOpen(actor,"/students/add") && <a href="/students/add">Tiếp nhận học sinh</a>} />}
      {!editable && <Alert type="info" showIcon title="Học kỳ đã đóng. Danh sách chỉ dùng để xem." />}
      {(error || classes.error || students.error) && <Alert showIcon type="error" title={error || classes.error || students.error} />}
      <Space wrap>
        {editable && <Select<number> aria-label="Lớp đích" placeholder="Chọn lớp đích" showSearch
          optionFilterProp="label" style={{ minWidth: 200 }} value={classId} loading={classes.loading}
          disabled={saving} onChange={setClassId} options={classes.value?.map(item => ({
            value: item.id,
            label: `${item.name} · ${item.total}/${maxClassSize}`,
            disabled: item.total >= maxClassSize,
          }))} />}
        <Input aria-label="Tìm học sinh chưa xếp lớp" placeholder="Tìm theo mã, tên hoặc email"
          allowClear maxLength={255} disabled={saving} value={keyword}
          onChange={event => { setKeyword(event.target.value); setPage(1); }} />
      </Space>
      {editable && <Space wrap>
        {room && <span>{room.name} còn {remaining} chỗ</span>}
        <strong>Đã chọn {selected.length}</strong>
        {!!selected.length && <Button size="small" disabled={saving} onClick={() => setSelected([])}>Bỏ chọn</Button>}
      </Space>}
      {editable && room && selected.length > remaining && <Alert showIcon type="warning"
        title="Số học sinh đã chọn vượt số chỗ còn trống." />}
      <Table<Student> rowKey="id" size="small" loading={students.loading} scroll={{ x: "max-content" }}
        dataSource={students.value?.content ?? []} locale={{ emptyText: keyword ? "Không tìm thấy học sinh phù hợp" : "Tất cả học sinh đang hoạt động, đã tiếp nhận đến cuối học kỳ này đều có phân lớp." }}
        pagination={{ current: page, pageSize, total: students.value?.totalItems ?? 0, showSizeChanger: false, onChange: setPage }}
        rowSelection={editable ? { preserveSelectedRowKeys: true, selectedRowKeys: selected,
          onChange: keys => setSelected(keys.map(Number)), getCheckboxProps: () => ({ disabled: saving }) } : undefined}
        columns={[
          { title: "MSHS", render: (_, student) => displayStudentCode(student) },
          { title: "Họ và tên", dataIndex: "name" },
          { title: "Ngày sinh", render: (_, student) => student.dob ? dayjs(student.dob).format("DD/MM/YYYY") : "–" },
          { title: "Email", dataIndex: "email" },
        ]} />
    </Space>
  </Modal>;
}
