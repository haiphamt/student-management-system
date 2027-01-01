import { Alert, Button, Descriptions, Empty, Select, Space, Spin, Table, Tag } from "antd";
import { Link } from "react-router-dom";
import dayjs from "dayjs";
import { useCallback, useState } from "react";
import { getPersonalGrades, getStudentHistory, type PersonalGrade, type PersonalSubject } from "../api/workflow";
import { awards, levels, results } from "./school/annualDecisionLabels";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import { displayStudentCode, GENDER_LABEL, STATUS_LABEL } from "../types";

const outcomeLabels = { PASS: "Đạt", FAIL: "Chưa đạt", EXEMPT: "Miễn" };

const assessmentLabels = new Map([
  ["Thường xuyên", "TX"], ["Giữa kỳ", "GK"], ["Cuối kỳ", "CK"],
]);

const subjectLabels = new Map([
  ["Địa", "Địa lý"], ["Hóa", "Hóa học"], ["Lý", "Vật lý"],
  ["Sinh", "Sinh học"], ["Sử", "Lịch sử"], ["Văn", "Ngữ văn"],
]);

const titles = { profile: "Hồ sơ của tôi", class: "Lớp học của tôi", grades: "Kết quả học tập",
  attendance: "Chuyên cần và rèn luyện", year: "Kết quả xét cuối năm", history: "Quá trình học tập" };

function scoreFormula(grades: PersonalGrade[], selected: number[]) {
  const groups = new Map<string,PersonalGrade[]>();
  for (const g of grades) {
    if (g.bestCount && !selected.includes(g.sheetId)) continue;
    const key = g.groupAverage ? "group:"+g.scoreType : String(g.sheetId);
    groups.set(key,[...(groups.get(key) ?? []),g]);
  }
  let divisor=0;
  const terms=[...groups.values()].map(group=>{
    const scores = group.map(g=>g.score?.toLocaleString("vi-VN"));
    const weight=group[0].weight;
    divisor+=weight;
    const value = scores.length>1 ? "TB(" + scores.join("; ") + ")" : scores[0];
    return weight===1 ? value : value+" × "+weight.toLocaleString("vi-VN");
  });
  return "(" + terms.join(" + ") + ") / " + divisor.toLocaleString("vi-VN");
}

