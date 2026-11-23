import { Button, Card, Col, Input, InputNumber, Row, message } from "antd";
import { useEffect, useState } from "react";
import {
  getMaxAge,
  getMinAge,
  updateMaxAge,
  updateMinAge,
} from "../../api/config";
import { problem as extractError } from "../../api/requests";

function AgeCard({
  title,
  loadFn,
  saveFn,
}: {
  title: string;
  loadFn: () => Promise<number>;
  saveFn: (v: number) => Promise<number>;
}) {
  const [current, setCurrent] = useState<number | null>(null);
  const [value, setValue] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  useEffect(() => {
    loadFn().then(setCurrent).catch(() => undefined);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const save = async () => {
    if (value == null) return;
    setLoading(true);
    try {
      const updated = await saveFn(value);
      setCurrent(updated);
      setValue(null);
      messageApi.success("Đã lưu");
    } catch (err) {
      messageApi.error(extractError(err, "Lưu thất bại"));
    } finally {
      setLoading(false);
    }
  };

  return (
    <Card>
      {contextHolder}
      <div style={{ marginBottom: 6 }}>{title} hiện tại:</div>
      <Input disabled value={current != null ? String(current) : ""} style={{ marginBottom: 16 }} />
      <div style={{ marginBottom: 6 }}>Chỉnh sửa {title.toLowerCase()}:</div>
      <InputNumber
        style={{ width: "100%", marginBottom: 16 }}
        min={0}
        value={value ?? undefined}
        onChange={(v) => setValue(v as number)}
      />
      <Button type="primary" block loading={loading} onClick={save}>
        Lưu {title.toLowerCase()}
      </Button>
    </Card>
  );
}

export default function StudentRulesPage() {
  return (
    <div>
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Thay đổi quy định về học sinh
      </h2>
      <Row gutter={24} style={{ maxWidth: 820, margin: "0 auto" }}>
        <Col span={12}>
          <AgeCard title="Số tuổi tối thiểu" loadFn={getMinAge} saveFn={updateMinAge} />
        </Col>
        <Col span={12}>
          <AgeCard title="Số tuổi tối đa" loadFn={getMaxAge} saveFn={updateMaxAge} />
        </Col>
      </Row>
    </div>
  );
}
