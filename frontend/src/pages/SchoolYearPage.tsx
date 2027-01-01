import { Alert, Button, Checkbox, Collapse, Form, Input, Modal, Popconfirm, Select, Space, Table, Tabs, message } from "antd";
import { useLocation } from "react-router-dom";
import { useCallback, useState } from "react";
import { addClassToYear, createSchoolYear, getSchoolYear, getSchoolYears, removeClassFromYear, updateClassInYear, updateSchoolYear } from "../api/schoolYears";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import type { ClassInfo, SchoolYear } from "../types";
import SemesterSettings from "./school/SemesterSettings";

const baseYear = new Date().getFullYear();
const yearOptions = Array.from({ length: 11 }, (_, index) => {
  const year = baseYear - 6 + index;
  const value = `${year}-${year + 1}`;
  return { value, label: value };
});

type YearForm = Pick<SchoolYear,"year" | "current"> & Partial<Record<`semester${1|2}${"Start"|"End"}Date`,string>>;

export default function SchoolYearPage() {
  const { state } = useLocation();
  const { actor } = useSession();
  const writable = can(actor, "SCHOOL_WRITE");
  const [yearId, setYearId] = useState<number>();
  const [revision, setRevision] = useState(0);
  const [busy, setBusy] = useState(false);
  const [notice, holder] = message.useMessage();
  const years = useRemote(getSchoolYears, "Không tải được danh sách năm học", revision);
  const activeYear = yearId ?? years.value?.find((year) => year.current)?.id ?? years.value?.[0]?.id;
  const loadDetail = useCallback(() => getSchoolYear(activeYear!), [activeYear]);
  const detail = useRemote(activeYear == null ? null : loadDetail, "Không tải được chi tiết năm học", revision);
  const [yearDialog, setYearDialog] = useState<SchoolYear | null>();
  const [classDialog, setClassDialog] = useState<{ yearId: number; grade: number; row?: ClassInfo }>();
  const [yearForm] = Form.useForm<YearForm>();
  const [classForm] = Form.useForm<{ name: string }>();
  const refresh = () => setRevision((value) => value + 1);

  const showYear = (year: SchoolYear | null) => {
    yearForm.resetFields();
    yearForm.setFieldsValue({year:year?.year ?? "", current:year?.current ?? false});
    if (year) for (const term of detail.value?.semesters ?? []) {
      yearForm.setFieldValue(`semester${term.term as 1|2}StartDate`,term.startDate);
      yearForm.setFieldValue(`semester${term.term as 1|2}EndDate`,term.endDate);
    }
    setYearDialog(year);
  };
  const showClass = (grade: number, row?: ClassInfo) => {
    if (activeYear == null) return;
    classForm.setFieldsValue({ name: row?.name ?? "" });
    setClassDialog({ yearId: activeYear, grade, row });
  };
  const saveYear = async (values: YearForm) => {
    setBusy(true);
    try {
      const year = yearDialog ? await updateSchoolYear(yearDialog.id, values) : await createSchoolYear(values);
      setYearId(year.id);
      setYearDialog(undefined);
      refresh();
      notice.success("Đã lưu năm học");
    } catch (error) {
      notice.error(problem(error, "Không lưu được năm học"));
    } finally {
      setBusy(false);
    }
  };
  const saveClass = async ({ name }: { name: string }) => {
    if (!classDialog) return;
    setBusy(true);
    try {
      const { yearId, grade, row } = classDialog;
      if (row) await updateClassInYear(yearId, row.id, { name });
      else await addClassToYear(yearId, { name, grade });
      setClassDialog(undefined);
      refresh();
      notice.success("Đã lưu lớp");
    } catch (error) {
      const reason = problem(error, "Không lưu được lớp");
      if (reason.startsWith("Tên lớp")) classForm.setFields([{ name: "name", errors: [reason] }]);
      else notice.error(reason);
    } finally {
      setBusy(false);
    }
  };
  const deleteClass = async (id: number) => {
    if (activeYear == null) return;
    try {
      await removeClassFromYear(activeYear, id);
      refresh();
      notice.success("Đã xóa lớp");
    } catch (error) {
      notice.error(problem(error, "Không xóa được lớp"));
    }
  };

  return <PageCard title="Quản lý năm học">
    {holder}
    <Space wrap style={{ marginBottom: 16 }}>
      <Select aria-label="Năm học" placeholder="Chọn năm học" style={{ width: 250 }} loading={years.loading} value={activeYear} onChange={setYearId} options={years.value?.map((year) => ({ value: year.id, label: year.current ? `${year.year} (hiện tại)` : year.year }))} />
      {writable && <Button type="primary" onClick={() => showYear(null)}>Thêm năm học</Button>}
      {writable && detail.value && <Button onClick={() => showYear(detail.value!)}>Sửa năm học</Button>}
    </Space>
    {(years.error || detail.error) && <Alert type="error" showIcon title={years.error || detail.error} />}
    {detail.value && <Tabs defaultActiveKey={state?.tab === "semesters" ? "semesters" : undefined} items={[
      { key: "semesters", label: "Học kỳ và môn áp dụng", children: <SemesterSettings semesters={detail.value.semesters ?? []} writable={writable} refresh={refresh} /> },
      { key: "classes", label: "Danh sách lớp", children: <Collapse key={activeYear} defaultActiveKey={detail.value.grades.slice(0, 1).map((grade) => String(grade.id))} items={detail.value.grades.map((grade) => ({
        key: String(grade.id),
        label: `Khối ${grade.grade}`,
        children: <Space orientation="vertical" style={{ width: "100%" }}>
          {writable && <Button type="link" onClick={() => showClass(grade.grade)}>+ Thêm lớp</Button>}
          <Table<ClassInfo> bordered size="small" pagination={false} scroll={{ x: "max-content" }} rowKey="id" dataSource={grade.classes} columns={[
            { title: "STT", width: 70, render: (_, __, i) => i + 1 },
            { title: "Lớp", dataIndex: "name" },
            ...(writable ? [{ title: "Hành động", key: "action", width: 245, render: (_: unknown, row: ClassInfo) => <Space>
              <Button type="link" onClick={() => showClass(grade.grade, row)}>Chỉnh sửa thông tin</Button>
              <Popconfirm title="Xóa lớp này khỏi năm học?" onConfirm={() => deleteClass(row.id)}><Button type="link" danger>Xóa</Button></Popconfirm>
            </Space> }] : []),
          ]} />
        </Space>,
      }))} /> },
    ]} />}
    <Modal className="sms-form-dialog" title={yearDialog ? "Sửa năm học" : "Thêm năm học"} forceRender open={yearDialog !== undefined} onOk={() => yearForm.submit()} onCancel={() => setYearDialog(undefined)} confirmLoading={busy} okText="Lưu" cancelText="Hủy">
      <Form form={yearForm} layout="vertical" size="large" onFinish={saveYear}>
        <Form.Item label="Năm học" name="year" rules={[{ required: true, message: "Chọn năm học" }]}><Select options={yearOptions} /></Form.Item>
        {yearDialog && detail.value?.semesters.map(semester => <div key={semester.id}>
          <strong>Học kỳ {semester.term}{semester.status === "CLOSED" && " · Đã kết thúc"}</strong>
          <div style={{ display:"grid", gridTemplateColumns:"1fr 1fr", gap:12 }}>
            {(["Start","End"] as const).map(bound => <Form.Item key={bound} label={bound==="Start" ? "Bắt đầu" : "Kết thúc"}
              name={`semester${semester.term}${bound}Date`} rules={[{required:true,message:"Chọn ngày"}]}>
              <Input type="date" disabled={semester.status==="CLOSED"} />
            </Form.Item>)}
          </div>
        </div>)}
        <Form.Item name="current" valuePropName="checked"><Checkbox>Năm học hiện tại</Checkbox></Form.Item>
      </Form>
    </Modal>
    <Modal className="sms-form-dialog" title={classDialog?.row ? "Chỉnh sửa lớp" : "Thêm lớp"} forceRender open={Boolean(classDialog)} onOk={() => classForm.submit()} onCancel={() => setClassDialog(undefined)} confirmLoading={busy} okText="Lưu" cancelText="Hủy">
      <Form form={classForm} layout="vertical" size="large" onFinish={saveClass}>
        <Form.Item label="Tên lớp" name="name" rules={[{ required: true, whitespace: true, message: "Nhập tên lớp" }]}><Input maxLength={120} /></Form.Item>
      </Form>
    </Modal>
  </PageCard>;
}
