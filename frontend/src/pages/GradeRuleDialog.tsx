import { Alert, Button, DatePicker, Input, InputNumber, Modal, Select, Space, Table, Typography } from "antd";
import dayjs from "dayjs";
import { useState } from "react";
import { saveGradeRules, type Gradebook, type GradeScope, type ScoreTypeOption } from "../api/workflow";
import { problem } from "../api/requests";

type Row = {
  key: number; id?: number; name: string; weight: number | null; attempts: number | null;
  best?: number | null; grouped: boolean; minimum: number; existing: number; removable: boolean;
};
const label = (row: Row) => row.name.trim() || "Loại mới";
const periodic = (name: string) => ["Giữa kỳ", "Cuối kỳ"].includes(name);

function preview(rows: Row[]) {
  const parts: string[] = [];
  let divisor = 0;
  for (const row of rows) {
    const n = row.best === undefined ? row.attempts : row.best;
    if (!n || !row.weight || !row.attempts || n > row.attempts || n < row.minimum) return "Kiểm tra lại số cột, số điểm được chọn và hệ số.";
    const name = label(row);
    const selected = row.best ? `${n} điểm ${name} cao nhất` : name;
    const value = n === 1 ? selected : (row.grouped ? "TB" : "Tổng") + "(" + (row.best ? selected : n+" điểm "+name) + ")";
    parts.push(row.weight === 1 ? value : row.weight.toLocaleString("vi-VN") + " × " + value);
    divisor += row.weight * (row.grouped ? 1 : n);
  }
  return parts.length ? "(" + parts.join(" + ") + ") / " + divisor.toLocaleString("vi-VN") : "Chưa chọn loại kiểm tra.";
}

