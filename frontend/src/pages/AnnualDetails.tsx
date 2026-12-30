import { Button, Input, Modal, Space, Table, type TableColumnsType } from "antd";
import { useState } from "react";
import type { DecisionPupil, YearPupil } from "../api/yearResults";
import ReportExport from "../components/ReportExport";
import SlipLink from "../components/SlipLink";
import { awardLabel, levelLabel, resultLabel } from "./resultLabels";

type Entry = YearPupil | DecisionPupil;
export type AnnualList = { title: string; pupils: Entry[]; confirmed: boolean };

function missing(names: string[]) {
  return names.length > 0 ? names.join(", ") : "—";
}

function cells(p: Entry) {
  if ("complete" in p) return [missing(p.missingFirst), missing(p.missingSecond), p.average];
  return [levelLabel[p.learning ?? ""] ?? "—", levelLabel[p.conduct ?? ""] ?? "—",
    awardLabel[p.award ?? ""] ?? "—", resultLabel[p.result ?? ""] ?? "—"];
}

export default function AnnualDetails({ list, yearId, subject, close }: {
  list: AnnualList; yearId: number; subject?: string; close: () => void;
}) {
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(1);
  const search = query.trim().toLocaleLowerCase("vi");
  const filtered = list.pupils.filter(p => [p.studentCode, p.name, p.className].join(" ").toLocaleLowerCase("vi").includes(search));
  const labels = list.confirmed ? ["Học tập", "Rèn luyện", "Danh hiệu", "Kết quả xét"]
    : ["Chưa đủ điểm HKI", "Chưa đủ điểm HKII", ...(subject ? ["TB năm"] : [])];
  const columns: TableColumnsType<Entry> = [
    { title: "MSHS", dataIndex: "studentCode", width: 110 },
    { title: "Họ và tên", dataIndex: "name", width: 185 },
    { title: "Lớp", dataIndex: "className", width: 75 },
    ...labels.map((title, i) => ({ title, render: (_: unknown, p: Entry) => {
      const value = cells(p)[i];
      return typeof value === "number" ? value.toLocaleString("vi-VN") : value ?? "—";
    } })),
    { title: "Tổng kết", width: 105, render: (_, p) => <SlipLink studentId={p.studentId} yearId={yearId} /> },
  ];
  return <Modal open title={list.title} width={1020} onCancel={close} footer={<Button onClick={close}>Đóng</Button>}>
    <Space wrap style={{ marginBottom: 12 }}>
      <Input value={query} placeholder="MSHS, họ tên hoặc lớp" aria-label="Tìm học sinh" allowClear
        onChange={e => { setQuery(e.target.value); setPage(1); }} />
      <ReportExport filename="Chi_tiet_nam_hoc" caption={list.title} disabled={!filtered.length}
        sheets={() => [{ name: "Học sinh", headers: ["MSHS", "Họ và tên", "Lớp", ...labels],
          widths: list.confirmed ? [15, 32, 12, 16, 16, 18, 32] : [15, 32, 12, 65, 65, 14],
          rows: filtered.map(p => [p.studentCode, p.name, p.className, ...cells(p).slice(0, labels.length)]) }]} />
    </Space>
    <Table<Entry> rowKey="studentId" columns={columns} size="small" scroll={{ x: 910, y: "45vh" }}
      dataSource={filtered} pagination={{ current: page, onChange: setPage, pageSize: 10,
        showSizeChanger: false, showTotal: count => `${count} học sinh` }}
      locale={{ emptyText: "Không có học sinh phù hợp" }} />
  </Modal>;
}
