import { Button, message } from "antd";
import { useState } from "react";
import type { Row } from "write-excel-file/browser";
import { downloadWorkbook } from "../api/requests";

export interface ReportSheet {
  name: string;
  headers: string[];
  rows: Row[];
  widths?: number[];
}

interface Props {
  filename: string;
  caption: string;
  sheets: () => ReportSheet[];
  disabled?: boolean;
}

export default function ReportExport({ filename, caption, sheets, disabled }: Props) {
  const [busy, setBusy] = useState(false);
  const [messages, holder] = message.useMessage();

  async function save() {
    setBusy(true);
    try {
      const { default: writeExcel } = await import("write-excel-file/browser");
      const workbook = writeExcel(sheets().map(({ name, headers, rows, widths }) => ({
        sheet: name,
        columns: headers.map((text, i) => ({ width: widths?.[i] ?? Math.max(text.length + 5, 16) })),
        stickyRowsCount: 2,
        data: [
          [{ value: caption, columnSpan: headers.length, fontWeight: "bold" as const, color: "#12385F" }],
          headers.map(value => ({ value, fontWeight: "bold" as const, color: "#FFFFFF", backgroundColor: "#155CA6" })),
          ...rows,
        ],
      })));
      downloadWorkbook(await workbook.toBlob(), filename + ".xlsx");
    } catch {
      messages.error("Không xuất được tệp Excel. Vui lòng thử lại.");
    } finally {
      setBusy(false);
    }
  }

  return <>{holder}<Button onClick={save} disabled={disabled} loading={busy}>Xuất Excel</Button></>;
}
