import { Alert, Button, Input, Modal, Select, Space, Table, Tag, message } from "antd";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import dayjs from "dayjs";
import { create, problem, read, update } from "../api/requests";
import { getPersonalGrades } from "../api/workflow";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import { displayStudentCode } from "../types";

interface Feedback {
  id:number; sheetId:number; question:string; reply?:string; submittedAt:string; answeredAt?:string;
  score:number; name:string; studentId:number; className:string; subject:string; typeName:string; columnNo:number;
  year:string; term:number; teacherName?:string; classTermId:number; semesterSubjectId:number;
}

const path="/v1/workflow/feedback";
const list=()=>read<Feedback[]>(path);

export default function ScoreFeedbackPage({self=false}:{self?:boolean}) {
  const [params]=useSearchParams();
  const [revision,refresh]=useState(0);
  const [room,setRoom]=useState(Number(params.get("class")) || undefined);
  const [sheet,select]=useState<number>();
  const [editing,edit]=useState<Feedback | "new">();
  const [text,setText]=useState("");
  const [busy,setBusy]=useState(false);
  const [messages,holder]=message.useMessage();
  const requests=useRemote(list,"Không tải được yêu cầu kiểm tra điểm.",revision);
  const data=useRemote(self ? getPersonalGrades : null,"Không tải được bảng điểm.",revision);
  const classes=data.value?.classes ?? [];
  const current=classes.find(c=>c.classTermId===room) ?? classes[0];
  const scores=data.value?.grades.filter(g=>g.classTermId===current?.classTermId && g.score!=null) ?? [];
  const selected=editing && editing!=="new" ? editing : undefined;
  function open(row:Feedback|"new") {
    setText("");
    select(undefined);
    edit(row);
  }
  async function submit() {
    setBusy(true);
    try {
      if (selected) await update(path+"/"+selected.id,{text});
      else await create(path+"/sheets/"+sheet,{text});
      messages.success(selected?"Đã gửi phản hồi":"Đã gửi yêu cầu cho giáo viên bộ môn");
      edit(undefined);
      refresh(n=>n+1);
    } catch(e) { messages.error(problem(e,"Không gửi được nội dung.")); }
    finally { setBusy(false); }
  }
  return <PageCard title={self?"Yêu cầu kiểm tra điểm":"Phản hồi học sinh"}>
    {holder}
    {(requests.error || data.error) && <Alert type="error" title={requests.error || data.error}/>}
    <Space wrap style={{marginBottom:14}}>
      {self && <Button type="primary" disabled={!current || !requests.value} onClick={()=>open("new")}>Gửi yêu cầu</Button>}
      {self ? "Chọn điểm đã công bố để gửi câu hỏi cho giáo viên bộ môn." :
        "Nếu cần sửa điểm, hãy mở bảng điểm và gửi đề nghị theo quy trình xét duyệt."}
    </Space>
    <Table<Feedback> rowKey="id" dataSource={requests.value} size="small" loading={requests.loading}
      scroll={{x:850}} locale={{emptyText:"Chưa có yêu cầu kiểm tra điểm"}} pagination={{hideOnSinglePage:true}}
      columns={[
        {title:"Ngày gửi",render:(_,r)=>dayjs(r.submittedAt).format("DD/MM/YYYY")},
        {title:"Lớp",render:(_,r)=><>{r.className}<br/>HK{r.term} · {r.year}</>},
        ...(!self?[{title:"Học sinh",key:"student",render:(_:unknown,r:Feedback)=><>{r.name}<br/>{displayStudentCode({id:r.studentId})}</>}]:[]),
        {title:"Bài kiểm tra",render:(_,r)=><>{r.subject}<br/>{r.typeName} {r.columnNo} · {r.score.toLocaleString("vi-VN")}</>},
        {title:"Trạng thái",render:(_,r)=><Tag color={r.reply?"green":"gold"}>{r.reply?"Đã phản hồi":"Chờ phản hồi"}</Tag>},
        {title:"Thao tác",render:(_,r)=><Button type="link" onClick={()=>open(r)}>{self||r.reply?"Xem chi tiết":"Trả lời"}</Button>}
      ]}/>
    <Modal open={!!editing} title={selected?"Chi tiết yêu cầu":"Gửi yêu cầu kiểm tra điểm"} onCancel={()=>edit(undefined)}
      cancelText="Đóng" confirmLoading={busy} onOk={submit} okText={self?"Gửi yêu cầu":"Gửi phản hồi"}
      okButtonProps={{disabled:!text.trim() || (self && !sheet)}}
      footer={selected && (self || selected.reply) ? <Button onClick={()=>edit(undefined)}>Đóng</Button> : undefined}>
      {selected ? <>
        <strong>{selected.name} · {selected.subject} · {selected.typeName} {selected.columnNo} · {selected.score.toLocaleString("vi-VN")} điểm</strong>
        <p style={{whiteSpace:"pre-wrap",overflowWrap:"anywhere"}}>{selected.question}</p>
        {!self && <p><Link to={`/transcript?classTermId=${selected.classTermId}&semesterSubjectId=${selected.semesterSubjectId}`}>Mở bảng điểm</Link></p>}
        {selected.reply && <><strong>{selected.teacherName} · {dayjs(selected.answeredAt).format("DD/MM/YYYY")}</strong>
          <p style={{whiteSpace:"pre-wrap",overflowWrap:"anywhere"}}>{selected.reply}</p></>}
      </> : <Space orientation="vertical" style={{width:"100%",marginBottom:12}}>
        <Select aria-label="Học kỳ" style={{width:"100%"}} value={current?.classTermId} onChange={value=>{setRoom(value);select(undefined);}}
          options={classes.map(c=>({value:c.classTermId,label:`${c.year} · HK${c.term} · ${c.className}`}))}/>
        <Select aria-label="Điểm cần kiểm tra" showSearch={{optionFilterProp:"label"}} style={{width:"100%"}} value={sheet} onChange={select}
          placeholder="Chọn điểm cần kiểm tra" notFoundContent="Chưa có điểm đã công bố"
          options={scores.map(g=>({value:g.sheetId,label:`${g.subjectName} · ${g.scoreType} ${g.columnNo} · ${g.score?.toLocaleString("vi-VN")} điểm`,
            disabled:requests.value?.some(r=>r.sheetId===g.sheetId && !r.reply)}))}/>
      </Space>}
      {(!selected || (!self && !selected.reply)) && <Input.TextArea aria-label="Nội dung" rows={4} maxLength={500}
        placeholder={self?"Nêu nội dung cần kiểm tra":"Nhập phản hồi cho học sinh"} value={text} onChange={e=>setText(e.target.value)}/>}
    </Modal>
  </PageCard>;
}