export default function PersonalPage({ studentId, initialYear, view="history" }: { studentId?: number; initialYear?: string; view?: keyof typeof titles }) {
  const load = useCallback(() => studentId == null ? getPersonalGrades() : getStudentHistory(studentId), [studentId]);
  const profile = useRemote(load, "Không tải được quá trình học tập");
  const [showDetails, setShowDetails] = useState(studentId == null);
  const [room, setRoom] = useState<number>();
  const { student, grades, classes } = profile.value ?? {};
  const choices = view==="year" ? classes?.filter((c,i,all)=>all.findIndex(other=>other.yearId===c.yearId)===i) : classes;
  const placement = choices?.find(item => item.classTermId === room) ?? classes?.find(item => item.year === initialYear) ?? classes?.[0];
  const decision = placement?.decision;
  const history = view==="history";
  const attempts = (grades ?? []).filter(g => g.classTermId === placement?.classTermId);
  const legend = [...assessmentLabels].filter(([name]) => attempts.some(g => g.scoreType === name))
    .map(([name, code]) => `${code} là ${name.toLocaleLowerCase("vi")}`);
  const content = <>
    {profile.loading && <Spin />}
    {profile.error && <Alert title={profile.error} type="error" showIcon />}
    {student && <>
      <div className="sms-study-tools">
        <Space wrap>
          <strong>{view==="year"?"Năm học":"Năm học và lớp"}</strong>
          <Select aria-label="Chọn học kỳ và lớp" value={placement?.classTermId} onChange={setRoom}
            placeholder="Chưa có lớp" options={choices?.map(c => ({
              value: c.classTermId, label: view==="year" ? c.year : `${c.year} · Học kỳ ${c.term} · ${c.className}`
            }))} />
        </Space>
        {studentId != null && <Button type="link" aria-expanded={showDetails}
          onClick={() => setShowDetails(value => !value)}>{showDetails ? "Thu gọn hồ sơ" : "Xem hồ sơ cá nhân"}</Button>}
        {view==="grades" && placement && <Link to={`/me/results?year=${placement.yearId}&semester=${placement.semesterId}`}>Xem phiếu kết quả học tập</Link>}
      </div>
      {view!=="year" && <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }} items={[
        ...(showDetails && view==="profile" ? [
          { key: "id", label: "Mã học sinh", children: displayStudentCode(student) },
          { key: "name", label: "Họ và tên", children: student.name },
        ] : []),
        { key: "class", label: "Lớp", children: placement?.className ?? "Chưa xếp lớp" },
        { key: "homeroom", label: "Giáo viên chủ nhiệm", children: placement?.homeroomTeacher ?? "—" },
        { key: "size", label: "Sĩ số lớp", children: placement?.size ?? "—" },
        { key: "semester", label: "Học kỳ", children: placement ? `HK${placement.term} · ${placement.year}` : "—" },
        ...(history || view==="attendance" ? [
        { key: "attendance", label: "Số buổi nghỉ", children: placement?.attendance?.recorded
          ? `${placement.attendance.excused} có phép · ${placement.attendance.unexcused} không phép` : "Chưa có điểm danh" },
        { key: "conduct", label: "Rèn luyện", children: placement?.conduct
          ? [levels[placement.conduct.level],placement.conduct.comment].filter(Boolean).join(" · ") : "Chưa có kết quả" },
        ] : []),
        ...(showDetails && (history || view==="profile") ? [
          { key: "dob", label: "Ngày sinh", children: dayjs(student.dob).format("DD/MM/YYYY") },
          { key: "gender", label: "Giới tính", children: GENDER_LABEL[student.gender] },
          { key: "email", label: "Email", children: student.email },
          { key: "status", label: "Trạng thái", children: STATUS_LABEL[student.status] },
          { key: "address", label: "Địa chỉ", children: student.address },
        ] : []),
      ]} />}
      {placement && view==="profile" && <Space wrap style={{marginTop:16}}>
        <Link to="/me/class">Lớp học của tôi</Link><Link to="/me/grades">Kết quả học tập</Link>
      </Space>}
      {placement && view==="class" && <Table<PersonalSubject> style={{marginTop:16}} size="small" rowKey="id"
        pagination={false} dataSource={placement.subjects} columns={[
          {title:"Môn học",render:(_,s)=>subjectLabels.get(s.name) ?? s.name},
          {title:"Giáo viên bộ môn",render:(_,s)=>s.teachers.join(", ") || "Chưa phân công"},
          {title:"Đánh giá",render:(_,s)=>s.qualitative?"Nhận xét":"Điểm số"}
        ]}/>}
      {placement && view==="attendance" && <>
        <h3>Chi tiết ngày nghỉ</h3>
        <Table size="small" rowKey="dayOfAbsence" dataSource={placement.absences} pagination={{hideOnSinglePage:true}}
          locale={{emptyText:placement.attendance?.recorded?"Không có buổi nghỉ":"Chưa có dữ liệu điểm danh"}}
          columns={[{title:"Ngày nghỉ",render:(_,a)=>dayjs(a.dayOfAbsence).format("DD/MM/YYYY")},
            {title:"Trạng thái",render:(_,a)=>a.status==="EXCUSED"?"Có phép":"Không phép"}]}/>
      </>}
      {placement && view==="year" && (decision ? <>
        <Descriptions bordered size="small" column={{xs:1,sm:2}} items={[
          {key:"learning",label:"Học tập",children:levels[decision.learning]},
          {key:"conduct",label:"Rèn luyện",children:levels[decision.conduct]},
          {key:"outcome",label:"Kết quả xét",children:results[decision.outcome]},
          {key:"award",label:"Danh hiệu",children:decision.award?awards[decision.award]:"Không có danh hiệu"},
          ...(decision.outcome==="COMPLETED" ? [] : [{key:"next",label:"Lớp năm sau",children:decision.nextClass || "Chưa xếp lớp"}]),
        ]}/>
        <p><Link to={`/me/results?year=${placement.yearId}`}>Xem phiếu cả năm</Link></p>
      </> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có kết quả xét cuối năm được xác nhận." />)}
      {(history || view==="grades") && !!placement?.subjects?.length && <section>
        {history && <h3 style={{ marginTop: 20, fontSize: 16 }}>Kết quả học tập</h3>}
        {placement.standing ? <p style={{marginTop:14}}>TB học kỳ <strong>{placement.standing.average.toLocaleString("vi-VN")}</strong>
          {" · "}Hạng tham khảo trong lớp <strong>{placement.standing.rank}/{placement.standing.total}</strong> học sinh đủ điểm đã công bố</p>
          : !history && <p style={{marginTop:14}}>Chưa đủ điểm công bố để tính trung bình và xếp hạng học kỳ.</p>}
        <p style={{ color: "#505862" }}>
          {legend.length > 0 && legend.join(", ") + ". "}Dấu – là chưa có điểm.
          {placement.subjects.some(s => s.selected?.length) && " Dấu ✓ chỉ những điểm cao nhất được chọn."}
        </p>
        <Table<PersonalSubject> rowKey="id" size="small" pagination={false} scroll={{ x: 830 }}
          expandable={{rowExpandable: row=>row.average!=null, expandedRowRender: row=>
            <span>Cách tính điểm {row.name} · {scoreFormula(attempts.filter(g=>g.subjectId===row.id),row.selected)} = <strong>{row.average?.toLocaleString("vi-VN")}</strong> (làm tròn)</span>}}
          dataSource={placement.subjects} columns={[
            { title: "Môn học", width: "19%", render: (_, row) => subjectLabels.get(row.name) ?? row.name },
            { title: "Giáo viên bộ môn", width: "20%", render: (_, row) => row.teachers.join(", ") || "—" },
            { title: "Điểm từng lần kiểm tra", render: (_, row) => {
              const scores = attempts.filter(g => g.subjectId === row.id);
              if (row.qualitative) return "Nhận xét";
              if (!scores.length) return "–";
              return scores.map((g,i) => <span key={g.sheetId} style={{ display:"inline-block", marginRight:5 }}>
                {assessmentLabels.get(g.scoreType) ?? g.scoreType} {g.columnNo} · <strong>{g.absentZero ? "– (vắng, tính 0)" : g.score?.toLocaleString("vi-VN") ?? "–"}</strong>
                {row.selected?.includes(g.sheetId) && " ✓"}{i < scores.length-1 && ";"}
              </span>);
            } },
            { title: "TB môn", width: "10%", render: (_, row) => row.average == null ? "—" : row.average.toLocaleString("vi-VN") },
            { title: "Kết quả", width: "15%", render: (_, row) => row.outcome
              ? <Tag color={row.outcome === "PASS" ? "green" : row.outcome === "FAIL" ? "red" : "default"}>{outcomeLabels[row.outcome]}</Tag>
              : "Chưa có kết quả" },
          ]} />
        {!history && <p><Link to={`/me/feedback?class=${placement.classTermId}`}>Yêu cầu kiểm tra điểm</Link></p>}
      </section>}
      {!placement && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có lịch sử học tập" />}
    </>}
  </>;
  return studentId != null ? content : <PageCard title={titles[view]}>{content}</PageCard>;
}
