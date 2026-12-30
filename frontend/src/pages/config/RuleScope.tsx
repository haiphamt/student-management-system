import { Alert } from "antd";
import { Link } from "react-router-dom";
import { getOpenRules } from "../../api/config";
import { canOpen } from "../../auth/access";
import { useSession } from "../../auth/context";
import { useRemote } from "../../components/useRemote";

export default function RuleScope({ kind }: { kind: "age" | "size" | "scores" }) {
  const { actor } = useSession();
  const rules = useRemote(getOpenRules, "Không tải được quy định học kỳ đang mở.");
  return <Alert showIcon type="info" style={{ maxWidth: 820, margin: "0 auto 16px" }}
    title="Giá trị mặc định chỉ áp dụng khi tạo năm học mới"
    description={<>
      <div>Các học kỳ đã tạo giữ nguyên quy định riêng. Để thay đổi, vào{" "}
        {canOpen(actor, "/school-years") ? <Link to="/school-years" state={{ tab: "semesters" }}>Năm học</Link> : "Năm học"}
        {" "}→ Học kỳ và môn áp dụng → Sửa học kỳ bằng tài khoản có quyền chỉnh sửa.</div>
      {rules.error || (rules.value?.length === 0 && "Chưa có học kỳ đang mở.")}
      {rules.value?.map(s => <div key={s.year + s.term}>
        <strong>HK{s.term} · {s.year} đang áp dụng </strong>
        {kind === "age" ? s.minAge + "–" + s.maxAge + " tuổi tại ngày tiếp nhận"
          : kind === "size" ? "tối đa " + s.maxClassSize + " học sinh/lớp"
          : "đạt môn từ " + s.subjectPassScore + " · đạt học kỳ từ " + s.termPassScore}
      </div>)}
    </>} />;
}