export default function GradeRuleDialog({ scope, types, book, description, onClose, onSaved }: {
  scope: GradeScope; types: ScoreTypeOption[]; book: Gradebook; description: string; onClose: () => void; onSaved: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [date,setDate] = useState(() => dayjs(dayjs().format("YYYY-MM-DD") < book.starts ? book.starts :
    dayjs().format("YYYY-MM-DD") > book.ends ? book.ends : undefined));
  const choices = new Map(types.map(t => [t.id,t]));
  for (const column of book.columns) choices.set(column.scoreTypeId,{id:column.scoreTypeId,name:column.typeName,weight:column.weight});
  for (const type of [...book.requirements,...book.rules]) choices.set(type.scoreTypeId,{...type,id:type.scoreTypeId});
  function make(type: ScoreTypeOption): Row {
    const rule = book.rules.find(r => r.scoreTypeId === type.id);
    const existing = book.columns.filter(c => c.scoreTypeId === type.id);
    const minimum = book.requirements.find(r => r.scoreTypeId === type.id)?.count ?? 1;
    const attempts = Math.max(minimum,...existing.map(c => c.columnNo));
    return { key:type.id, id:type.id, name:type.name, weight:rule?.weight ?? existing[0]?.weight ?? type.weight,
      best:rule?.bestCount ?? undefined, grouped:rule ? !!rule.groupAverage : periodic(type.name) && existing.length < 2,
      minimum, attempts, existing:existing.length, removable:!existing.length && !rule && !book.requirements.some(r=>r.scoreTypeId===type.id) };
  }
  const [rows,setRows] = useState(() => [...choices.values()].map(make).filter(r => !r.removable));
  const [nextKey,setNextKey] = useState(-1);
  const extra = rows.some(r => (r.attempts ?? 0) > r.existing);
  const options = [...choices.values()].filter(t => !rows.some(r => r.id === t.id));
  function change(row: Row, patch: Partial<Row>) {
    setError("");
    setRows(rows.map(r => r.key === row.key ? { ...r, ...patch } : r));
  }
  function copy() {
    const updated = [...rows];
    for (const old of book.previous) {
      const i = updated.findIndex(row => row.id === old.scoreTypeId);
      const base = i >= 0 ? updated[i] : make({...old,id:old.scoreTypeId});
      const item = { ...base, weight: old.weight, attempts:Math.max(old.attempts,base.minimum,base.existing,...book.columns.filter(c=>c.scoreTypeId===base.id).map(c=>c.columnNo)),
        best:old.bestCount ? Math.max(base.minimum,old.bestCount) : undefined, grouped:old.groupAverage==null ? periodic(old.name) && old.attempts===1 : !!old.groupAverage };
      if (i >= 0) updated[i]=item;
      else updated.push(item);
    }
    setError("");
    setRows(updated);
  }
  async function save() {
    const names = new Set<string>();
    for (const row of rows) {
      const name = row.name.trim().toLocaleLowerCase("vi");
      if (!name || names.has(name)) return setError("Nhập tên riêng cho từng loại kiểm tra.");
      names.add(name);
      if (!row.weight || !row.attempts || row.attempts < row.minimum || (row.best !== undefined &&
        (!row.best || row.best < row.minimum || row.best > row.attempts))) return setError("Kiểm tra số cột, hệ số và số điểm cần lấy của " + label(row));
    }
    setBusy(true);
    try {
      await saveGradeRules(rows.map(r => ({ ...scope, scoreTypeId:r.id, name:r.name.trim(), weight:r.weight!,
        attempts:r.attempts!, bestCount:r.best ?? undefined, groupAverage:r.grouped, assessedOn:date.format("YYYY-MM-DD") })));
      onSaved();
    } catch (e) { setError(problem(e,"Không lưu được cách tính điểm")); }
    finally { setBusy(false); }
  }
  return <Modal open title={"Cách tính điểm · " + description} width={1060} onCancel={onClose} confirmLoading={busy}
    okButtonProps={{ disabled: !rows.length }} onOk={save} okText="Áp dụng cho cả lớp" cancelText="Hủy">
    <Space wrap style={{marginBottom:12}}>
      <Select value={null} placeholder="Thêm loại kiểm tra" style={{width:215}} options={[
        ...options.map(t => ({value:t.id,label:t.name})), {value:0,label:"+ Loại kiểm tra riêng"}
      ]} onChange={(id:number) => {
        if (id) setRows([...rows,make(choices.get(id)!)]);
        else {
          setRows([...rows,{ key:nextKey,name:"",weight:1,attempts:1,minimum:1,existing:0,grouped:false,removable:true }]);
          setNextKey(nextKey-1);
        }
      }} />
      {book.previous?.length > 0 && <Button onClick={copy}>Sao chép cấu hình HK{book.previous[0].term} · {book.previous[0].year}</Button>}
    </Space>
    <Table<Row> size="small" scroll={{x:920}} dataSource={rows} pagination={false}
      locale={{emptyText:"Thêm loại kiểm tra để bắt đầu."}} columns={[
        {title:"Loại kiểm tra",width:180,render:(_,r)=>r.id ? r.name :
          <Input aria-label="Tên loại kiểm tra" value={r.name} maxLength={100} placeholder="Ví dụ Một tiết" onChange={e=>change(r,{name:e.target.value})}/>},
        {title:"Số cột",width:100,render:(_,r)=><InputNumber aria-label={"Số cột " + label(r)} precision={0}
          min={Math.max(r.minimum,...book.columns.filter(c=>c.scoreTypeId===r.id).map(c=>c.columnNo))} max={30}
          value={r.attempts} onChange={attempts=>change(r,{attempts})}/>},
        {title:"Tối thiểu",width:78,align:"center",dataIndex:"minimum"},
        {title:"Điểm được tính",width:230,render:(_,r)=><Space size="small">
          <Select aria-label={"Chọn điểm " + label(r)} style={{width:126}} value={r.best===undefined ? "all" : "best"}
            options={[{value:"all",label:"Tất cả"},{value:"best",label:"Cao nhất"}]}
            onChange={v=>change(r,{best:v==="all"?undefined:r.minimum})} />
          {r.best!==undefined && <InputNumber aria-label={"Số điểm cao nhất " + label(r)} value={r.best} style={{width:68}} precision={0}
            min={r.minimum} max={r.attempts ?? 30} onChange={best=>change(r,{best})}/>}</Space>},
        {title:"Áp dụng hệ số",width:190,render:(_,r)=><Select style={{width:"100%"}} aria-label={"Áp dụng hệ số " + label(r)}
          value={r.grouped?"group":"each"} onChange={v=>change(r,{grouped:v==="group"})}
          options={[{value:"each",label:"Từng điểm"},{value:"group",label:"Trung bình nhóm"}]} />},
        {title:"Hệ số",width:100,render:(_,r)=><InputNumber aria-label={"Hệ số " + label(r)} precision={3} formatter={(value,info)=>info.userTyping ? info.input : value==null ? "" : String(Number(value))} min={0.001} max={99999.999}
          value={r.weight} onChange={weight=>change(r,{weight})}/>},
        {title:"",width:55,render:(_,r)=>r.removable && <Button size="small" type="link" danger onClick={()=>setRows(rows.filter(x=>x.key!==r.key))}>Bỏ</Button>},
      ]} />
    {extra && <Space wrap style={{marginTop:12}}>Ngày kiểm tra cho cột mới
      <DatePicker value={date} minDate={dayjs(book.starts)} maxDate={dayjs(book.ends)} allowClear={false} format="DD/MM/YYYY" onChange={d=>d && setDate(d)}/></Space>}
    <h4 style={{margin:"16px 0 4px"}}>Công thức dự kiến</h4>
    <p>{preview(rows)}</p>
    <Typography.Paragraph type="secondary">Chọn điểm cao nhất riêng cho từng học sinh trước khi áp dụng hệ số.
      Chỉ thêm cột còn thiếu và giữ nguyên điểm đã nhập. Khi lưu, hệ thống tính lại cả điểm đã công bố trong lớp, môn và học kỳ này.</Typography.Paragraph>
    {error && <Alert type="error" title={error} showIcon/>}
  </Modal>;
}
