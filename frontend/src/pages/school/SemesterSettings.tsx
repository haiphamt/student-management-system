import { Alert, Button, Col, DatePicker, Descriptions, Form, Input, InputNumber, Modal, Popconfirm, Row, Select, Space, Table, Tabs, message } from "antd";
import dayjs, { type Dayjs } from "dayjs";
import { useCallback, useState } from "react";
import AssessmentPlanDialog from "./AssessmentPlanDialog";
import RulePreview from "./RulePreview";
import { getSubjects } from "../../api/config";
import { addSemesterSubject, getSemesterSubjects, removeSemesterSubject, saveSemester, type SemesterSubject } from "../../api/schoolYears";
import { problem } from "../../api/requests";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import { useRemote } from "../../components/useRemote";
import type { Semester } from "../../types";

const statusLabel = { PLANNED: "Dự kiến", OPEN: "Đang mở", CLOSED: "Đã đóng" };
type Settings = Omit<Semester, "id" | "schoolYearId" | "term" | "startDate" | "endDate" | "subjectFormula" | "gradeEntryDeadline">
  & { startDate: Dayjs; endDate: Dayjs; gradeEntryDeadline?: Dayjs | null };
type SubjectInput = { subjectId: string; weight?: number };

export default function SemesterSettings({ semesters, writable, refresh }: { semesters: Semester[]; writable: boolean; refresh: () => void }) {
  return <Tabs items={semesters.map((semester) => ({ key: String(semester.id), label: `Học kỳ ${semester.term}`, children: <SemesterPanel semester={semester} writable={writable && semester.status !== "CLOSED"} refresh={refresh} /> }))} />;
}

