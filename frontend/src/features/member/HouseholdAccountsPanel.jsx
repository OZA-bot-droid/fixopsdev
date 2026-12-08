import { useEffect, useState, useRef } from "react";
import api, { unwrap } from "../../api/client";
import { Alert, Button, Card, Field, Modal } from "../../components/ui";
import { explainError } from "../../api/errors";

export default function HouseholdAccountsPanel({ orgId, complexId }) {
  const base = `/organizations/${orgId}/complexes/${complexId}/household-accounts`;
  const [rows,setRows]=useState([]);
  const [page,setPage]=useState(0);
  const [revision,setRevision]=useState(0);
  const [loading,setLoading]=useState(true);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  const [notice,setNotice]=useState("");
  const [credential,setCredential]=useState(null);
  const [resetTarget,setResetTarget]=useState(null);
  const lock=useRef(false);
  useEffect(()=>{
    const controller=new AbortController();
    setLoading(true);
    api.get(base,{params:{page,size:20},signal:controller.signal}).then(unwrap).then(v=>{
      if(!controller.signal.aborted){setRows(v);setLoading(false);}
    }).catch(e=>{if(!controller.signal.aborted){setError(explainError(e));setLoading(false);}});
    return ()=>controller.abort();
  },[base,page,revision]);
  async function run(path,issue=false){
    if(lock.current)return;
    lock.current=true;setBusy(true);setError("");setNotice("");setCredential(null);
    try{
      const v=unwrap(await api.post(base+path,{}));
      if(issue)setCredential(v);
      else if(path.endsWith("/reset")) {setNotice("세대 계정 초기화 완료");setResetTarget(null);}
      else setNotice(`신규 ${v.created}개 · 기존 ${v.skipped}개`);
      setRevision(x=>x+1);
    }catch(e){setError(explainError(e));}
    finally{lock.current=false;setBusy(false);}
  }
  return <Card className="grid gap-4 p-6">
    <h2 className="font-bold">세대 계정 관리</h2>
    <p className="text-sm text-fixops-muted">선택 단지의 등록된 UNIT 기준으로 계정을 생성합니다. 세대 로그인은 개인정보 격리 구현 후 활성화됩니다.</p>
    <Button disabled={busy||loading} onClick={()=>run("/generate")}>세대 계정 일괄 생성</Button>
    {error&&<Alert tone="error">{error}</Alert>}
    {notice&&<Alert tone="success">{notice}</Alert>}
    {credential&&<div className="grid gap-2 rounded-md border border-fixops-border p-4">
      <p className="font-semibold">입주민 전달용 정보 (발급 시에만 표시)</p>
      <Field label="로그인 ID" value={credential.loginId} readOnly />
      <Field label="활성화 코드" value={credential.activationCode} readOnly />
      <p className="text-xs text-fixops-muted">24시간 유효 · 재발급하면 기존 코드는 무효화됩니다.</p>
      <Button variant="secondary" onClick={()=>setCredential(null)}>닫기</Button>
    </div>}
    {loading&&<p role="status">조회 중…</p>}
    {!loading&&!rows.length&&<p>등록된 세대 계정이 없습니다.</p>}
    {rows.map(row=><div key={row.member_id} className="flex flex-wrap items-center justify-between gap-3 border-t border-fixops-border py-3">
      <div><p className="font-semibold">{row.building_no} / {row.unit_no}</p><p className="text-xs text-fixops-muted">{row.login_id} · {row.occupancy_status}</p></div>
      <div className="flex flex-wrap gap-2"><Button variant="secondary" disabled={busy||loading||row.occupancy_status==="ACTIVE"} onClick={()=>run(`/${row.member_id}/activation-code`,true)}>활성화 코드 발급</Button><Button variant="danger" disabled={busy||loading||row.occupancy_status==="VACANT"} onClick={()=>{setCredential(null);setResetTarget(row)}}>계정 초기화</Button></div>
    </div>)}
    <div className="flex justify-between"><Button variant="secondary" disabled={busy||loading||page===0} onClick={()=>{setCredential(null);setPage(p=>p-1)}}>이전</Button><span>{page+1} 페이지</span><Button variant="secondary" disabled={busy||loading||rows.length<20} onClick={()=>{setCredential(null);setPage(p=>p+1)}}>다음</Button></div>
    <Modal open={!!resetTarget} title="세대 계정 초기화" description={`${resetTarget?.building_no ?? ""} / ${resetTarget?.unit_no ?? ""}`} onClose={()=>{if(!busy)setResetTarget(null)}} footer={<><Button variant="secondary" disabled={busy} onClick={()=>setResetTarget(null)}>취소</Button><Button variant="danger" disabled={busy||!resetTarget} onClick={()=>run(`/${resetTarget.member_id}/reset`)}>초기화 확인</Button></>}><p>기존 비밀번호와 활성화 코드를 폐기하고 모든 로그인 세션을 종료합니다. 입주 이력은 보존됩니다.</p>{error&&<Alert tone="error">{error}</Alert>}</Modal>
  </Card>;
}
