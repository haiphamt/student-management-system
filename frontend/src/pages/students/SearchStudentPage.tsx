import { Alert, Button, Card, Input, Modal, Select, Space, Table } from "antd";
import type { ColumnsType } from "antd/es/table";
import { useCallback, useState } from "react";
import { getSchoolYears } from "../../api/schoolYears";
import { searchStudentResults, type StudentResult } from "../../api/students";
import { useRemote } from "../../components/useRemote";
import { displayStudentCode } from "../../types";
import PersonalPage from "../PersonalPage";

export default function SearchStudentPage() {
  const [selected, setSelected] = useState<StudentResult>();
  const closeHistory = () => setSelected(undefined);
  const [year, setYear] = useState<number>();
  const [keyword, setKeyword] = useState("");
  const [revision, setRevision] = useState(0);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(5);
  const years = useRemote(getSchoolYears, "Không tải được danh sách năm học");
  const activeYear = year ?? years.value?.find((item) => item.current)?.id ?? years.value?.[0]?.id;
  const load = useCallback(
    () => searchStudentResults({ schoolYearId: activeYear!, page: page - 1, size, keyword }),
    [activeYear, page, size, keyword],
  );
  const students = useRemote(activeYear == null ? null : load, "Không tải được danh sách học sinh", revision);

  const columns: ColumnsType<StudentResult> = [
    { title: "STT", key: "index", width: 60, render: (_, __, i) => (page - 1) * size + i + 1 },
    { title: "MSHS", key: "studentCode", width: 110, render: (_, student) => displayStudentCode(student) },
    { title: "Họ và tên", dataIndex: "name", render: (_, row) => <Button type="link" style={{padding:0}} onClick={() => setSelected(row)}>{row.name}</Button> },
    { title: "Lớp", dataIndex: "className", render: (value: string | null) => value ?? "–" },
    { title: "TB học kỳ I", dataIndex: "semester1", align: "right", render: (value: number | null) => value ?? "–" },
    { title: "TB học kỳ II", dataIndex: "semester2", align: "right", render: (value: number | null) => value ?? "–" },
  ];

  return (
    <div>
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24, textTransform: "uppercase" }}>
        Tra cứu học sinh
      </h2>
      <Modal title={selected ? `Quá trình học tập · ${selected.name} (${displayStudentCode(selected)})` : "Quá trình học tập"}
        open={!!selected} width={1080} onCancel={closeHistory} footer={<Button onClick={closeHistory}>Đóng</Button>}>
        {selected && <PersonalPage studentId={selected.id} key={selected.id}
          initialYear={years.value?.find(y => y.id === activeYear)?.year} />}
      </Modal>
      <Card>
        <p>Chọn họ tên để xem lớp, giáo viên và điểm từng môn qua các năm học.</p>
        <Space wrap style={{ marginBottom: 16 }}>
          <Select
            aria-label="Năm học"
            value={activeYear}
            placeholder="Chọn năm học"
            loading={years.loading}
            style={{ width: 180 }}
            options={years.value?.map((item) => ({ value: item.id, label: item.year }))}
            onChange={(value) => { setYear(value); setPage(1); }}
          />
          <Input.Search
            allowClear
            aria-label="Mã học sinh, họ tên, email hoặc lớp"
            placeholder="MSHS, họ tên, email hoặc lớp"
            enterButton="Tìm"
            onSearch={(value) => {
              setPage(1);
              setKeyword(value.trim());
              setRevision((current) => current + 1);
            }}
          />
        </Space>
        {(years.error || students.error) && <Alert showIcon type="error" title={years.error || students.error} />}
        <Table
          rowKey="id"
          columns={columns}
          dataSource={students.value?.content}
          loading={students.loading}
          scroll={{ x: "max-content" }}
          size="small"
          pagination={{
            current: page,
            pageSize: size,
            total: students.value?.totalItems ?? 0,
            showSizeChanger: true,
            pageSizeOptions: ["5", "10", "20", "50"],
            onChange: (nextPage, nextSize) => { setPage(nextPage); setSize(nextSize); },
          }}
        />
      </Card>
    </div>
  );
}
