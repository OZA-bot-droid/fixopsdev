import { useState } from "react";
import { Alert, Button, Card, Field } from "../../components/ui";
import { explainError } from "../../api/errors";
import { previewBuildingUnits, commitBuildingUnits, getBuildingRegisterHint } from "./locationApi";

const empty={sigunguCd:"",bjdongCd:"",platGbCd:"0",bun:"",ji:"0"};
export default function BuildingUnitImport({organizationId,complexId,complex,roots,onImported}){
  const [parcel,setParcel]=useState(empty);
  const [root,setRoot]=useState("");
  const [preview,setPreview]=useState(null);
  const [selected,setSelected]=useState([]);
  const [confirmed,setConfirmed]=useState(false);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  const [notice,setNotice]=useState("");
  const [page,setPage]=useState(0);
  const [excludedPage,setExcludedPage]=useState(0);
  const [lookedUp,setLookedUp]=useState(null);
  function change(key,value){setParcel(p=>({...p,[key]:value}));setPreview(null);setSelected([]);setConfirmed(false);setNotice("");setError("");}
  async function autoFill(){
    if(busy)return;
    setBusy(true);setError("");setNotice("");setPreview(null);setSelected([]);setConfirmed(false);setLookedUp(null);
    try{
      const hint=await getBuildingRegisterHint(organizationId,complexId);
      if(!hint?.available){setNotice("공식 지번을 자동 확인할 수 없습니다. 직접 입력해 주세요.");return;}
      const {sigunguCd,bjdongCd,platGbCd,bun,ji,lotAddress}=hint.parcel;
      setParcel({sigunguCd,bjdongCd,platGbCd,bun,ji});
      setNotice("K-apt 지번 후보: "+lotAddress+" · 실제 단지 및 복수 필지 여부를 확인해 주세요.");
    }catch(e){setError(explainError(e));}finally{setBusy(false);}
  }
  async function lookup(e){
    e.preventDefault();if(busy)return;
    setBusy(true);setError("");setNotice("");setPreview(null);setSelected([]);setConfirmed(false);setPage(0);setExcludedPage(0);
    try{
      const params={...parcel,bun:parcel.bun.padStart(4,"0"),ji:parcel.ji.padStart(4,"0")};
      const data=await previewBuildingUnits(organizationId,complexId,params);
      setPreview(data);setLookedUp(params);setSelected(data.units.map(x=>x.recordId));
    }catch(e){setError(explainError(e));}finally{setBusy(false);}
  }
  async function commit(){
    if(busy||!confirmed||!root||!selected.length||!lookedUp)return;
    setBusy(true);setError("");setNotice("");
    try{
      const result=await commitBuildingUnits(organizationId,complexId,Number(root),lookedUp,selected);
      setNotice(`동 ${result.createdBuildings}개, 세대 ${result.createdUnits}개 신규 등록 · 기존 세대 ${result.existingUnits}개 유지`);
      setPreview(null);setSelected([]);setConfirmed(false);onImported();
    }catch(e){setError(explainError(e));}finally{setBusy(false);}
  }
  return <Card className="mb-5 grid gap-3 p-6">
    <h2 className="font-bold">건축물대장 동·호수 가져오기</h2>
    <Alert>선택 단지: {complex?.display_name} · {complex?.road_address || "주소 확인 필요"}. 공식 지번을 입력하고 조회 주소와 단지가 일치하는지 확인하세요. 복수 필지는 각각 조회합니다.</Alert>
    <Button type="button" variant="secondary" disabled={busy || !complex?.kapt_code} onClick={autoFill}>K-apt 공식 지번 가져오기</Button>
    {!roots.length && <Alert>먼저 아래 위치 계층에서 COMPLEX 루트 위치를 등록하세요.</Alert>}
    <form className="grid gap-3 sm:grid-cols-3" onSubmit={lookup}>
      {[["sigunguCd","시군구코드",5],["bjdongCd","법정동코드 뒤 5자리",5],["bun","지번 본번",4],["ji","지번 부번",4]].map(([key,label,len])=><Field key={key} label={label} value={parcel[key]} disabled={busy} required inputMode="numeric" maxLength={len} pattern={len===5?"[0-9]{5}":"[0-9]{1,4}"} onChange={e=>change(key,e.target.value.replace(/[^0-9]/g,""))}/>)}
      <Field label="대지 구분" as="select" value={parcel.platGbCd} disabled={busy} onChange={e=>change("platGbCd",e.target.value)}><option value="0">대지</option><option value="1">산</option><option value="2">블록</option></Field>
      <Button type="submit" disabled={busy||!roots.length}>공식 전유부 조회</Button>
    </form>
    {busy&&<p role="status">처리 중…</p>}
    {error&&<Alert tone="error">{error}</Alert>}
    {notice&&<Alert tone="success">{notice}</Alert>}
    {preview&&<>
      <p>원본 {preview.sourceCount}건 · 주거 후보 {preview.units.length}건 · 비주거 후보 {preview.nonResidentialCount}건 · 검토 필요 {preview.reviewCount}건</p>
      <Alert>건물명 및 동·호수 형식으로 분류한 후보입니다. 공식 용도 확인 결과가 아니므로 실제 주거 세대 및 단지 일치 여부를 반드시 확인하세요.</Alert>
      {preview.excludedUnits?.length>0&&<details className="grid gap-2">
        <summary>제외 및 검토 필요 항목 {preview.excludedCount}건</summary>
        {preview.excludedUnits.slice(excludedPage*50,(excludedPage+1)*50).map(x=><div key={x.recordId} className="border-t py-2 text-sm">{x.buildingLabel} · {x.buildingName||"동명 없음"} · {x.unitName||"호명 없음"} — {x.reason}</div>)}
        <div className="flex items-center gap-3"><Button type="button" variant="secondary" disabled={busy||excludedPage===0} onClick={()=>setExcludedPage(v=>v-1)}>이전</Button><span>{excludedPage+1} 페이지</span><Button type="button" variant="secondary" disabled={busy||(excludedPage+1)*50>=preview.excludedUnits.length} onClick={()=>setExcludedPage(v=>v+1)}>다음</Button></div>
        <p className="text-sm">검토 필요 항목은 자동 등록하지 않습니다. 실제 세대임을 확인한 뒤 기존 위치 등록 기능으로 보완하세요.</p>
      </details>}
      <Field label="등록할 단지 루트" as="select" value={root} disabled={busy} onChange={e=>{setRoot(e.target.value);setConfirmed(false);}}><option value="">선택</option>{roots.map(x=><option key={x.id} value={x.id}>{x.name}</option>)}</Field>
      <div className="flex flex-wrap gap-2"><Button type="button" variant="secondary" disabled={busy} onClick={()=>{setSelected(preview.units.map(u=>u.recordId));setConfirmed(false);}}>전체 후보 선택</Button><Button type="button" variant="secondary" disabled={busy} onClick={()=>{setSelected([]);setConfirmed(false);}}>선택 해제</Button></div>
      {preview.units.slice(page*50,(page+1)*50).map(u=><label key={u.recordId} className="flex gap-2 border-t border-fixops-border py-2 text-sm"><input type="checkbox" disabled={busy} checked={selected.includes(u.recordId)} onChange={e=>{setSelected(v=>e.target.checked?[...v,u.recordId]:v.filter(x=>x!==u.recordId));setConfirmed(false);}}/><span>{u.buildingName} {u.unitName} · {u.buildingLabel} · {u.roadAddress||u.address}</span></label>)}
      <div className="flex items-center gap-3"><Button variant="secondary" disabled={busy||page===0} onClick={()=>setPage(v=>v-1)}>이전</Button><span>{page+1} 페이지</span><Button variant="secondary" disabled={busy||(page+1)*50>=preview.units.length} onClick={()=>setPage(v=>v+1)}>다음</Button></div>
      <label className="flex gap-2 text-sm"><input type="checkbox" checked={confirmed} disabled={busy} onChange={e=>setConfirmed(e.target.checked)}/> 선택한 모든 전유부가 현재 관리 단지에 속하는 실제 주거 세대임을 확인했습니다.</label>
      <Button disabled={busy||!confirmed||!root||!selected.length||!roots.some(x=>String(x.id)===root)} onClick={commit}>선택 {selected.length}세대 등록</Button>
    </>}
  </Card>;
}
