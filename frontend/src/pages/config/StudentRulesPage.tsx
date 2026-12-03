import { Button, Card, Col, Input, InputNumber, Row, message } from "antd";
import { useEffect, useId, useState } from "react";
import {
  getMaxAge,
  getMinAge,
  updateMaxAge,
  updateMinAge,
} from "../../api/config";
import { problem as extractError } from "../../api/requests";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";

function AgeCard({
  title,
  loadFn,
  saveFn,
}: {
  title: string;
  loadFn: () => Promise<number>;
  saveFn?: (v: number) => Promise<number>;
}) {
  const fieldId = useId();
  const [current, setCurrent] = useState<number | null>(null);
  const [value, setValue] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  useEffect(() => {
    loadFn().then(setCurrent).catch(() => undefined);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const save = async () => {
    if (!saveFn || value == null) return;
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
      <label htmlFor={fieldId}>{title} hiện tại</label>
      <Input id={fieldId} disabled value={current != null ? String(current) : ""} />
      {saveFn && (
        <div style={{ marginTop: 16 }}>
          <label htmlFor={`${fieldId}-new`}>Chỉnh sửa {title.toLowerCase()}</label>
          <InputNumber
            id={`${fieldId}-new`}
            style={{ width: "100%", marginBottom: 16 }}
            min={0}
            value={value}
            onChange={setValue}
          />
          <Button type="primary" block loading={loading} onClick={save}>
            Lưu {title.toLowerCase()}
          </Button>
        </div>
      )}
    </Card>
  );
}

export default function StudentRulesPage() {
  const { actor } = useSession();
  const writable = can(actor, "CONFIG_WRITE");
  return (
    <div>
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Quy định về học sinh
      </h2>
      <Row gutter={[24, 12]} style={{ maxWidth: 820, margin: "0 auto" }}>
        <Col xs={24} sm={12}>
          <AgeCard title="Số tuổi tối thiểu" loadFn={getMinAge} saveFn={writable ? updateMinAge : undefined} />
        </Col>
        <Col xs={24} sm={12}>
          <AgeCard title="Số tuổi tối đa" loadFn={getMaxAge} saveFn={writable ? updateMaxAge : undefined} />
        </Col>
      </Row>
    </div>
  );
}
