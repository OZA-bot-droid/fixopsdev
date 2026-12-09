import {useEffect,useState} from "react";
import {Alert,Button,Card,Field} from "../../components/ui";
import {get} from "../workorder/api/http";
import {explainError} from "../../api/errors";
export default function AdminStatisticsPanel({organizationId,complexId}){
 const [days,setDays]=useState(30),[revision,setRevision]=useState(0),[result,setResult]=useState(null),[error,setError]=useState("");
 useEffect(()=>{const c=new AbortController();setResult(null);setError("");
 get("/work-orders/statistics",{organizationId,complexId:complexId??undefined,days},c.signal).then(v=>{
 if(c.signal.aborted)return;
 if(v?.organizationId!==String(organizationId)||v.complexId!==(complexId==null?null:String(complexId))||v.days!==days||!Array.isArray(v.items)||v.items.length>100||typeof v.truncated!=="boolean"||v.items.some(x=>!/^\d+$/.test(x.actorId)||!["created","assignments","statusChanges"].every(k=>Number.isSafeInteger(x[k])&&x[k]>=0)))throw Error("INVALID_RESPONSE");
 setResult(v);
 }).catch(e=>{if(!c.signal.aborted)setError(explainError(e))});return()=>c.abort()},[organizationId,complexId,days,revision]);
 return <Card className="mb-6 grid gap-3 p-6"><h2 className="font-bold">작업 처리자별 업무 통계</h2><p className="text-sm text-fixops-muted">선택 업무 범위의 실제 기록입니다. 관리자 및 기술자 등 처리자 ID별 활동 건수이며 성과 평가나 현재 역할의 추정치가 아닙니다.</p><div className="flex gap-2"><Field as="select" label="조회 기간" value={days} onChange={e=>{setResult(null);setDays(Number(e.target.value))}}>{[7,30,90].map(n=><option key={n} value={n}>최근 {n}일</option>)}</Field><Button onClick={()=>{setResult(null);setRevision(n=>n+1)}}>새로고침</Button></div>
 {error?<Alert tone="error">{error}</Alert>:!result?<p role="status">통계 조회 중…</p>:<><div className="overflow-x-auto"><table className="w-full text-sm text-left"><thead><tr>{["처리자 ID","작업 생성","배정 변경","상태 변경"].map(x=><th key={x} className="p-2">{x}</th>)}</tr></thead><tbody>{result.items.map(x=><tr key={x.actorId} className="border-t"><td className="p-2">{x.actorId}</td><td>{x.created}</td><td>{x.assignments}</td><td>{x.statusChanges}</td></tr>)}</tbody></table></div>{!result.items.length&&<p>기록이 없습니다.</p>}{result.truncated&&<Alert>최대 100명의 처리자만 표시됩니다.</Alert>}</>}
 </Card>
}