function SemesterPanel({ semester, writable, refresh }: { semester: Semester; writable: boolean; refresh: () => void }) {
  const { actor } = useSession();
  const [revision, setRevision] = useState(0);
  const load = useCallback(() => getSemesterSubjects(semester.id), [semester.id]);
  const records = useRemote(load, "Không tải được môn áp dụng trong học kỳ", revision);
  const catalog = useRemote(writable && can(actor, "CONFIG_VIEW") ? getSubjects : null, "Không tải được danh mục môn");
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [subjectOpen, setSubjectOpen] = useState(false);
  const [plannedSubject, setPlannedSubject] = useState<SemesterSubject>();
  const [busy, setBusy] = useState(false);
  const [settings] = Form.useForm<Settings>();
  const [subject] = Form.useForm<SubjectInput>();
  const [notice, holder] = message.useMessage();

  const save = async (value: Settings) => {
    setBusy(true);
    try {
      const { startDate, endDate, gradeEntryDeadline, ...settings } = value;
      await saveSemester(semester.id, {
        ...settings, startDate: startDate.format("YYYY-MM-DD"), endDate: endDate.format("YYYY-MM-DD"),
        gradeEntryDeadline: gradeEntryDeadline?.format("YYYY-MM-DDTHH:mm:ss") ?? null,
        clearGradeEntryDeadline: gradeEntryDeadline == null,
      });
      setSettingsOpen(false);
      notice.success("Đã lưu học kỳ");
      refresh();
    } catch (error) {
      const reason = problem(error, "Không lưu được học kỳ");
      if (reason.includes("vượt giới hạn")) settings.setFields([{ name: "maxClassSize", errors: [reason] }]);
      else notice.error(reason);
    } finally {
      setBusy(false);
    }
  };
  const add = async (value: SubjectInput) => {
    setBusy(true);
    try {
      await addSemesterSubject(semester.id, { subjectId: value.subjectId, weight: value.weight ?? undefined });
      setSubjectOpen(false);
      setRevision((current) => current + 1);
      notice.success("Đã thêm môn áp dụng");
    } catch (error) {
      subject.setFields([{ name: "subjectId", errors: [problem(error, "Không thêm được môn")] }]);
    } finally {
      setBusy(false);
    }
  };
  const remove = async (id: number) => {
    try {
      await removeSemesterSubject(semester.id, id);
      setRevision((current) => current + 1);
      notice.success("Đã bỏ môn áp dụng");
    } catch (error) {
      notice.error(problem(error, "Không bỏ được môn"));
    }
  };

  return <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
    {holder}
    <Descriptions bordered size="small" column={{ xs: 1, md: 2 }} items={[
      { key: "status", label: "Trạng thái", children: statusLabel[semester.status] },
      { key: "date", label: "Thời gian", children: `${dayjs(semester.startDate).format("DD/MM/YYYY")} – ${dayjs(semester.endDate).format("DD/MM/YYYY")}` },
      { key: "age", label: "Tuổi tiếp nhận", children: `${semester.minAge}–${semester.maxAge}` },
      { key: "size", label: "Sĩ số tối đa", children: semester.maxClassSize },
      { key: "subject", label: "Điểm đạt môn", children: semester.subjectPassScore },
      { key: "term", label: "Điểm đạt học kỳ", children: semester.termPassScore },
      { key: "scale", label: "Số chữ số thập phân", children: semester.scoreScale },
      { key: "formula", label: "Cách tính điểm môn", children: "Áp hệ số cho từng điểm" },
      { key: "deadline", label: "Hạn nhập điểm (giờ Việt Nam)", children: semester.gradeEntryDeadline
          ? dayjs(semester.gradeEntryDeadline).format("DD/MM/YYYY HH:mm") : "Chốt từng cột" },
    ]} />
    {writable && <Button onClick={() => {
      settings.setFieldsValue({ ...semester, startDate: dayjs(semester.startDate), endDate: dayjs(semester.endDate),
        gradeEntryDeadline: semester.gradeEntryDeadline ? dayjs(semester.gradeEntryDeadline) : null });
      setSettingsOpen(true);
    }}>Sửa học kỳ</Button>}
    <h3 style={{ marginBottom: 0 }}>Môn học áp dụng</h3>
    {writable && <Button type="primary" onClick={() => { subject.resetFields(); setSubjectOpen(true); }}>Thêm môn áp dụng</Button>}
    {records.error && <Alert type="error" showIcon title={records.error} />}
    <Table<SemesterSubject> rowKey="id" size="small" bordered loading={records.loading} dataSource={records.value} pagination={false} scroll={{ x: "max-content" }} columns={[
      { title: "Mã môn", dataIndex: "subjectId" },
      { title: "Môn học", dataIndex: "name" },
      { title: "Hình thức đánh giá", render: (_, row) => row.qualitative ? "Nhận xét" : "Điểm số" },
      { title: "Hệ số môn", render: (_, row) => row.qualitative ? "—" : row.weight },
      ...(writable ? [{ title: "Hành động", key: "actions", render: (_: unknown, row: SemesterSubject) => <Space>{!row.qualitative && <Button type="link" onClick={() => setPlannedSubject(row)}>Kế hoạch cột điểm</Button>}<Popconfirm title="Bỏ môn khỏi học kỳ?" onConfirm={() => remove(row.id)}><Button type="link" danger>Bỏ áp dụng</Button></Popconfirm></Space> }] : []),
    ]} />
    {plannedSubject && <AssessmentPlanDialog subject={plannedSubject} onClose={() => setPlannedSubject(undefined)}
      onSaved={() => { setPlannedSubject(undefined); notice.success("Đã lưu kế hoạch cột điểm"); }} />}
    <Modal className="sms-form-dialog" title={`Sửa học kỳ ${semester.term}`} forceRender open={settingsOpen} okText="Lưu" cancelText="Hủy" confirmLoading={busy} onOk={() => settings.submit()} onCancel={() => setSettingsOpen(false)}>
      <Form form={settings} layout="vertical" size="large" onFinish={save}>
        <Row gutter={12}>
          <Col span={12}><Form.Item label="Ngày bắt đầu" name="startDate" rules={[{ required: true }]}><DatePicker format="DD/MM/YYYY" style={{ width: "100%" }} /></Form.Item></Col>
          <Col span={12}><Form.Item label="Ngày kết thúc" name="endDate" rules={[{ required: true }]}><DatePicker format="DD/MM/YYYY" style={{ width: "100%" }} /></Form.Item></Col>
        </Row>
        <Form.Item label="Trạng thái" name="status" rules={[{ required: true }]}><Select options={Object.entries(statusLabel).filter(([value]) => semester.status !== "OPEN" || value !== "PLANNED").map(([value, label]) => ({ value, label }))} /></Form.Item>
        <Form.Item noStyle shouldUpdate={(old, next) => old.status !== next.status}>{({ getFieldValue }) => getFieldValue("status") === "CLOSED" && <Alert type="warning" title="Sau khi đóng, học kỳ không thể sửa quy định hoặc lịch học." style={{ marginBottom: 16 }} />}</Form.Item>
        <Row gutter={12}>
          <Col span={12}><Form.Item label="Tuổi tối thiểu" name="minAge" rules={[{ required: true }]}><InputNumber min={0} max={120} precision={0} /></Form.Item></Col>
          <Col span={12}><Form.Item label="Tuổi tối đa" name="maxAge" dependencies={["minAge"]} rules={[{ required: true },
            ({ getFieldValue }) => ({ validator: async (_, value) => {
              if (value != null && value < getFieldValue("minAge")) throw new Error("Tuổi tối đa phải từ tuổi tối thiểu trở lên.");
            } }),
          ]}><InputNumber min={0} max={120} precision={0} /></Form.Item></Col>
          <Col span={12}><Form.Item label="Sĩ số tối đa" name="maxClassSize" rules={[{ required: true }]}><InputNumber min={1} precision={0} /></Form.Item></Col>
          <Col span={12}><Form.Item label="Số chữ số thập phân" name="scoreScale" rules={[{ required: true }]}><InputNumber min={0} max={2} precision={0} /></Form.Item></Col>
          <Col span={12}><Form.Item label="Điểm đạt môn" name="subjectPassScore" rules={[{ required: true }]}><InputNumber min={0} max={10} step={0.1} precision={2} /></Form.Item></Col>
          <Col span={12}><Form.Item label="Điểm đạt học kỳ" name="termPassScore" rules={[{ required: true }]}><InputNumber min={0} max={10} step={0.1} precision={2} /></Form.Item></Col>
        </Row>
        <Form.Item label="Hạn nhập điểm (giờ Việt Nam)" name="gradeEntryDeadline"
          extra="Đến hạn, các cột tự chốt. Sau đó giáo viên gửi đề nghị để điều chỉnh điểm.">
          <DatePicker format="DD/MM/YYYY HH:mm" showTime={{ format: "HH:mm" }} style={{ width: "100%" }} />
        </Form.Item>
        {settingsOpen && can(actor, "REPORT_VIEW") && <Form.Item noStyle shouldUpdate>
          {() => {
            const { minAge, maxAge, maxClassSize, scoreScale, subjectPassScore, termPassScore } = settings.getFieldsValue();
            const rules = { minAge, maxAge, maxClassSize, scoreScale, subjectPassScore, termPassScore };
            return <RulePreview key={JSON.stringify(rules)} semester={semester} rules={rules} />;
          }}
        </Form.Item>}
      </Form>
    </Modal>
    <Modal className="sms-form-dialog" title="Thêm môn áp dụng" forceRender open={subjectOpen} okText="Thêm" cancelText="Hủy" confirmLoading={busy} onOk={() => subject.submit()} onCancel={() => setSubjectOpen(false)}>
      <Form form={subject} layout="vertical" size="large" onFinish={add}>
        {catalog.error && <Alert showIcon type="warning" title={catalog.error} />}
        <Form.Item label={catalog.value ? "Môn học" : "Mã môn"} name="subjectId" rules={[{ required: true }]}>
          {catalog.value ? <Select options={catalog.value.filter((s) => !records.value?.some((row) => row.subjectId === s.id)).map((s) => ({ value: s.id, label: s.subject }))} /> : <Input />}
        </Form.Item>
        <Form.Item label="Hệ số môn" name="weight" extra="Để trống để dùng hệ số mặc định trong danh mục."><InputNumber min={0.01} max={100} step={0.01} /></Form.Item>
      </Form>
    </Modal>
  </Space>;
}
