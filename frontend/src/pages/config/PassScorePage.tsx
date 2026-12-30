import { Alert, Button, Card, Col, InputNumber, Row, message } from "antd";
import { useState } from "react";
import { getMinScorePass, getTermPass, updateMinScorePass, updateTermPass } from "../../api/config";
import { problem } from "../../api/requests";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import { useRemote } from "../../components/useRemote";
import RuleScope from "./RuleScope";

function PassScore({ term }: { term: boolean }) {
  const { actor } = useSession();
  const [value, setValue] = useState<number | null>();
  const [busy, setBusy] = useState(false);
  const [revision, refresh] = useState(0);
  const [notice, holder] = message.useMessage();
  const current = useRemote(term ? getTermPass : getMinScorePass, "Không tải được điểm mặc định.", revision);
  const label = term ? "Điểm đạt học kỳ" : "Điểm đạt môn";
  async function save() {
    if (value == null) return;
    setBusy(true);
    try {
      await (term ? updateTermPass : updateMinScorePass)(value);
      refresh(r => r + 1);
      setValue(undefined);
      notice.success("Đã lưu ngưỡng mặc định cho năm học mới");
    } catch (error) {
      notice.error(problem(error, "Không lưu được điểm đạt"));
    } finally {
      setBusy(false);
    }
  }
  return <>{holder}<Card title={label + " mặc định"} loading={current.loading}>
    {current.error ? <Alert type="error" title={current.error} /> : <>
      <p>{term ? "Trung bình học kỳ" : "Trung bình môn"} từ <strong>{current.value}</strong> trở lên là đạt.</p>
      {can(actor, "CONFIG_WRITE") && <>
        <InputNumber aria-label={label} style={{ width: "100%", marginBottom: 16 }} min={0} max={10} precision={2} step={0.1}
          disabled={busy} value={value === undefined ? current.value : value} onChange={setValue} />
        <Button block type="primary" disabled={value == null || value === current.value} loading={busy} onClick={save}>
          Lưu {label.toLowerCase()}
        </Button>
      </>}
    </>}
  </Card></>;
}

export default function PassScorePage() {
  return <div style={{ maxWidth: 820, margin: "0 auto" }}>
    <h2 style={{ textAlign: "center", marginBottom: 24 }}>Quy định về điểm đạt</h2>
    <RuleScope kind="scores" />
    <Row gutter={[16, 16]}>
      <Col xs={24} sm={12}><PassScore term={false} /></Col>
      <Col xs={24} sm={12}><PassScore term /></Col>
    </Row>
  </div>;
}
